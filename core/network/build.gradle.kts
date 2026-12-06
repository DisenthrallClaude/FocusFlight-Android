plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

val apiBase = (project.findProperty("ff.apiBaseUrl") as String?) ?: "https://focusflight-api.example.workers.dev/"
val giteeOwner = (project.findProperty("ff.giteeOwner") as String?) ?: "focusflight"
// update.json mirrors, tried in order: Gitee raw (CN direct) → jsDelivr (CN CDN) → GitHub raw
val updateUrls = listOf(
    "https://gitee.com/$giteeOwner/focusflight-releases/raw/master/update.json",
    "https://gitee.com/$giteeOwner/focusflight-releases/raw/main/update.json",
    "https://cdn.jsdelivr.net/gh/DisenthrallClaude/FocusFlight-Android@downloads/update.json",
    "https://raw.githubusercontent.com/DisenthrallClaude/FocusFlight-Android/downloads/update.json",
).joinToString("|")

android {
    namespace = "com.focusflight.core.network"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
        buildConfigField("String", "API_BASE_URL", "\"$apiBase\"")
        buildConfigField("String", "UPDATE_URLS", "\"$updateUrls\"")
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
}
