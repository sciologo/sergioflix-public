package cl.luna.remote

import java.net.URLEncoder

/** DIAL del MU6100. Un POST por búsqueda, sin emular teclado ni reenviar tras un error. */
internal object YoutubeSearch {
    fun payload(text: String): String {
        val query = text.trim()
        require(query.length in 1..200 && query.none { it.isISOControl() })
        return "launch=search&q=" + URLEncoder.encode(query,"UTF-8").replace("+","%20")
    }

    fun send(ip: String, text: String): String {
        val data = payload(text).toByteArray(Charsets.UTF_8)
        // Si cambió la IP o la app visible, no enviar la consulta a otro equipo.
        if (!SamsungTv.isMu6100(ip))
            return "La TV no coincide con el MU6100. Revisa la red."
        val app = SamsungTv.read(ip,"applications/111299001912")
        if (app.optString("name") != "YouTube" || !app.optBoolean("visible"))
            return "Abre YouTube en el MU6100 y toca la lupa."
        val request = SamsungTv.connection(ip,8080,"/ws/apps/YouTube")
        return try {
            request.requestMethod = "POST"
            request.doOutput = true
            request.setFixedLengthStreamingMode(data.size)
            request.setRequestProperty("Content-Type","text/plain; charset=utf-8")
            if (Thread.currentThread().isInterrupted) return "Cancelado"
            request.outputStream.use { it.write(data) }
            if (request.responseCode in 200..299) "MU6100 · Edita y toca la lupa para reemplazar"
            else "El MU6100 no aceptó la búsqueda."
        } finally { request.disconnect() }
    }
}
