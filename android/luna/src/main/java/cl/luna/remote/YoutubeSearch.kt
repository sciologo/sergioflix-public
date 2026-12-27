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
        if (!SamsungTv.open(ip,youtube = true))
            return "No se pudo abrir YouTube en el MU6100."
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
