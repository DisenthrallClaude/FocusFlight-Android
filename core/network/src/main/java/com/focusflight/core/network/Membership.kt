package com.focusflight.core.network

import android.content.Context
import com.focusflight.core.data.tx
import com.focusflight.core.network.model.AuthReq
import com.focusflight.core.network.model.QuotaReq
import com.focusflight.core.network.model.RedeemReq
import com.focusflight.core.network.model.UserDto
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the app knows about the account, the plan and this month's flights. */
data class MemberState(
    val username: String? = null,
    val plan: String = "free",
    val planExpiresAt: Long = 0,
    val month: String = Membership.monthKey(),
    val used: Int = 0,
    val limit: Int = Membership.FREE_FLIGHTS,
    /** null = not tried yet, false = the service could not be reached. */
    val online: Boolean? = null,
) {
    val signedIn: Boolean get() = username != null
    val isMember: Boolean get() = plan == "member" && planExpiresAt > System.currentTimeMillis()
    val remaining: Int get() = if (isMember) Int.MAX_VALUE else (limit - used).coerceAtLeast(0)
    val canFly: Boolean get() = isMember || used < limit
}

/**
 * Accounts (username + password), invite-code membership and the free plan's monthly quota
 * (5 flights per calendar month). Local first: the count is kept on the device (encrypted) and synced
 * with the server when it is reachable — the larger of the two wins, so going offline never resets it.
 * There is no in-app payment; membership is only granted by redeeming an invite code.
 */
object Membership {
    /** Free plan: one flight per local calendar day (user decision 2026-12-06 23:30, replaces 5 / month). */
    const val FREE_FLIGHTS = 1
    /** Accounts / invite codes are built but switched off for release (gradle property ff.accounts). */
    val ACCOUNTS_ENABLED: Boolean get() = BuildConfig.ACCOUNTS
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val _state = MutableStateFlow(MemberState())
    val state: StateFlow<MemberState> = _state
    private var store: SecureStore? = null
    private var appCtx: Context? = null
    /**
     * Base URLs in order: the ones update.json last announced (the service can move without an app update),
     * then BuildConfig.API_BASE_URL and BuildConfig.API_FALLBACKS. A transport failure moves to the next one;
     * the base that answered is remembered and tried first next time.
     */
    private fun bases(): List<String> {
        val sp = appCtx?.getSharedPreferences("ff_update", Context.MODE_PRIVATE)
        val remote = sp?.getString("api_bases", null)?.split('|').orEmpty()
        val all = (listOfNotNull(sp?.getString("api_ok", null)) + remote + BuildConfig.API_BASE_URL + BuildConfig.API_FALLBACKS.split('|'))
            .map { it.trim() }.filter { it.startsWith("https://") }.map { if (it.endsWith("/")) it else "$it/" }
        return all.distinct()
    }
    private val apis = HashMap<String, FocusFlightApi>()
    private fun apiFor(base: String) = synchronized(apis) { apis.getOrPut(base) { FocusFlightApi.create(base) } }

    /** Tries [block] against each base until one answers (HTTP errors are answers, not failover). */
    private suspend fun <T> withApi(block: suspend (FocusFlightApi) -> T): T {
        var last: IOException? = null
        for (b in bases()) {
            try {
                val r = block(apiFor(b))
                appCtx?.getSharedPreferences("ff_update", Context.MODE_PRIVATE)?.edit()?.putString("api_ok", b)?.apply()
                return r
            } catch (e: IOException) { last = e }
        }
        throw last ?: IOException("no API base")
    }

    /** Quota period = the local calendar day ("yyyy-MM-dd" in the device time zone); resets at local midnight. */
    fun monthKey(now: Long = System.currentTimeMillis()): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

    /** Milliseconds until the next local midnight (when the free flight comes back). */
    fun msUntilReset(now: Long = System.currentTimeMillis()): Long {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = now; add(java.util.Calendar.DAY_OF_YEAR, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        return (c.timeInMillis - now).coerceAtLeast(0)
    }

    @Volatile private var lastFlightAt = 0L

    /** Synchronous check used at Board (rolls over to a fresh day without waiting for the store). */
    fun canFlyNow(now: Long = System.currentTimeMillis()): Boolean {
        val s = _state.value
        if (s.isMember) return true
        if (now + 10 * 60_000L < lastFlightAt) return false
        val used = if (s.month == monthKey(now)) s.used else 0
        return used < s.limit
    }

    /** Anti-rollback: a clock set back before the last recorded takeoff keeps today's flight used. */
    private suspend fun guarded(day: String, used: Int): Int {
        val last = store?.get("last_flight_at")?.toLongOrNull() ?: return used
        lastFlightAt = last
        return if (System.currentTimeMillis() + 10 * 60_000L < last) maxOf(used, FREE_FLIGHTS) else used
    }

    fun init(context: Context) {
        if (store != null) return
        appCtx = context.applicationContext
        val st = SecureStore.get(context)
        store = st
        scope.launch {
            val m = monthKey()
            val used = guarded(m, st.get("quota_$m")?.toIntOrNull() ?: 0)
            val user = st.get("user")?.let { runCatching { Gson().fromJson(it, UserDto::class.java) }.getOrNull() }
            _state.value = MemberState(username = user?.username, plan = user?.plan ?: "free", planExpiresAt = user?.planExpiresAt ?: 0, month = m, used = used)
            if (ACCOUNTS_ENABLED) refresh()
        }
    }

    private suspend fun token(): String? = store?.get("token")

    private suspend fun saveUser(token: String?, u: UserDto?) {
        val st = store ?: return
        if (token != null) st.put("token", token)
        st.put("user", u?.let { Gson().toJson(it) })
        _state.value = _state.value.copy(username = u?.username, plan = u?.plan ?: "free", planExpiresAt = u?.planExpiresAt ?: 0)
    }

    /** Pulls the account + this month's server count (no-op when signed out or offline). */
    suspend fun refresh(): Result<Unit> = call {
        if (!ACCOUNTS_ENABLED) return@call
        val t = token() ?: return@call
        val me = withApi { it.me("Bearer $t") }
        saveUser(null, me.user)
        me.quota?.let { q -> mergeUsed(q.month, q.used) }
    }

    suspend fun register(username: String, password: String): Result<Unit> = call {
        val r = withApi { it.register(AuthReq(username.trim(), password)) }
        saveUser(r.token, r.user); pushLocalCount()
    }

    suspend fun login(username: String, password: String): Result<Unit> = call {
        val r = withApi { it.login(AuthReq(username.trim(), password)) }
        saveUser(r.token, r.user); refresh(); pushLocalCount()
    }

    suspend fun logout() { store?.put("token", null); saveUser(null, null) }

    suspend fun redeem(code: String): Result<Int> {
        var days = 0
        return call {
            val t = token() ?: throw IllegalStateException(tx("Sign in first to redeem an invite code"))
            val r = withApi { it.redeem("Bearer $t", RedeemReq(code.trim().uppercase(Locale.US))) }
            saveUser(null, r.user); days = r.planDays
        }.map { days }
    }

    /** Counts one flight against this month (call when a flight takes off). */
    fun consumeFlight() {
        val m = monthKey()
        val s = _state.value
        val used = (if (s.month == m) s.used else 0) + 1
        _state.value = s.copy(month = m, used = used)
        scope.launch {
            store?.put("quota_$m", used.toString())
            lastFlightAt = System.currentTimeMillis()
            store?.put("last_flight_at", lastFlightAt.toString())
            if (ACCOUNTS_ENABLED) call { val t = token() ?: return@call; val q = withApi { it.consume("Bearer $t", QuotaReq(m)) }.quota; mergeUsed(q.month, q.used) }
        }
    }

    /** Re-reads the month (a new calendar month resets the free count). */
    fun rollMonth() {
        val m = monthKey()
        scope.launch { _state.value = _state.value.copy(month = m, used = guarded(m, store?.get("quota_$m")?.toIntOrNull() ?: 0)) }
    }

    private suspend fun pushLocalCount() {
        val t = token() ?: return
        val s = _state.value
        runCatching { val q = withApi { it.quota("Bearer $t", s.month) }.quota; mergeUsed(q.month, q.used) }
    }

    private suspend fun mergeUsed(month: String, serverUsed: Int) {
        if (month != _state.value.month) return
        val used = maxOf(serverUsed, _state.value.used)
        _state.value = _state.value.copy(used = used)
        store?.put("quota_$month", used.toString())
    }

    /** Runs a service call, turning transport/HTTP failures into user-facing messages. */
    private suspend fun call(block: suspend () -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            block(); _state.value = _state.value.copy(online = true); Result.success(Unit)
        } catch (e: HttpException) {
            _state.value = _state.value.copy(online = true)
            val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
            val code = runCatching { Gson().fromJson(body, com.focusflight.core.network.model.ErrorRes::class.java).error }.getOrNull() ?: ""
            Result.failure(IllegalStateException(message(e.code(), code)))
        } catch (e: IOException) {
            _state.value = _state.value.copy(online = false)
            Result.failure(IllegalStateException(tx("The FocusFlight service can't be reached right now. Your flights still count on this phone — try again later.")))
        } catch (e: IllegalStateException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(tx("Something went wrong. Please try again.")))
        }
    }

    private fun message(http: Int, code: String): String = when (code) {
        "username_taken" -> tx("That username is taken")
        "invalid_username" -> tx("Use 3–24 letters, digits or _")
        "weak_password" -> tx("Password needs at least 8 characters")
        "bad_credentials" -> tx("Wrong username or password")
        "code_not_found" -> tx("That invite code doesn't exist")
        "code_expired" -> tx("That invite code has expired")
        "code_used_up" -> tx("That invite code has no uses left")
        "already_redeemed" -> tx("You've already redeemed this code")
        "unauthorized" -> tx("Please sign in again")
        "rate_limited" -> tx("Too many attempts — wait a minute")
        else -> if (http >= 500) tx("The FocusFlight service is having trouble. Try again later.") else tx("Request failed") + " ($http)"
    }
}
