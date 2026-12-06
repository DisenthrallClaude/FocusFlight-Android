package com.focusflight.core.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.focusflight.core.network.model.UpdateInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float, val bytes: Long) : UpdateState
    data class Ready(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val info: UpdateInfo?, val message: String) : UpdateState
}

/**
 * In-app updates without a store: reads update.json from a list of mirrors (BuildConfig.UPDATE_URLS —
 * Gitee first, so mainland China connects directly), offers newer versionCodes, downloads the APK
 * (mirror by mirror) with progress, verifies its SHA-256 and hands it to the system installer through
 * a FileProvider. Every release must be signed with the same release key, or Android refuses the update.
 */
object Updater {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private var job: Job? = null
    private const val DAY = 24 * 3600 * 1000L

    val mirrors: List<String> get() = BuildConfig.UPDATE_URLS.split('|').filter { it.isNotBlank() }

    /** GitHub accelerator prefixes (remote list from update.json wins), then "" = direct. */
    private fun ghMirrors(ctx: Context): List<String> {
        val remote = ctx.getSharedPreferences("ff_update", Context.MODE_PRIVATE).getString("mirrors", null)
        return ((remote ?: BuildConfig.GH_MIRRORS).split('|').filter { it.startsWith("https://") }) + ""
    }

    /** Every canonical APK URL expanded through the mirrors (GitHub URLs only), direct last. */
    fun downloadSources(ctx: Context, info: UpdateInfo): List<String> = info.apk.flatMap { u ->
        if (u.contains("github.com/") || u.contains("githubusercontent.com/")) ghMirrors(ctx).map { m -> if (m.isEmpty()) u else m + u } else listOf(u)
    }.distinct()

    private fun installedCode(ctx: Context): Long = runCatching {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }.getOrDefault(0L)

    /** Launch + at most once a day ([force] for the Settings "Check for updates" row). */
    fun check(ctx: Context, force: Boolean = false, onResult: (String) -> Unit = {}) {
        val sp = ctx.getSharedPreferences("ff_update", Context.MODE_PRIVATE)
        val last = sp.getLong("checked", 0L)
        if (!force && System.currentTimeMillis() - last < DAY && _state.value !is UpdateState.Idle) return
        if (!force && System.currentTimeMillis() - last < DAY) {
            // still show a known-newer version cached from today's check
            sp.getString("info", null)?.let { parse(it) }?.takeIf { it.versionCode > installedCode(ctx) && sp.getInt("dismissed", 0) != it.versionCode }
                ?.let { _state.value = UpdateState.Available(it) }
            return
        }
        scope.launch {
            var found: UpdateInfo? = null
            for (u in mirrors) {
                val body = runCatching { get(u) }.getOrNull() ?: continue
                found = parse(body) ?: continue
                sp.edit().putString("info", body).apply()
                // remote config riding on update.json: API base URLs and GitHub mirrors can move without an app release
                runCatching {
                    val o = JSONObject(body)
                    val apis = (o.optJSONArray("apiBaseUrls")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: listOfNotNull(o.optString("apiBaseUrl").ifBlank { null }))
                        .filter { it.startsWith("https://") }
                    if (apis.isNotEmpty()) sp.edit().putString("api_bases", apis.joinToString("|")).apply()
                    o.optJSONArray("mirrors")?.let { a -> sp.edit().putString("mirrors", (0 until a.length()).joinToString("|") { a.getString(it) }).apply() }
                }
                break
            }
            sp.edit().putLong("checked", System.currentTimeMillis()).apply()
            val info = found
            when {
                info == null -> onResult("offline")
                info.versionCode > installedCode(ctx) && info.minSdk <= Build.VERSION.SDK_INT -> {
                    if (force || sp.getInt("dismissed", 0) != info.versionCode) _state.value = UpdateState.Available(info)
                    onResult("available")
                }
                else -> onResult("latest")
            }
        }
    }

    fun dismiss(ctx: Context) {
        (_state.value as? UpdateState.Available)?.let { ctx.getSharedPreferences("ff_update", Context.MODE_PRIVATE).edit().putInt("dismissed", it.info.versionCode).apply() }
        if (_state.value !is UpdateState.Downloading) _state.value = UpdateState.Idle
    }

    fun download(ctx: Context, info: UpdateInfo) {
        if (job?.isActive == true) return
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "focusflight-${info.versionCode}.apk")
        job = scope.launch {
            if (out.exists() && sha256(out).equals(info.sha256, true)) { _state.value = UpdateState.Ready(info, out); return@launch }
            var lastErr = "No download mirror reachable"
            for (src in downloadSources(ctx, info)) {
                try {
                    _state.value = UpdateState.Downloading(info, 0f, 0)
                    val c = open(src)
                    val total = c.contentLengthLong.takeIf { it > 0 } ?: info.size
                    val tmp = File(dir, out.name + ".part")
                    c.inputStream.use { input ->
                        tmp.outputStream().use { o ->
                            val buf = ByteArray(64 * 1024); var n = 0; var got = 0L; var lastEmit = 0L
                            while (input.read(buf).also { n = it } >= 0) {
                                if (!isActive) return@launch
                                o.write(buf, 0, n); got += n
                                if (got - lastEmit > 256 * 1024) { lastEmit = got; _state.value = UpdateState.Downloading(info, if (total > 0) got.toFloat() / total else 0f, got) }
                            }
                        }
                    }
                    if (info.sha256.isNotBlank() && !sha256(tmp).equals(info.sha256, true)) { tmp.delete(); lastErr = "Checksum mismatch"; continue }
                    tmp.renameTo(out)
                    _state.value = UpdateState.Ready(info, out)
                    return@launch
                } catch (e: Exception) { lastErr = e.message ?: e.javaClass.simpleName }
            }
            _state.value = UpdateState.Failed(info, lastErr)
        }
    }

    /** Opens the system installer (asks for "install unknown apps" first when needed). */
    fun install(ctx: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(i) }.isSuccess
    }

    private fun open(url: String, redirects: Int = 0): HttpURLConnection {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 20_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "FocusFlight-Updater")
        }
        val code = c.responseCode
        if (code in 300..399 && redirects < 5) {
            val loc = c.getHeaderField("Location") ?: throw IllegalStateException("redirect without location")
            c.disconnect(); return open(URL(URL(url), loc).toString(), redirects + 1)
        }
        if (code !in 200..299) { c.disconnect(); throw IllegalStateException("HTTP $code") }
        return c
    }

    private fun get(url: String): String = open(url).let { c -> c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() } }

    fun parse(json: String): UpdateInfo? = runCatching {
        val o = JSONObject(json)
        val apk = when (val a = o.opt("apk")) {
            is JSONArray -> (0 until a.length()).map { a.getString(it) }
            is String -> listOf(a)
            else -> emptyList()
        }
        UpdateInfo(
            versionCode = o.getInt("versionCode"), versionName = o.optString("versionName"), notes = o.optString("notes"),
            notesZh = o.optString("notes_zh").ifBlank { null }, apk = apk, sha256 = o.optString("sha256"), size = o.optLong("size"),
            minSdk = o.optInt("minSdk", 26), force = o.optBoolean("force", false),
        )
    }.getOrNull()?.takeIf { it.versionCode > 0 && it.apk.isNotEmpty() }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); var n = 0; while (i.read(b).also { n = it } >= 0) md.update(b, 0, n) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
