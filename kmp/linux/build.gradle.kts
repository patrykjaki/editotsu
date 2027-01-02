import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

// 25: Java-GI reaches GTK through java.lang.foreign.
kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_25 } }
java { targetCompatibility = JavaVersion.VERSION_25 }

dependencies {
    implementation(project(":shared"))
    implementation(project(":core"))
    implementation(project(":desktop"))
    implementation(compose.desktop.common)
    runtimeOnly(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:1.13.0")
    // Comes with Compose, which asks it when a dialog is to close.
    compileOnly("androidx.navigationevent:navigationevent:1.1.1")
    implementation("org.java-gi:gtk:1.0.0-RC3")
    implementation("org.java-gi:adw:1.0.0-RC3")
    implementation("org.java-gi:secret:1.0.0-RC3")
}

/** What the app needs on Linux x64, whatever system builds it: everything of its own, with Linux's part of Skia. */
val linuxParts by configurations.creating {
    extendsFrom(configurations.implementation.get(), configurations.runtimeOnly.get())
    attributes {
        attributeProvider(Usage.USAGE_ATTRIBUTE, provider { objects.named<Usage>(Usage.JAVA_RUNTIME) })
        attribute(org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.attribute, org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm)
    }
    exclude("org.jetbrains.skiko", "skiko-awt-runtime-macos-arm64")
    exclude("org.jetbrains.skiko", "skiko-awt-runtime-macos-x64")
    exclude("org.jetbrains.skiko", "skiko-awt-runtime-windows-x64")
}
dependencies {
    linuxParts(compose.desktop.linux_x64)
    linuxParts("org.libtorrent4j:libtorrent4j-linux:${libs.versions.libtorrent4j.get()}")
}

// Also written by an unpacked folder, for links to find the app.
tasks.processResources { from("flatpak") { include("*.desktop") } }

/** A folder to unpack and start on Linux (`./editotsu.sh`), keeping every jar's service files intact. */
tasks.register<Zip>("linuxZip") {
    archiveFileName = "Editotsu-linux-test.zip"
    destinationDirectory = layout.buildDirectory
    isZip64 = true
    into("Editotsu") {
        from("src/main/linux") {
            filePermissions { unix("rwxr-xr-x") }
        }
        into("lib") {
            from(tasks.jar, linuxParts)
            eachFile { name = "${name.removeSuffix(".jar")}-${file.parentFile.name.take(8)}.jar" }
        }
    }
}

/** Plays through the app without GTK, on any system. */
tasks.register<JavaExec>("tryPage") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "ani.dantotsu.linux.TryPageKt"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    args(findProperty("to") ?: temporaryDir.path)
}
