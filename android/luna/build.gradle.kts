import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val local = rootProject.file("../private/luna")
val config = JsonSlurper().parse(local.resolve("config.json")) as Map<*, *>
// Solo el modelo comprobado. No incorporar la configuración privada al APK.
val youtubeTv = (config["tvs"] as? Map<*, *>)?.values?.filterIsInstance<Map<*, *>>()
    ?.singleOrNull { it["model"] == "UN55MU6100" }
val youtubeIp = youtubeTv?.get("ip")?.toString().orEmpty()
if (youtubeIp.isNotEmpty()) {
    val parts = youtubeIp.split('.').map { it.toIntOrNull() ?: -1 }
    require(parts.size == 4 && parts.all { it in 0..255 } && parts.joinToString(".") == youtubeIp &&
        (parts[0] == 10 || parts[0] == 172 && parts[1] in 16..31 || parts[0] == 192 && parts[1] == 168))
}
val networkRes = layout.buildDirectory.dir("generated/lunaNetwork/res")
val sergioCert = local.resolve("android-res/raw/sergio_server.crt").isFile
val policyTemplate = file("security.xml")
val prepareLunaNetwork by tasks.registering {
    inputs.file(policyTemplate)
    inputs.property("youtubeIp",youtubeIp)
    inputs.property("sergioCert",sergioCert)
    outputs.dir(networkRes)
    doLast {
        // DIAL y RenderingControl usan HTTP local. El resto conserva la política HTTPS original.
        val exception = if (youtubeIp.isEmpty()) "" else
            """<domain-config cleartextTrafficPermitted="true"><domain includeSubdomains="false">$youtubeIp</domain></domain-config>"""
        val output = networkRes.get().file("xml/security.xml").asFile
        output.parentFile.mkdirs()
        val policy = if (!sergioCert) policyTemplate.readText() else policyTemplate.readText()
            .replace("</trust-anchors>", """<certificates src="@raw/sergio_server"/></trust-anchors>""")
        output.writeText(policy.replace("</network-security-config>",
            "$exception\n</network-security-config>"))
    }
}
tasks.named("preBuild") { dependsOn(prepareLunaNetwork) }

android {
    namespace = "cl.luna.remote"
    compileSdk = 35
    defaultConfig {
        applicationId = "cl.luna.remote"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "0.14"
        resValue("string","sergio_url",if (sergioCert) "https://${config["host"]}:8443/api/" else "")
        resValue("string","youtube_ip",youtubeIp)
        resValue("string", "server", "https://${config["host"]}:8743")
    }
    // Únicamente el certificado público. Nunca incluir el directorio privado completo.
    sourceSets["main"].res.srcDir(networkRes)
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
