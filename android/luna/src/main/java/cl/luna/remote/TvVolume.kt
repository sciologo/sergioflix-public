package cl.luna.remote

import java.io.IOException
import java.util.ArrayDeque

/** RenderingControl de la TV seleccionada. El nivel siempre parte del valor real. */
internal object TvVolume {
    private const val SERVICE = "urn:schemas-upnp-org:service:RenderingControl:1"
    private val level = Regex("<CurrentVolume>\\s*([0-9]{1,3})\\s*</CurrentVolume>")
    private val muted = Regex("<CurrentMute>\\s*(0|1|true|false)\\s*</CurrentMute>")

    // Agrupar solo pasos consecutivos del mismo signo. Nunca saltar un silencio
    // ni invertir el orden en los extremos de la escala.
    fun takeSteps(key: Int, queue: ArrayDeque<Int>): Int {
        var count = 1
        while (key != Hid.MUTE && queue.peekFirst() == key && count < 5) {
            queue.removeFirst()
            count++
        }
        return count
    }

    fun send(tv: TvTarget, key: Int, steps: Int): String {
        if (!SamsungTv.matches(tv)) throw IOException("Modelo distinto")
        return change(key,steps) { action, argument -> call(tv.ip, action, argument) }
    }

    fun change(key: Int, steps: Int = 1, request: (String,String) -> String): String {
        require(steps in 1..5 && (key != Hid.MUTE || steps == 1))
        fun getVolume() = level.find(request("GetVolume",""))?.groupValues?.get(1)
            ?.toInt()?.takeIf { it in 0..100 } ?: throw IOException("Volumen desconocido")
        fun getMute() = when (muted.find(request("GetMute",""))?.groupValues?.get(1)) {
            "0","false" -> false
            "1","true" -> true
            else -> throw IOException("Silencio desconocido")
        }

        if (key == Hid.MUTE) {
            val value = if (getMute()) 0 else 1
            request("SetMute","<DesiredMute>$value</DesiredMute>")
            return if (getMute()) "Silencio activado" else "Sonido activado"
        }
        val step = when (key) {
            Hid.LOUDER -> 1
            Hid.QUIETER -> -1
            else -> throw IllegalArgumentException()
        }
        val current = getVolume()
        val target = (current + step * steps).coerceIn(0,100)
        if (target == current) return "Volumen $current"
        request("SetVolume","<DesiredVolume>$target</DesiredVolume>")
        // No confundir el acuse HTTP con la lectura del nuevo nivel.
        return "Volumen ${getVolume()}"
    }

    private fun call(ip: String, action: String, argument: String): String {
        val xml = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"
            s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
            <s:Body><u:$action xmlns:u="$SERVICE"><InstanceID>0</InstanceID>
            <Channel>Master</Channel>$argument</u:$action></s:Body></s:Envelope>"""
        val bytes = xml.toByteArray(Charsets.UTF_8)
        val conn = SamsungTv.connection(ip,9197,"/upnp/control/RenderingControl1")
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.setRequestProperty("Content-Type","text/xml; charset=\"utf-8\"")
            conn.setRequestProperty("SOAPAction","\"$SERVICE#$action\"")
            if (Thread.currentThread().isInterrupted) throw IOException("Cancelado")
            conn.outputStream.use { it.write(bytes) }
            if (conn.responseCode != 200) throw IOException("RenderingControl")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
    }
}
