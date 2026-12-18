pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "mhs-today-apps"

include(":shared") // schedule logic and mhstoday.com, used by every app
include(":android-common") // what the Android apps share: offline copy, sign-in, background sync
include(":wear")   // Wear OS watch app
include(":phone")  // Android phone app
