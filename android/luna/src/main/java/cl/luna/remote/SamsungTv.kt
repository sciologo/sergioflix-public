package cl.luna.remote

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

/** Solo la IP local configurada en el APK. Verificar el modelo antes de operar. */
internal object SamsungTv {
    fun isMu6100(ip: String) = read(ip,"").getJSONObject("device").optString("modelName") == "UN55MU6100"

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
