package cl.luna.remote

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.*
import org.json.JSONObject
import java.net.Proxy
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Teclas de mando Tizen. No enviar texto ni códigos HID arbitrarios a este canal. */
internal enum class FrameKey {
    UP, DOWN, LEFT, RIGHT, ENTER, RETURN, VOLUP, VOLDOWN, MUTE;

    fun command() = """{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"KEY_$name","Option":"false","TypeOfRemote":"SendRemoteKey"}}"""

    companion object {
        fun navigation(code: Int) = when (code) {
            82 -> UP
            81 -> DOWN
            80 -> LEFT
            79 -> RIGHT
            Hid.ENTER -> ENTER
            41 -> RETURN
            else -> null
        }
        fun volume(mask: Int) = when (mask) {
            Hid.LOUDER -> VOLUP
            Hid.QUIETER -> VOLDOWN
            Hid.MUTE -> MUTE
            else -> null
        }
    }
}

/** Sesión bajo demanda. Solo el hilo principal cambia la cola y el dispositivo activo. */
internal class FrameRemote(private val tv: TvTarget, pin: String,
                           private val prefs: SharedPreferences, private val status: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val tokenKey = "remote_" + tv.model
    private var probe: Thread? = null
    private var socket: WebSocket? = null
    var ready = false
        private set
    private val pending = ArrayDeque<FrameKey>()
    private val timeout = Runnable { fail("Sin respuesta · Revisa el permiso en The Frame") }
    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY).followRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(4,TimeUnit.SECONDS).pingInterval(15,TimeUnit.SECONDS)
        // La TV presenta un certificado propio sin la IP en el nombre. Además del
        // ancla de Android para esta IP, exigir la huella exacta de esta pantalla.
        .hostnameVerifier { host, session ->
            host == tv.ip && MessageDigest.isEqual(Base64.getDecoder().decode(pin),
                MessageDigest.getInstance("SHA-256").digest(session.peerCertificates.first().encoded))
        }.build()

    init { require(tv.usesFrameRemote(pin)) }

    fun press(key: FrameKey) {
        if (pending.size >= 6) return
        // Al retomar una sesión conocida, mantener en orden los toques rápidos.
        // Durante la autorización inicial conservar únicamente el primero.
        if (!ready && pending.isNotEmpty()) {
            if (prefs.contains(tokenKey)) pending.addLast(key)
            return
        }
        pending.addLast(key)
        if (ready) {
            if (!pacing) drain.run()
            return
        }
        connect()
    }

    // Abrir el canal sin enviar ninguna tecla. En segundo plano no pedir permisos.
    fun connect(manual: Boolean = true) {
        if (socket != null || probe != null) return
        val token = prefs.getString(tokenKey,null)
        if (!manual && token == null) return
        status(if (token == null) "Pulsa Permitir en The Frame" else "Conectando mando a The Frame…")
        main.postDelayed(timeout,if (token == null) 25000L else 6000L)
        val task = Thread {
            val current = Thread.currentThread()
            val matches = runCatching { SamsungTv.matches(tv) }.getOrDefault(false)
            main.post {
                if (probe !== current) return@post
                probe = null
                if (!matches) return@post fail("Comprueba la conexión con The Frame")
                val url = HttpUrl.Builder().scheme("https").host(tv.ip).port(8002)
                    .addPathSegments("api/v2/channels/samsung.remote.control")
                    .addQueryParameter("name",Base64.getEncoder().encodeToString("Luna Remote".toByteArray()))
                if (token != null) url.addQueryParameter("token",token)
                socket = client.newWebSocket(Request.Builder().url(url.build()).build(),listener)
            }
        }
        probe = task
        task.start()
    }

    private var pacing = false
    private val drain = object : Runnable {
        override fun run() {
            pacing = pending.isNotEmpty()
            val key = pending.removeFirstOrNull() ?: return
            if (socket?.send(key.command()) != true) return fail("Mando desconectado · Toca para reintentar")
            main.postDelayed(this,150)
        }
    }

    private val listener = object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            val reply = runCatching { JSONObject(text) }.getOrNull() ?: return
            main.post {
                if (socket !== webSocket) return@post
                when (reply.optString("event")) {
                    "ms.channel.connect" -> if (!ready) {
                        val token = reply.optJSONObject("data")?.optString("token").orEmpty()
                        if (token.isNotBlank()) prefs.edit().putString(tokenKey,token).apply()
                        main.removeCallbacks(timeout)
                        ready = true
                        status("The Frame · Mando WiFi conectado")
                        drain.run()
                    }
                    "ms.channel.unauthorized" -> {
                        prefs.edit().remove(tokenKey).apply()
                        fail("Autoriza Luna Remote en The Frame")
                    }
                    "ms.channel.timeOut", "ms.error" -> fail("The Frame no aceptó el mando")
                }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            main.post {
                if (socket !== webSocket) return@post
                Log.w("Luna","Mando WiFi: " + t.javaClass.simpleName)
                fail("Mando sin conexión · Toca para reintentar")
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            main.post { if (socket === webSocket) fail("The Frame · Mando desconectado") }
        }
    }

    private fun fail(reason: String) {
        close()
        status(reason)
    }

    fun close() {
        main.removeCallbacksAndMessages(null)
        probe?.interrupt()
        probe = null
        socket?.cancel()
        socket = null
        ready = false
        pacing = false
        pending.clear()
    }
}
