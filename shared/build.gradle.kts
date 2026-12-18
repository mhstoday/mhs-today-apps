// The part of MHS Today every app shares: the school calendar, bell schedule and Simple mode (a port
// of the site's JavaScript, checked against it by SchoolLogicTest), the day's timeline for tiles and
// widgets, and the mhstoday.com API. Plain Kotlin: no Android, so the phone app, the watch app and
// any later port can use it.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    // org.json is part of Android; elsewhere (the tests) it comes from Maven
    compileOnly(libs.org.json)
    testImplementation(libs.org.json)
    testImplementation(libs.junit)
}
