package cl.luna.remote

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.annotation.TargetApi

/** Solo se instancia tras autorizar Dispositivos cercanos. Todos los callbacks usan el hilo principal. */
@TargetApi(28)
@SuppressLint("MissingPermission")
internal class BluetoothRemote(
    private val context: Context,
    private val adapter: BluetoothAdapter,
    private val otherHosts: List<String>,
    private val status: (String) -> Unit,
    private val ready: () -> Unit,
    private val connected: (BluetoothDevice) -> Unit,
    private val lost: () -> Unit
) : BluetoothProfile.ServiceListener {
    private var proxy: BluetoothHidDevice? = null
    private var closed = false
    private var registered = false
    private var target: BluetoothDevice? = null
    private val timer = Handler(Looper.getMainLooper())
    private var writing = false
    private var keyboard = Hid.key()
    private var mouse = Hid.mouse()
    private var media = byteArrayOf(0)
    private var previous: ByteArray? = null
    private var releasedAt = 0L
    private var lastClick = 0L
    val device get() = target
    fun allowed(host: BluetoothDevice) = host.address !in otherHosts

    fun start() {
        status("Preparando teclado y mouse…")
        if (!adapter.getProfileProxy(context, this, BluetoothProfile.HID_DEVICE)) {
            status("Este Android no ofrece el perfil de teclado Bluetooth.")
        } else timer.postDelayed({
            if (!registered && !closed) status("Sin perfil HID. Cierra otros teclados Bluetooth y reintenta.")
        }, 8000)
    }

    override fun onServiceConnected(profile: Int, service: BluetoothProfile) {
        if (closed) {
            adapter.closeProfileProxy(profile, service)
            return
        }
        val hid = service as BluetoothHidDevice
        proxy = hid
        val settings = BluetoothHidDeviceAppSdpSettings("Luna Remote", "Teclado y mouse", "Luna",
            BluetoothHidDevice.SUBCLASS1_COMBO, Hid.descriptor)
        if (!hid.registerApp(settings, null, null, context.mainExecutor, callback))
            status("No se pudo registrar el teclado. Cierra la otra app Bluetooth y reintenta.")
    }

    override fun onServiceDisconnected(profile: Int) {
        proxy = null
        registered = false
        if (!closed) disconnected("Se interrumpió Bluetooth. Vuelve a conectar.")
    }

    private fun disconnected(message: String) {
        timer.removeCallbacksAndMessages(null)
        writing = false
        target = null
        keyboard = Hid.key()
        mouse = Hid.mouse()
        media = byteArrayOf(0)
        previous = null
        lost()
        status(message)
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, active: Boolean) {
            if (closed) return
            registered = active
            if (!active) {
                disconnected("Perfil HID inactivo. Cierra otra app de teclado y vuelve a conectar.")
                return
            }
            Log.i("Luna", "Perfil HID registrado")
            ready()
        }

        override fun onConnectionStateChanged(host: BluetoothDevice, state: Int) {
            if (closed) return
            if (state == BluetoothProfile.STATE_CONNECTED) {
                // Android puede reconectar el televisor anterior al registrar el perfil HID.
                if (!allowed(host)) {
                    proxy?.disconnect(host)
                    return
                }
                if (target != null && target != host) return
                // No enviar datos automáticamente, incluso si la TV inició la conexión.
                target = host
                Log.i("Luna", "Enlace HID activo")
                connected(host)
            } else if (state == BluetoothProfile.STATE_DISCONNECTED && target == host) {
                disconnected("TV desconectada. Vuelve a conectar.")
            }
        }

        override fun onGetReport(host: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            if (closed || !allowed(host)) return
            val bytes = when {
                type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && id.toInt() == Hid.KEYBOARD -> byteArrayOf(0)
                id.toInt() == Hid.KEYBOARD -> keyboard
                id.toInt() == Hid.MOUSE -> mouse
                id.toInt() == Hid.MEDIA -> media
                else -> return
            }
            proxy?.replyReport(host, type, id, bytes)
        }

        override fun onSetReport(host: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            // El host notifica los LED del teclado. El mando no tiene luces físicas.
            if (!closed) proxy?.reportError(host, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    fun connect(host: BluetoothDevice) {
        if (!allowed(host)) return
        val hid = proxy ?: return
        if (hid.getConnectionState(host) == BluetoothProfile.STATE_CONNECTED) {
            target = host
            connected(host)
        } else {
            status("Conectando a ${host.name ?: "TV"}…")
            if (!hid.connect(host)) status("Inicia el enlace desde la TV con «Vincular».")
            else timer.postDelayed({
                if (target == null && !closed) status("La TV no respondió. Prueba «Vincular» desde la TV.")
            }, 12000)
        }
    }

    private fun report(id: Int, bytes: ByteArray): Boolean {
        val host = target ?: return false
        val ok = try { proxy?.sendReport(host, id, bytes) == true }
            catch (_: SecurityException) { false }
        if (!ok) {
            disconnected("Falló el envío Bluetooth. Revisa la conexión.")
            return false
        }
        when (id) {
            Hid.KEYBOARD -> keyboard = bytes
            Hid.MOUSE -> mouse = bytes
            Hid.MEDIA -> media = bytes
        }
        return true
    }

    fun pointer(buttons: Int, dx: Int = 0, dy: Int = 0, wheel: Int = 0) {
        if (writing) return
        if (buttons == 0 && mouse[0].toInt() != 0) lastClick = SystemClock.uptimeMillis()
        report(Hid.MOUSE, Hid.mouse(buttons, dx, dy, wheel))
    }

    fun volume(mask: Int, done: () -> Unit) {
        if (writing || target == null) return
        writing = true
        if (report(Hid.MEDIA, byteArrayOf(mask.toByte()))) timer.postDelayed({
            if (report(Hid.MEDIA, byteArrayOf(0))) {
                writing = false
                done()
            }
        }, 70)
    }

    // El ritmo se aplica al pulsar y soltar, sin dormir ni bloquear la interfaz.
    fun type(keys: List<ByteArray>, isText: Boolean, pace: Hid.Pace, live: Boolean = false, done: () -> Unit) {
        if (writing || target == null) return
        writing = true
        val frames = if (isText) Hid.frames(keys, pace) else
            listOf(Hid.Frame(keys.single(), if (keys.single()[2].toInt() == Hid.ENTER) 95 else 55),
                Hid.Frame(Hid.key(), 0))
        var index = 0
        fun next() {
            if (!writing || closed) return
            if (index == frames.size) {
                previous = if (isText) keys.last() else null
                releasedAt = SystemClock.uptimeMillis()
                writing = false
                done()
                return
            }
            val frame = frames[index++]
            if (!report(Hid.KEYBOARD, frame.bytes)) return
            if (frame.bytes[2].toInt() == Hid.ENTER) lastClick = SystemClock.uptimeMillis()
            timer.postDelayed(::next, frame.waitMs)
        }
        // La pantalla recién abierta puede consumir la primera pulsación.
        // Despertar el enlace con una liberación neutra y dejar que el campo reciba foco.
        if (live) {
            // No repetir el calentamiento del envío por frase en cada edición.
            val now = SystemClock.uptimeMillis()
            val delay = previous?.let { pace.rest(it, keys.first()) - (now - releasedAt) } ?: 0L
            val focus = if (lastClick == 0L) 0L else 2200L - (now - lastClick)
            timer.postDelayed(::next, maxOf(0L, delay, focus))
        } else if (isText) {
            val remaining = 2200L - (SystemClock.uptimeMillis() - lastClick)
            if (report(Hid.KEYBOARD, Hid.key())) timer.postDelayed(::next, remaining.coerceAtLeast(if (pace == Hid.Pace.FAST) 180L else 400L))
        } else next()
    }

    fun stop() {
        timer.removeCallbacksAndMessages(null)
        writing = false
        previous = null
        if (target != null) {
            if (media[0].toInt() != 0) report(Hid.MEDIA, byteArrayOf(0))
            report(Hid.KEYBOARD, Hid.key())
            report(Hid.MOUSE, Hid.mouse())
        }
    }

    fun close() {
        closed = true
        stop()
        proxy?.let { hid ->
            try {
                target?.let { hid.disconnect(it) }
                if (registered) hid.unregisterApp()
            } catch (_: SecurityException) { /* Se retiró el permiso. */ }
            adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
        }
        proxy = null
        target = null
    }
}
