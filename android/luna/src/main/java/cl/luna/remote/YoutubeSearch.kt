package cl.luna.remote

import java.net.URLEncoder

/** DIAL de la TV seleccionada. Un POST por búsqueda, sin emular teclado ni reenviar tras un error. */
internal object YoutubeSearch {
    // El receptor DIAL de The Frame devolvió 403 con las cabeceras del MU6100.
    fun headers(tv: TvTarget): Map<String,String> = if (tv.model == "QN43LS03AAGXZS")
        mapOf("Content-Type" to "text/plain", "Origin" to "package:cl.luna.remote")
    else mapOf("Content-Type" to "text/plain; charset=utf-8")

    fun payload(text: String): String {
        val query = text.trim()
        require(query.length in 1..200 && query.none { it.isISOControl() })
        return "launch=search&q=" + URLEncoder.encode(query,"UTF-8").replace("+","%20")
    }

    fun send(tv: TvTarget, text: String): String {
        val data = payload(text).toByteArray(Charsets.UTF_8)
        if (!SamsungTv.open(tv,youtube = true))
            return "No se pudo abrir YouTube en ${tv.name}."
        val request = SamsungTv.connection(tv.ip,8080,"/ws/apps/YouTube")
        return try {
            request.requestMethod = "POST"
            request.doOutput = true
            request.setFixedLengthStreamingMode(data.size)
            for ((name,value) in headers(tv)) request.setRequestProperty(name,value)
            if (Thread.currentThread().isInterrupted) return "Cancelado"
            request.outputStream.use { it.write(data) }
            if (request.responseCode in 200..299) "${tv.name} · Edita y toca la lupa para reemplazar"
            else "${tv.name} no aceptó la búsqueda."
        } finally { request.disconnect() }
    }
}
