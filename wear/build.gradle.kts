plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.mhstoday.watch"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The phone app's ID: the phone and the watch only talk to each other (signing in on one signs the
        // other in, see SessionSync) when both apps have the same ID and signing key. (1.3 and older were
        // app.mhstoday.watch: a separate app, uninstall it.)
        applicationId = "app.mhstoday.phone"
        minSdk = 30 // Wear OS 3: every Pixel Watch
        targetSdk = 36
        versionCode = 10
        versionName = "1.5.0"
    }

    signingConfigs {
        // The standard Android debug key (password "android"), kept in the repo so every build can
        // update the app already on the watch. Not a secret: use your own key to publish it anywhere.
        getByName("debug") {
            storeFile = rootProject.file("debug-signing/debug.keystore")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sideloaded with adb, so the debug key is fine; swap in your own key to publish it.
            signingConfig = signingConfigs.getByName("debug")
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
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.work.runtime)
    implementation(libs.wear.input)
    implementation(libs.wear.ongoing)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.concurrent.futures)
    implementation(libs.complications.source)
    implementation(libs.protolayout.expression)

}
