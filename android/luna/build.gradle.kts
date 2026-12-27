import groovy.json.JsonSlurper
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val local = rootProject.file("../private/luna")
val config = JsonSlurper().parse(local.resolve("config.json")) as Map<*, *>
// Empaquetar únicamente las dos direcciones privadas declaradas y verificadas.
val tvs = (config["tvs"] as? Map<*, *>)?.values?.filterIsInstance<Map<*, *>>().orEmpty()
fun tvIp(model: String) = tvs.singleOrNull { it["model"] == model }?.get("ip")?.toString().orEmpty()
val muIp = tvIp("UN55MU6100")
val frameIp = tvIp("QN43LS03AAGXZS")
val tvIps = listOf(muIp,frameIp).filter { it.isNotEmpty() }
require(tvIps.distinct().size == tvIps.size) { "Cada TV necesita su propia IP" }
for (ip in tvIps) {
    val parts = ip.split('.').map { it.toIntOrNull() ?: -1 }
    require(parts.size == 4 && parts.all { it in 0..255 } && parts.joinToString(".") == ip &&
        (parts[0] == 10 || parts[0] == 172 && parts[1] in 16..31 || parts[0] == 192 && parts[1] == 168))
}
val networkRes = layout.buildDirectory.dir("generated/lunaNetwork/res")
val sergioCert = local.resolve("android-res/raw/sergio_server.crt").isFile
// El certificado del mando solo es válido para la IP configurada de The Frame.
val frameCert = local.resolve("android-res/raw/frame_server.crt")
val framePin = if (frameIp.isEmpty() || !frameCert.isFile) "" else frameCert.inputStream().use {
    val leaf = CertificateFactory.getInstance("X.509").generateCertificate(it)
    Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(leaf.encoded))
}
val policyTemplate = file("security.xml")
val prepareLunaNetwork by tasks.registering {
    inputs.file(policyTemplate)
    inputs.property("tvIps",tvIps)
    inputs.property("sergioCert",sergioCert)
    inputs.property("framePin",framePin)
    inputs.property("frameIp",frameIp)
    outputs.dir(networkRes)
    doLast {
        // DIAL y RenderingControl usan HTTP local. El resto conserva la política HTTPS original.
        val exception = tvIps.joinToString("\n") { ip ->
            val trust = if (ip == frameIp && framePin.isNotEmpty())
                """<trust-anchors><certificates src="@raw/frame_server"/></trust-anchors>""" else ""
            """<domain-config cleartextTrafficPermitted="true"><domain includeSubdomains="false">$ip</domain>$trust</domain-config>"""
        }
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
        versionCode = 17
        versionName = "0.17"
        resValue("string","frame_pin",framePin)
        resValue("string","sergio_url",if (sergioCert) "https://${config["host"]}:8443/api/" else "")
        resValue("string","mu_ip",muIp)
        resValue("string","frame_ip",frameIp)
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
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
}
