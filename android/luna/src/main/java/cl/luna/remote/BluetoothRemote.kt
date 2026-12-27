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
    private var lastClick = 0L
    val device get() = target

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
            if (closed) return
            val bytes = when {
                type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && id.toInt() == Hid.KEYBOARD -> byteArrayOf(0)
                id.toInt() == Hid.KEYBOARD -> keyboard
                id.toInt() == Hid.MOUSE -> mouse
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
        if (id == Hid.KEYBOARD) keyboard = bytes else mouse = bytes
        return true
    }

    fun pointer(buttons: Int, dx: Int = 0, dy: Int = 0, wheel: Int = 0) {
        if (writing) return
        if (buttons == 0 && mouse[0].toInt() != 0) lastClick = SystemClock.uptimeMillis()
        report(Hid.MOUSE, Hid.mouse(buttons, dx, dy, wheel))
    }

    // El ritmo se aplica al pulsar y soltar, sin dormir ni bloquear la interfaz.
    fun type(keys: List<ByteArray>, isText: Boolean, pace: Hid.Pace, done: () -> Unit) {
        if (writing || target == null) return
        writing = true
        var index = 0
        fun next() {
            if (!writing || closed) return
            if (index == keys.size) {
                writing = false
                done()
                return
            }
            val current = keys[index++]
            if (!report(Hid.KEYBOARD, current)) return
            if (!isText && current[2].toInt() == Hid.ENTER) lastClick = SystemClock.uptimeMillis()
            timer.postDelayed({
                if (writing && report(Hid.KEYBOARD, Hid.key())) {
                    timer.postDelayed(::next, pace.rest(current, keys.getOrNull(index)))
                }
            }, if (isText) pace.press else 55L)
        }
        // La pantalla recién abierta puede consumir la primera pulsación.
        // Despertar el enlace con una liberación neutra y dejar que el campo reciba foco.
        if (isText) {
            val remaining = 2200L - (SystemClock.uptimeMillis() - lastClick)
            if (report(Hid.KEYBOARD, Hid.key())) timer.postDelayed(::next, remaining.coerceAtLeast(if (pace == Hid.Pace.FAST) 180L else 400L))
        } else next()
    }

    fun stop() {
        timer.removeCallbacksAndMessages(null)
        writing = false
        if (target != null) {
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
