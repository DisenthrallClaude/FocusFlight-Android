plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

val apiBase = (project.findProperty("ff.apiBaseUrl") as String?) ?: "https://focusflight-api.example.workers.dev/"
// Releases live on this repo's `downloads` branch (update.json + APK). Mainland China reaches GitHub raw
// unreliably, so every GitHub URL is tried through accelerator mirrors first (measured 2026-12-06 from CN
// probes: ghfast.top 5/5, gh-proxy.com 5/5, ghproxy.net 5/5 but slow), then directly.
val repoRaw = "https://raw.githubusercontent.com/DisenthrallClaude/FocusFlight-Android/downloads"
// round 5 (globalping CN probes 2026-12-08): gh-proxy.com 3/3, ghfast.top 2/3, ghproxy.net 0/3; jsDelivr: gcore 3/3,
// testingcf 3/3, cdn 0/3, fastly 301. update.json is tiny, so the first answering pair wins.
val ghMirrors = listOf("https://gh-proxy.com/", "https://ghfast.top/", "https://ghproxy.net/").joinToString("|")
val updateUrls = listOf(
    "https://gh-proxy.com/$repoRaw/update.json",
    "https://ghfast.top/$repoRaw/update.json",
    "https://gcore.jsdelivr.net/gh/DisenthrallClaude/FocusFlight-Android@downloads/update.json",
    "https://testingcf.jsdelivr.net/gh/DisenthrallClaude/FocusFlight-Android@downloads/update.json",
    "${apiBase.trimEnd('/')}/v1/update",
    "$repoRaw/update.json",
).joinToString("|")
// extra account-service base URLs tried after ff.apiBaseUrl (workers.dev is unreachable from mainland China)
val apiFallbacks = ((project.findProperty("ff.apiFallbacks") as String?) ?: "").trim()

android {
    namespace = "com.focusflight.core.network"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
        buildConfigField("String", "API_BASE_URL", "\"$apiBase\"")
        buildConfigField("String", "UPDATE_URLS", "\"$updateUrls\"")
        buildConfigField("String", "GH_MIRRORS", "\"$ghMirrors\"")
        buildConfigField("String", "API_FALLBACKS", "\"$apiFallbacks\"")
        // accounts / invite codes: off for release until the service is reachable from mainland China
        buildConfigField("boolean", "ACCOUNTS", ((project.findProperty("ff.accounts") as String?) ?: "false"))
        buildConfigField("boolean", "DAILY_LIMIT", ((project.findProperty("ff.dailyLimit") as String?) ?: "false"))
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core:data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.coroutines.android)
    api(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime)
}
