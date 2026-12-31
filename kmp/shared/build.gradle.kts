import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

kotlin {
    jvm { compilerOptions { jvmTarget = JvmTarget.JVM_21 } }

    sourceSets {
        commonMain {
            // One copy of the code: what is already free of Android is read from the app itself.
            kotlin.srcDir("../../app/src/main/java")
            kotlin.include("ani/dantotsu/shared/**", "ani/dantotsu/together/*.kt")
            dependencies {
                api(libs.coroutines.core)
                api(libs.serialization.json)
                implementation("io.ktor:ktor-client-core:3.6.3")
            }
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        jvmMain.dependencies { implementation("io.ktor:ktor-client-java:3.6.3") }
    }
}
