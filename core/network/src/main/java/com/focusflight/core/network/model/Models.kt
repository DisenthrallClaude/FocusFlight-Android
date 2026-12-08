package com.focusflight.core.network.model

import com.google.gson.annotations.SerializedName

data class AuthReq(@SerializedName("username") val username: String, @SerializedName("password") val password: String)

data class UserDto(
    @SerializedName("id") val id: String = "",
    @SerializedName("username") val username: String = "",
    /** "free" | "member" */
    @SerializedName("plan") val plan: String = "free",
    /** Unix ms; 0 = never / not a member. */
    @SerializedName("planExpiresAt") val planExpiresAt: Long = 0,
)

data class QuotaDto(
    @SerializedName("month") val month: String = "",
    @SerializedName("used") val used: Int = 0,
    /** -1 = unlimited (member). */
    @SerializedName("limit") val limit: Int = 5,
)

data class AuthRes(@SerializedName("token") val token: String = "", @SerializedName("user") val user: UserDto = UserDto())
data class MeRes(@SerializedName("user") val user: UserDto = UserDto(), @SerializedName("quota") val quota: QuotaDto? = null)
data class RedeemReq(@SerializedName("code") val code: String)
data class RedeemRes(
    @SerializedName("user") val user: UserDto = UserDto(),
    @SerializedName("planDays") val planDays: Int = 0,
    @SerializedName("remainingUses") val remainingUses: Int = 0,
)
data class QuotaReq(@SerializedName("month") val month: String, @SerializedName("flightId") val flightId: String? = null)
data class QuotaRes(@SerializedName("quota") val quota: QuotaDto = QuotaDto(), @SerializedName("allowed") val allowed: Boolean = true)
data class ErrorRes(@SerializedName("error") val error: String = "", @SerializedName("message") val message: String = "")

/** update.json published next to every release (Gitee Release + mirrors). */
data class UpdateInfo(
    @SerializedName("versionCode") val versionCode: Int = 0,
    @SerializedName("versionName") val versionName: String = "",
    @SerializedName("notes") val notes: String = "",
    @SerializedName("notes_zh") val notesZh: String? = null,
    /** One URL or several mirrors, tried in order. */
    @SerializedName("apk") val apk: List<String> = emptyList(),
    @SerializedName("sha256") val sha256: String = "",
    @SerializedName("size") val size: Long = 0,
    @SerializedName("minSdk") val minSdk: Int = 26,
    @SerializedName("force") val force: Boolean = false,
    /** Round 5: the APK split into < 20 MB parts (joined + verified against [sha256]). */
    val parts: List<UpdatePart> = emptyList(),
    /** Base URLs the parts are published under (part URL = base + name). */
    val partBases: List<String> = emptyList(),
)

data class UpdatePart(val name: String, val size: Long, val sha256: String)
