// The start of 2.0: a build of its own, so the Android app and its build stay as they are.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
rootProject.name = "editotsu-kmp"
include(":shared", ":android-layer", ":core", ":desktop", ":linux")
