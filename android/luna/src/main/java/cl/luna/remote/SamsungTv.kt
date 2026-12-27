package cl.luna.remote

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

/** Solo las IP locales configuradas en el APK. Verificar el modelo antes de operar. */
internal object SamsungTv {
    // Usar solo las dos apps conocidas y esperar a que Tizen las traiga al frente.
    fun open(tv: TvTarget, youtube: Boolean): Boolean {
        if (!matches(tv)) return false
        val ip = tv.ip
        val app = if (youtube) "applications/111299001912" else "applications/SergioFlx1.SergioFlix"
        val name = if (youtube) "YouTube" else "SergioFlix"
        val status = read(ip,app)
        if (status.optString("name") != name) return false
        if (status.optBoolean("visible")) return true
        val launch = connection(ip,8001,"/api/v2/$app")
        try {
            launch.requestMethod = "POST"
            launch.doOutput = true
            launch.setFixedLengthStreamingMode(0)
            if (Thread.currentThread().isInterrupted) return false
            launch.outputStream.close()
            if (launch.responseCode !in 200..299) return false
        } finally { launch.disconnect() }
        repeat(15) {
            Thread.sleep(600)
            if (read(ip,app).optBoolean("visible")) return true
        }
        return false
    }

    fun matches(tv: TvTarget) = tv.matches(read(tv.ip,"").getJSONObject("device").optString("modelName"))

    fun connection(ip: String, port: Int, path: String) =
        (URL("http",ip,port,path).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
            connectTimeout = 1800
            readTimeout = 2500
            instanceFollowRedirects = false
            useCaches = false
        }

    fun read(ip: String, path: String): JSONObject {
        val request = connection(ip,8001,"/api/v2/$path")
        return try {
            if (request.responseCode != 200) throw IOException()
            JSONObject(request.inputStream.bufferedReader().use { it.readText() })
        } finally { request.disconnect() }
    }
}
