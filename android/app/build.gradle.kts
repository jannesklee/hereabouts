plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The version: raise appVersionCode by one with every release. F-Droid's
// update check reads both lines (see docs/fdroid-release.md).
val appVersionCode = 1
val appVersionName = "0.1.0"

// One APK per processor type, as F-Droid builds it: -Phereabouts.abi=arm64-v8a.
// MapLibre's map library is 8–11 MB per type, so one APK with all four is
// about 42 MB. Each type gets its own version code, the version times 10 plus
// its number in this list (1–4): a phone that runs two types (64-bit ARM
// phones also run 32-bit ARM) is offered the higher one. Without the
// property: all types in one APK, number 0.
val abis = listOf("armeabi-v7a", "x86", "arm64-v8a", "x86_64")
val abi: String? = providers.gradleProperty("hereabouts.abi").orNull
require(abi == null || abi in abis) { "hereabouts.abi must be one of $abis" }

android {
    namespace = "de.jannesklee.hereabouts"
    // Compile against Android 17's 2nd update (37.2), as current Compose
    // requires. This only decides which APIs the code can see; the app runs
    // from Android 8 (minSdk) on.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "de.jannesklee.hereabouts"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode * 10 + (abi?.let { abis.indexOf(it) + 1 } ?: 0)
        versionName = appVersionName
        if (abi != null) ndk { abiFilters += abi }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // F-Droid signs its own builds. For a local test of a release
            // build: ./gradlew assembleRelease -Phereabouts.debugSign
            if (providers.gradleProperty("hereabouts.debugSign").isPresent) {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Without this, the APK carries a block of dependency information
    // encrypted for Google, which F-Droid can't check
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.maplibre)

    testImplementation(libs.junit)
    testImplementation(libs.json)
}
