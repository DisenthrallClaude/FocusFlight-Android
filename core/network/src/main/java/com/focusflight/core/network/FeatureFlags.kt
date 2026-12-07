package com.focusflight.core.network

/**
 * Release switches. DAILY_LIMIT: the free plan's "1 flight a day" quota and its "Come back tomorrow" sheet
 * (code kept, off for this release — gradle property ff.dailyLimit). Debug builds may force it on with the
 * launch extra `--ez dailyLimit true` (CI checks the sheet that way).
 */
object FeatureFlags {
    @Volatile var forceDailyLimit: Boolean = false
    val DAILY_LIMIT: Boolean get() = BuildConfig.DAILY_LIMIT || forceDailyLimit
}
