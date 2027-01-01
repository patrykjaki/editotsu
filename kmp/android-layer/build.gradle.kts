import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_21; suppressWarnings = true } }
tasks.compileJava { options.isWarnings = false; options.release = 21 }

// Not used yet: the browser (Chromium, for sites with a check) and a second JavaScript engine. The first one is rewritten in src, over a
// library of a tenth of the size.
val leftOut = listOf(
    "xyz/nulldev/androidcompat/webkit/Kcef*", "xyz/nulldev/androidcompat/webkit/CefHelper.kt",
    "xyz/nulldev/androidcompat/AndroidCompatInitializer.kt", "app/cash/quickjs/QuickJs.java", "com/squareup/duktape/**",
    "com/android/webview/**", "org/chromium/**",
)

sourceSets.main {
    java.setSrcDirs(listOf("suwayomi/compat"))
    java.exclude(leftOut)
    kotlin.setSrcDirs(listOf("src/main/kotlin", "suwayomi/compat", "suwayomi/config", "suwayomi/loader"))
    kotlin.exclude(leftOut)
}

/**
 * The names of Android's classes, from the installed SDK, without those that Java has itself and those rewritten in
 * `suwayomi/compat`. What is left only throws "Stub!".
 */
val androidNames by tasks.registering(Jar::class) {
    val sdk = providers.environmentVariable("ANDROID_HOME").orElse("${System.getProperty("user.home")}/Library/Android/sdk")
    val rewritten = file("suwayomi/compat").let { root ->
        root.walk().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath.substringBeforeLast('.') }.toSet()
    }
    archiveFileName = "android-names.jar"
    destinationDirectory = layout.buildDirectory.dir("androidNames")
    from(sdk.map { zipTree("$it/platforms/android-36/android.jar") }) {
        include("android/**/*.class", "dalvik/**/*.class")
        exclude { it.path.removeSuffix(".class").substringBefore('$').removeSuffix("Kt") in rewritten }
    }
    includeEmptyDirs = false
}

dependencies {
    api(files(androidNames))
    api(libs.coroutines.core)
    api(libs.serialization.json)
    api(libs.rxjava)
    api(libs.jsoup)
    implementation("io.github.dokar3:quickjs-kt-jvm:1.1.5")
    api("com.fasterxml.jackson.core:jackson-annotations:2.23")
    api("io.insert-koin:koin-core:4.2.2")
    api("net.dongliu:apk-parser:2.6.10")
    api("de.femtopedia.dex2jar:dex-translator:2.4.39")
    api("de.femtopedia.dex2jar:dex-tools:2.4.39")
    implementation(kotlin("reflect"))
    implementation("ch.qos.logback:logback-classic:1.6.8")
    implementation("io.github.oshai:kotlin-logging-jvm:8.0.7")
    api("com.typesafe:config:1.4.10")
    implementation("io.github.config4k:config4k:0.7.0")
    implementation("ca.gosyer:kotlin-multiplatform-appdirs:2.0.0")
    implementation("com.russhwolf:multiplatform-settings-jvm:1.3.0")
    implementation("com.russhwolf:multiplatform-settings-serialization-jvm:1.3.0")
    implementation("com.ibm.icu:icu4j:79.1")
    implementation("com.github.usefulness:webp-imageio:0.11.0")
    implementation("com.twelvemonkeys.imageio:imageio-jpeg:3.15.3")
    compileOnly("xmlpull:xmlpull:1.1.3.4a")
    compileOnly("com.android.tools.build:apksig:9.5.3")
    compileOnly("androidx.annotation:annotation:1.11.0")
}
