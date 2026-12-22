plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.mhstoday.phone"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The watch app has this ID too: the phone and the watch only talk to each other (signing in on one
        // signs the other in, see SessionSync) when both apps have the same ID and signing key.
        applicationId = "app.mhstoday.phone"
        minSdk = 26 // Android 8
        targetSdk = 36
        versionCode = 8
        versionName = "2.5.0"
        buildConfigField("boolean", "DEMO", "false")
    }

    signingConfigs {
        // Release builds use the release key when ANDROID_KEYSTORE (+ _PASSWORD, ANDROID_KEY_ALIAS) is set:
        // the release workflow sets it from the repository's secrets. Phone and watch must share one key.
        // Without it (local builds) they use your own Android debug key.
        System.getenv("ANDROID_KEYSTORE")?.takeIf { it.isNotBlank() }?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        // "MHS Today (preview)": signed in as a made-up student with sample data (data/Demo.kt), installed
        // next to the real app, to see every page without an account
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            buildConfigField("boolean", "DEMO", "true")
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":shared"))
    implementation(project(":android-common"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.work.runtime)
    implementation(libs.browser)
}
