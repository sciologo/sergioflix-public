import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val local = rootProject.file("../private/luna")
val config = JsonSlurper().parse(local.resolve("config.json")) as Map<*, *>
android {
    namespace = "cl.luna.remote"
    compileSdk = 35
    defaultConfig {
        applicationId = "cl.luna.remote"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.5"
        resValue("string", "server", "https://${config["host"]}:8743")
    }
    // Únicamente el certificado público. Nunca incluir el directorio privado completo.
    sourceSets["main"].res.srcDir(local.resolve("android-res"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
