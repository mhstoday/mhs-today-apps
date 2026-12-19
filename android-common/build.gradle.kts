// What the Android apps (watch and phone) share on top of :shared: the copy of the calendar and your
// classes kept on the device (Repo), the background sync, and signing in (pasted, over adb, or from the other device).
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.mhstoday.common"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    api(project(":shared"))
    implementation(libs.core.ktx)
    implementation(libs.work.runtime)
    implementation(libs.play.services.wearable) // signing in on the phone signs the watch in too (SessionSync)
}
