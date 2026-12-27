package cl.luna.remote

import android.content.SharedPreferences
import org.json.JSONObject
import java.net.Proxy
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** El teléfono abre la app. Solo el asistente de la TV ejecuta la consulta. */
internal class SergioSearch(private val base: String, private val prefs: SharedPreferences) {
    private val key get() = prefs.getString("sergioKey",null)
    val paired get() = !key.isNullOrBlank()

    private fun post(path: String, data: JSONObject, token: String? = null): Pair<Int,String> {
        val request = URL(base + path).openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        return try {
            request.instanceFollowRedirects = false
            request.connectTimeout = 3500
            request.readTimeout = if (token == null) 6000 else 25000
            request.requestMethod = "POST"
            request.doOutput = true
            request.setRequestProperty("Content-Type","application/json")
            if (token != null) request.setRequestProperty("X-API-Key",token)
            val bytes = data.toString().toByteArray(Charsets.UTF_8)
            request.setFixedLengthStreamingMode(bytes.size)
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            request.outputStream.use { it.write(bytes) }
            val status = request.responseCode
            status to if (status == 200) request.inputStream.bufferedReader().use { it.readText() } else ""
        } finally { request.disconnect() }
    }

    fun pair(code: String): Boolean {
        val (status,body) = post("devices/pair",JSONObject().put("code",code))
        if (status != 200) return false
        val token = JSONObject(body).getString("api_key")
        require(token.isNotBlank())
        prefs.edit().putString("sergioKey",token).apply()
        return true
    }

    fun send(tv: TvTarget, query: String): String {
        val phrase = query.trim()
        if (phrase.length !in 2..200 || phrase.any { it.isISOControl() })
            return "Usa entre 2 y 200 caracteres."
        val token = key ?: return "Toca la S para vincular SergioFlix."
        if (!SamsungTv.open(tv,youtube = false)) return "No se pudo abrir SergioFlix en ${tv.name}."
        val data = JSONObject().put("target",tv.ip).put("prompt",phrase)
        return when (post("luna/buscar",data,token).first) {
            204 -> "SergioFlix · Consulta recibida en ${tv.name}"
            401 -> {
                prefs.edit().remove("sergioKey").apply()
                "Vuelve a vincular SergioFlix con la lupa."
            }
            409 -> "Hay otra consulta en curso."
            504 -> "La TV no confirmó la consulta. Revisa SergioFlix."
            else -> "Revisa la conexión de Luna con el servidor de SergioFlix."
        }
    }
}
