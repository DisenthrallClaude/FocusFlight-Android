plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// versionCode grows with every CI run (GitHub run number), so each build can update the previous one
val ciRun = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
// Release signing: the fixed FocusFlight release key, provided by CI secrets (never committed).
// Without them the release APK is produced unsigned and is signed offline with the same key (work/tools/sign.sh).
val ksPath = System.getenv("FF_KEYSTORE_PATH")?.takeIf { file(it).exists() }

android {
    namespace = "com.focusflight.club"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.focusflight.club"
        minSdk = 26
        targetSdk = 35
        versionCode = 1000 + ciRun
        versionName = "1.3.$ciRun"
        // phones (64/32-bit ARM) + the x86_64 CI emulator; 32-bit x86 dropped to keep the APK lean
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    signingConfigs {
        if (ksPath != null) create("release") {
            storeFile = file(ksPath)
            storeType = "pkcs12"
            storePassword = System.getenv("FF_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("FF_KEY_ALIAS") ?: "focusflight"
            keyPassword = System.getenv("FF_KEY_PASSWORD") ?: System.getenv("FF_KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            // R8 off for now: the release must behave exactly like the debug build the emulator verifies
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (ksPath != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    androidResources { noCompress += listOf("glb") }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxHeapSize = "2g" }
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:location"))
    implementation(project(":core:network"))
    implementation(project(":feature:focus"))
    implementation(project(":feature:stats"))
    implementation(project(":feature:archive"))
    implementation(project(":feature:flight"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
}
