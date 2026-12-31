import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_21 } }
tasks.compileJava { options.release = 21 }

sourceSets.main {
    // One copy of what extensions are written against: the Android app's own files.
    kotlin.srcDir("../../app/src/main/java")
    kotlin.include(
        "ani/dantotsu/extensions/**",
        "eu/kanade/tachiyomi/PreferenceScreen.kt",
        "eu/kanade/tachiyomi/animesource/**",
        "eu/kanade/tachiyomi/network/NetworkHelper.kt",
        "eu/kanade/tachiyomi/network/OkHttpExtensions.kt",
        "eu/kanade/tachiyomi/network/Requests.kt",
        "eu/kanade/tachiyomi/network/Progress*.kt",
        "eu/kanade/tachiyomi/network/interceptor/*RateLimitInterceptor.kt",
        "eu/kanade/tachiyomi/util/JsoupExtensions.kt",
        "eu/kanade/tachiyomi/util/JsonExtensions.kt",
        "eu/kanade/tachiyomi/util/RxExtension.kt",
        "tachiyomi/core/util/lang/RxCoroutineBridge.kt",
    )
    // The Android one reads the app's settings; this module has its own.
    kotlin.exclude { it.file.path.endsWith("app/src/main/java/eu/kanade/tachiyomi/network/NetworkHelper.kt") }
}

dependencies {
    api(project(":android-layer"))
    api(libs.okhttp)
    api(libs.jsoup)
    api(libs.injekt)
    api(libs.nanohttpd)
    api(libs.serialization.json.okio)
    compileOnly("org.jetbrains.compose.runtime:runtime:1.13.0")
}

/** Loads an apk and asks it for something: -Papk=path -Pquery=title */
tasks.register<JavaExec>("tryExtension") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "ani.dantotsu.extensions.TryExtensionKt"
    args(findProperty("apk") ?: "", findProperty("query") ?: "")
}
