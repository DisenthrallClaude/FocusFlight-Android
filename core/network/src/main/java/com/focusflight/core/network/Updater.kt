package com.focusflight.core.network

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.focusflight.core.network.model.UpdateInfo
import com.focusflight.core.network.model.UpdatePart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float, val bytes: Long, val source: String = "") : UpdateState
    data class Ready(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val info: UpdateInfo?, val message: String) : UpdateState
}

/**
 * In-app updates without a store (round 5).
 *
 * update.json lists the release split into parts smaller than 20 MB (`parts`: name, size, sha256) and every place the
 * parts are published (`partBases`: jsDelivr CDN, GitHub accelerator mirrors, npmmirror when published, raw GitHub).
 * The client races the sources with a small ranged probe, downloads up to 3 parts in parallel from the fastest ones,
 * resumes partial parts with HTTP Range, switches source when one stalls or fails, verifies every part and then the whole
 * APK against its SHA-256, and hands it to the system installer. Older manifests (single `apk` URL list) still work.
 *
 * Push: [UpdateWorker] checks once a day in the background (WorkManager), the app checks on every launch; a new version
 * posts a system notification and shows the in-app card; on Wi‑Fi it is pre-downloaded so one tap installs it.
 * Every release must be signed with the same release key, or Android refuses the update.
 */
object Updater {
    private const val TAG = "FFUpdate"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private var job: Job? = null
    private const val CHANNEL = "ff_updates"
    private const val PARALLEL = 3

    val mirrors: List<String> get() = BuildConfig.UPDATE_URLS.split('|').filter { it.isNotBlank() }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("ff_update", Context.MODE_PRIVATE)

    /** GitHub accelerator prefixes (remote list from update.json wins), then "" = direct. */
    private fun ghMirrors(ctx: Context): List<String> {
        val remote = sp(ctx).getString("mirrors", null)
        return ((remote ?: BuildConfig.GH_MIRRORS).split('|').filter { it.startsWith("https://") }) + ""
    }

    private fun isGh(u: String) = u.contains("//raw.githubusercontent.com/") || u.contains("//github.com/")

    /** Every canonical APK URL expanded through the mirrors (GitHub URLs only), direct last. */
    fun downloadSources(ctx: Context, info: UpdateInfo): List<String> = info.apk.flatMap { u ->
        if (isGh(u)) ghMirrors(ctx).map { m -> if (m.isEmpty()) u else m + u } else listOf(u)
    }.distinct()

    /** Part base URLs: the manifest's list, raw GitHub ones also through the accelerators. */
    fun partBases(ctx: Context, info: UpdateInfo): List<String> = info.partBases.flatMap { b ->
        if (isGh(b) && b.indexOf("http", 8) < 0) ghMirrors(ctx).map { m -> if (m.isEmpty()) b else m + b } else listOf(b)
    }.map { if (it.endsWith("/")) it else "$it/" }.distinct()

    private fun installedCode(ctx: Context): Long = runCatching {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }.getOrDefault(0L)

    fun isUnmetered(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.activeNetwork != null && !cm.isActiveNetworkMetered
    }.getOrDefault(false)

    // ------------------------------------------------------------------ check

    /** Reads update.json from the first mirror that answers; stores remote config riding on it. */
    suspend fun fetchInfo(ctx: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val sp = sp(ctx)
        // race the manifest mirrors two at a time: the first good answer wins
        for (pair in mirrors.chunked(2)) {
            val got = coroutineScope { pair.map { u -> async { runCatching { withTimeoutOrNull(9000) { get(u) } }.getOrNull()?.let { b -> parse(b)?.let { b to it } } } }.awaitAll() }
                .filterNotNull().maxByOrNull { it.second.versionCode }
            if (got != null) {
                val body = got.first
                sp.edit().putString("info", body).putLong("checked", System.currentTimeMillis()).apply()
                runCatching {
                    val o = JSONObject(body)
                    val apis = (o.optJSONArray("apiBaseUrls")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: listOfNotNull(o.optString("apiBaseUrl").ifBlank { null }))
                        .filter { it.startsWith("https://") }
                    if (apis.isNotEmpty()) sp.edit().putString("api_bases", apis.joinToString("|")).apply()
                    o.optJSONArray("mirrors")?.let { a -> sp.edit().putString("mirrors", (0 until a.length()).joinToString("|") { a.getString(it) }).apply() }
                }
                return@withContext got.second
            }
        }
        null
    }

    fun newer(ctx: Context, info: UpdateInfo?) = info != null && info.versionCode > installedCode(ctx) && info.minSdk <= Build.VERSION.SDK_INT

    /**
     * Launch check (every launch) and the Settings row ([force]). A newer version shows the card; on Wi‑Fi it starts
     * downloading in the background right away unless [autoDownload] is false.
     */
    fun check(ctx: Context, force: Boolean = false, autoDownload: Boolean = true, onResult: (String) -> Unit = {}) {
        val app = ctx.applicationContext
        val sp = sp(app)
        scope.launch {
            // a version checked earlier (or pre-downloaded by the worker) shows immediately while the network check runs
            if (_state.value is UpdateState.Idle) sp.getString("info", null)?.let { parse(it) }?.takeIf { newer(app, it) }?.let { cached ->
                readyFile(app, cached)?.let { _state.value = UpdateState.Ready(cached, it) }
                    ?: run { if (force || sp.getInt("dismissed", 0) != cached.versionCode) _state.value = UpdateState.Available(cached) }
            }
            val info = fetchInfo(app)
            when {
                info == null -> withContext(Dispatchers.Main) { onResult("offline") }
                newer(app, info) -> {
                    val ready = readyFile(app, info)
                    val cur = _state.value
                    if (ready != null) _state.value = UpdateState.Ready(info, ready)
                    else if (cur !is UpdateState.Downloading && (force || sp.getInt("dismissed", 0) != info.versionCode)) _state.value = UpdateState.Available(info)
                    withContext(Dispatchers.Main) { onResult("available") }
                    if (ready == null && autoDownload && isUnmetered(app)) download(app, info)
                }
                else -> { if (_state.value !is UpdateState.Downloading) _state.value = UpdateState.Idle; withContext(Dispatchers.Main) { onResult("latest") } }
            }
        }
    }

    fun dismiss(ctx: Context) {
        val s = _state.value
        val vc = when (s) { is UpdateState.Available -> s.info.versionCode; is UpdateState.Ready -> s.info.versionCode; is UpdateState.Failed -> s.info?.versionCode ?: 0; else -> 0 }
        if (vc > 0) sp(ctx).edit().putInt("dismissed", vc).apply()
        if (s !is UpdateState.Downloading) _state.value = UpdateState.Idle
    }

    // ------------------------------------------------------------------ download

    private fun dir(ctx: Context, vc: Int) = File(ctx.applicationContext.cacheDir, "updates/$vc").apply { mkdirs() }
    private fun apkFile(ctx: Context, info: UpdateInfo) = File(dir(ctx, info.versionCode), "focusflight-${info.versionCode}.apk")

    /** The verified APK of [info] if it is already on disk. */
    fun readyFile(ctx: Context, info: UpdateInfo): File? {
        val f = apkFile(ctx, info)
        if (!f.exists()) return null
        val sp = sp(ctx)
        val key = "ok_${info.versionCode}"
        if (sp.getString(key, null) == "${f.length()}:${info.sha256}") return f
        return if (info.sha256.isBlank() || sha256(f).equals(info.sha256, true)) { sp.edit().putString(key, "${f.length()}:${info.sha256}").apply(); f } else { f.delete(); null }
    }

    /** Starts (or joins) the download; progress lands in [state]. */
    fun download(ctx: Context, info: UpdateInfo) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch {
            val r = runCatching { fetchApk(app, info) }
            r.onSuccess { _state.value = UpdateState.Ready(info, it); notifyReady(app, info) }
             .onFailure { if (it !is kotlinx.coroutines.CancellationException) { Log.w(TAG, "download failed", it); _state.value = UpdateState.Failed(info, it.message ?: it.javaClass.simpleName) } }
        }
    }

    /** Blocking (suspending) download used by the app and by [UpdateWorker]. */
    suspend fun fetchApk(ctx: Context, info: UpdateInfo): File = withContext(Dispatchers.IO) {
        readyFile(ctx, info)?.let { return@withContext it }
        _state.value = UpdateState.Downloading(info, 0f, 0)
        val out = apkFile(ctx, info)
        if (info.parts.isNotEmpty()) fetchParts(ctx, info, out) else fetchSingle(ctx, info, out)
        readyFile(ctx, info) ?: throw IllegalStateException("Checksum mismatch")
    }

    private class Src(val base: String, var score: Double, var fails: Int = 0)

    /** Ranged probe of every source in parallel (first 128 KB of the smallest part): bytes/s, failures last. */
    private suspend fun rankSources(bases: List<String>, probe: UpdatePart): List<Src> = coroutineScope {
        val res = bases.map { b ->
            async {
                val t0 = System.nanoTime()
                val ok = runCatching {
                    withTimeoutOrNull(7000) {
                        val c = open(b + probe.name, range = "bytes=0-131071")
                        var n = 0L; c.inputStream.use { i -> val buf = ByteArray(16384); while (true) { val k = i.read(buf); if (k < 0 || n > 131072) break; n += k } }
                        c.disconnect(); n
                    }
                }.getOrNull()
                val dt = (System.nanoTime() - t0) / 1e9
                Src(b, if (ok != null && ok > 0) ok / dt.coerceAtLeast(0.01) else -1.0)
            }
        }.awaitAll()
        res.sortedByDescending { it.score }.also { l -> Log.i(TAG, "sources " + l.joinToString { "${it.base.take(60)}=${(it.score / 1024).toInt()}KB/s" }) }
    }

    private suspend fun fetchParts(ctx: Context, info: UpdateInfo, out: File) {
        val d = out.parentFile!!
        val total = info.parts.sumOf { it.size }.takeIf { it > 0 } ?: info.size
        val got = AtomicLong(info.parts.sumOf { p -> File(d, p.name).let { f -> if (f.exists()) f.length().coerceAtMost(p.size) else 0L } })
        val bases = partBases(ctx, info)
        if (bases.isEmpty()) throw IllegalStateException("No download source")
        val ranked = rankSources(bases, info.parts.minBy { it.size })
        val alive = ranked.filter { it.score > 0 }.ifEmpty { ranked }
        var lastEmit = 0L
        fun emit(src: String) {
            val now = System.currentTimeMillis()
            if (now - lastEmit > 200) { lastEmit = now; _state.value = UpdateState.Downloading(info, (got.get().toFloat() / total).coerceIn(0f, 1f), got.get(), src) }
        }
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            info.parts.mapIndexed { i, p ->
                async {
                    gate.withPermit {
                        val f = File(d, p.name)
                        if (f.exists() && f.length() == p.size && (p.sha256.isBlank() || sha256(f).equals(p.sha256, true))) return@withPermit
                        // spread parts over the two fastest sources, then fall through the rest
                        val order = (alive.indices).map { alive[(it + i % minOf(2, alive.size)) % alive.size] }.sortedBy { it.fails * 10 }
                        var err: Throwable? = null
                        for (round in 0 until 2) for (s in order) {
                            coroutineContext.ensureActive()
                            try {
                                fetchResumable(s.base + p.name, f, p.size) { n -> got.addAndGet(n); emit(hostOf(s.base)) }
                                if (p.sha256.isNotBlank() && !sha256(f).equals(p.sha256, true)) { got.addAndGet(-f.length()); f.delete(); throw IllegalStateException("part ${p.name} checksum") }
                                return@withPermit
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
                                err = e; synchronized(s) { s.fails++ }; Log.w(TAG, "part ${p.name} via ${s.base.take(50)}: ${e.message}")
                            }
                        }
                        throw err ?: IllegalStateException("part ${p.name} failed")
                    }
                }
            }.awaitAll()
        }
        // join + verify the whole APK
        val tmp = File(d, out.name + ".join")
        tmp.outputStream().use { o -> info.parts.forEach { p -> File(d, p.name).inputStream().use { it.copyTo(o, 256 * 1024) } } }
        if (info.sha256.isNotBlank() && !sha256(tmp).equals(info.sha256, true)) { tmp.delete(); info.parts.forEach { File(d, it.name).delete() }; throw IllegalStateException("Checksum mismatch") }
        out.delete(); tmp.renameTo(out)
        info.parts.forEach { File(d, it.name).delete() }
    }

    private suspend fun fetchSingle(ctx: Context, info: UpdateInfo, out: File) {
        val part = File(out.parentFile, out.name + ".part")
        var last: Throwable? = null
        val got = AtomicLong(if (part.exists()) part.length() else 0L)
        for (src in downloadSources(ctx, info)) {
            try {
                var lastEmit = 0L
                fetchResumable(src, part, info.size) { n ->
                    got.addAndGet(n); val now = System.currentTimeMillis()
                    if (now - lastEmit > 200) { lastEmit = now; _state.value = UpdateState.Downloading(info, if (info.size > 0) got.get().toFloat() / info.size else 0f, got.get(), hostOf(src)) }
                }
                out.delete(); part.renameTo(out); return
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { last = e }
        }
        throw last ?: IllegalStateException("No download mirror reachable")
    }

    /**
     * Downloads [url] into [f], resuming from its current length with a Range request. Gives up on a source that
     * delivers nothing for 12 s (read timeout) so the caller can switch.
     */
    private suspend fun fetchResumable(url: String, f: File, expected: Long, onBytes: (Long) -> Unit) {
        var have = if (f.exists()) f.length() else 0L
        if (expected > 0 && have > expected) { onBytes(-have); f.delete(); have = 0 }
        if (expected > 0 && have == expected) return
        val c = open(url, range = if (have > 0) "bytes=$have-" else null)
        try {
            if (have > 0 && c.responseCode == 200) { onBytes(-have); have = 0 } // server ignored Range: start over
            RandomAccessFile(f, "rw").use { raf ->
                raf.setLength(have); raf.seek(have)
                c.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf); if (n < 0) break
                        raf.write(buf, 0, n); onBytes(n.toLong())
                    }
                }
            }
        } finally { c.disconnect() }
        if (expected > 0 && f.length() != expected) throw IllegalStateException("short read ${f.length()}/$expected")
    }

    private fun hostOf(u: String) = runCatching { URL(u).host }.getOrDefault("")

    // ------------------------------------------------------------------ install / notify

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

    private fun canNotify(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun zh() = java.util.Locale.getDefault().language == "zh"

    private fun notify(ctx: Context, info: UpdateInfo, ready: Boolean) {
        if (!canNotify(ctx)) return
        val sp = sp(ctx)
        val key = if (ready) "notified_ready" else "notified_avail"
        if (sp.getInt(key, 0) == info.versionCode) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, if (zh()) "应用更新" else "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP); putExtra("ff_update", true) } ?: return
        val pi = PendingIntent.getActivity(ctx, 7051, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = if (zh()) "FocusFlight 新版本 ${info.versionName}" else "FocusFlight ${info.versionName} is available"
        val text = if (ready) (if (zh()) "已在后台下载完成，点按即可安装" else "Downloaded in the background — tap to install")
            else ((if (zh()) info.notesZh else null) ?: info.notes).take(120).ifBlank { if (zh()) "点按查看更新" else "Tap to update" }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(if (ready) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true).setOnlyAlertOnce(true).build()
        runCatching { nm.notify(7051, n); sp.edit().putInt(key, info.versionCode).apply() }
    }

    fun notifyAvailable(ctx: Context, info: UpdateInfo) = notify(ctx, info, ready = false)
    fun notifyReady(ctx: Context, info: UpdateInfo) = notify(ctx, info, ready = true)

    /** Daily background check (WorkManager, any network); idempotent. */
    fun schedule(ctx: Context, enabled: Boolean = true) {
        val wm = runCatching { WorkManager.getInstance(ctx.applicationContext) }.getOrNull() ?: return
        if (!enabled) { wm.cancelUniqueWork("ff-update"); return }
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS, 3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(6, TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork("ff-update", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    // ------------------------------------------------------------------ http

    private fun open(url: String, redirects: Int = 0, range: String? = null): HttpURLConnection {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000; readTimeout = 12_000; instanceFollowRedirects = false
            setRequestProperty("User-Agent", "FocusFlight-Updater")
            setRequestProperty("Accept-Encoding", "identity")
            if (range != null) setRequestProperty("Range", range)
        }
        val code = c.responseCode
        if (code in 300..399 && redirects < 5) {
            val loc = c.getHeaderField("Location") ?: throw IllegalStateException("redirect without location")
            c.disconnect(); return open(URL(URL(url), loc).toString(), redirects + 1, range)
        }
        if (code !in 200..299) { c.disconnect(); throw IllegalStateException("HTTP $code") }
        return c
    }

    private fun get(url: String): String = open(url).let { c -> c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() } }

    fun parse(json: String): UpdateInfo? = runCatching {
        val o = JSONObject(json)
        fun strs(k: String): List<String> = when (val a = o.opt(k)) {
            is JSONArray -> (0 until a.length()).map { a.getString(it) }
            is String -> listOf(a)
            else -> emptyList()
        }
        val sp = o.optJSONObject("split")
        val parts = sp?.optJSONArray("parts")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { p -> UpdatePart(p.getString("name"), p.optLong("size"), p.optString("sha256")) } } ?: emptyList()
        val bases = sp?.optJSONArray("bases")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        UpdateInfo(
            versionCode = o.getInt("versionCode"), versionName = o.optString("versionName"), notes = o.optString("notes"),
            notesZh = o.optString("notes_zh").ifBlank { null }, apk = strs("apk"), sha256 = o.optString("sha256"), size = o.optLong("size"),
            minSdk = o.optInt("minSdk", 26), force = o.optBoolean("force", false), parts = parts, partBases = bases,
        )
    }.getOrNull()?.takeIf { it.versionCode > 0 && (it.apk.isNotEmpty() || it.parts.isNotEmpty()) }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); var n: Int; while (i.read(b).also { n = it } >= 0) md.update(b, 0, n) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Daily background check: notify about a new version; on an unmetered network pre-download it. */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val info = Updater.fetchInfo(ctx) ?: return Result.retry()
        if (!Updater.newer(ctx, info)) return Result.success()
        if (Updater.readyFile(ctx, info) != null) { Updater.notifyReady(ctx, info); return Result.success() }
        if (!Updater.isUnmetered(ctx)) { Updater.notifyAvailable(ctx, info); return Result.success() }
        return runCatching { Updater.fetchApk(ctx, info) }.fold(
            onSuccess = { Updater.notifyReady(ctx, info); Result.success() },
            onFailure = { Updater.notifyAvailable(ctx, info); if (runAttemptCount < 3) Result.retry() else Result.success() },
        )
    }
}
