package cl.luna.remote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

/** Mando local independiente del servidor. La actividad WiFi anterior conserva sus datos. */
@SuppressLint("SetTextI18n", "MissingPermission", "NewApi")
class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("remote", MODE_PRIVATE) }
    private val adapter by lazy { getSystemService(BluetoothManager::class.java)?.adapter }
    private var remote: BluetoothRemote? = null
    private var speech: Dictation? = null
    private var connected = false
    private var sending = false
    private var connecting = false
    private var pairing = false
    private var dialog: AlertDialog? = null
    private lateinit var column: LinearLayout
    private lateinit var pad: Touchpad
    private lateinit var state: TextView
    private lateinit var message: TextView
    private lateinit var text: EditText
    private lateinit var link: Button
    private lateinit var mic: Button
    private lateinit var send: Button
    private lateinit var submit: CheckBox
    private lateinit var layout: Button
    private lateinit var mode: Button
    private lateinit var speed: Button
    private var pace = Hid.Pace.TV
    private val controls = mutableListOf<View>()
    private val mint = Color.rgb(166,228,220)
    private val muted = Color.rgb(177,194,214)
    private val panel = Color.rgb(27,37,54)
    private val dark = Color.rgb(13,18,28)
    private val btPermissions get() = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        else emptyArray()

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun shape(fill: Int) = GradientDrawable().apply {
        cornerRadius = dp(15).toFloat()
        setColor(fill)
    }

    private fun row(): LinearLayout = LinearLayout(this).also {
        it.gravity = Gravity.CENTER_VERTICAL
        column.addView(it, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun <T : View> T.place(parent: LinearLayout, height: Int = 0, weight: Float = 1f): T {
        val width = if (parent == column) -1 else if (weight == 0f) -2 else 0
        val params = LinearLayout.LayoutParams(width, if (height == 0) -2 else dp(height),
            if (parent == column) 0f else weight)
        params.setMargins(dp(4),dp(4),dp(4),dp(4))
        parent.addView(this, params)
        return this
    }

    private fun label(value: String, size: Int, parent: LinearLayout = column) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(if (size >= 18) Color.WHITE else muted)
        if (size >= 18) setTypeface(typeface, Typeface.BOLD)
    }.place(parent)

    private fun button(parent: LinearLayout, title: String, primary: Boolean = false,
                       weight: Float = 1f, click: () -> Unit) = Button(this).apply {
        text = title
        isAllCaps = false
        textSize = 15f
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(10),0,dp(10),0)
        setTextColor(if (primary) dark else mint)
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x4096DAD0), shape(if (primary) mint else panel), null)
        setOnClickListener { click() }
    }.place(parent, 50, weight)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(dark)
            isFillViewport = true
            if (Build.VERSION.SDK_INT >= 35) setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime())
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom)
                insets
            }
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14),dp(12),dp(14),dp(18))
            isFocusableInTouchMode = true
        }
        scroll.addView(column)
        setContentView(scroll)
        val heading = row()
        label("☾  Luna Remote", 22, heading)
        button(heading,"WiFi  ›",weight=0f) {
            stopInput()
            startActivity(Intent(this, WifiActivity::class.java))
        }
        val connection = row()
        state = label("Bluetooth · Sin conexión", 15, connection)
        link = button(connection, "Conectar", weight=0f) {
            if (connected) disconnect() else begin(true)
        }
        val options = row()
        pace = Hid.Pace.values().firstOrNull { it.name == prefs.getString("pace", null) } ?: Hid.Pace.TV
        mode = button(options, "") {
            pad.tvMode = !pad.tvMode
            prefs.edit().putBoolean("tvMode", pad.tvMode).apply()
            updateMode()
        }
        speed = button(options,"Ritmo: ${pace.title}") {
            val choices = Hid.Pace.values()
            AlertDialog.Builder(this).setTitle("Ritmo de escritura")
                .setItems(arrayOf("TV · recomendado", "Lento · si faltan letras", "Rápido · original", "YouTube · pausa entre palabras")) { _, index ->
                    pace = choices[index]
                    prefs.edit().putString("pace",pace.name).apply()
                    speed.text = "Ritmo: ${pace.title}"
                    if (pace == Hid.Pace.YOUTUBE) {
                        submit.isChecked = false
                        message.text = "Abre Buscar en YouTube. Comprueba la frase antes de pulsar Enter."
                    }
                }.show()
        }
        pad = Touchpad(this, { code -> write(listOf(Hid.key(code))) }) { b,x,y,w -> remote?.pointer(b,x,y,w) }.apply {
            tvMode = prefs.getBoolean("tvMode",true)
            background = shape(Color.rgb(20,31,47)).apply { setStroke(dp(1),Color.rgb(51,68,89)) }
            setTextColor(muted)
            textSize = 14f
            setLineSpacing(dp(5).toFloat(), 1f)
        }.place(column, 126)
        controls.add(pad)
        val clicks = row()
        primaryClick = button(clicks,"") {
            if (pad.tvMode) write(listOf(Hid.key(Hid.ENTER))) else clickMouse(1)
        }
        secondaryClick = button(clicks,"") {
            if (pad.tvMode) write(listOf(Hid.key(41))) else clickMouse(2)
        }
        controls.add(primaryClick)
        controls.add(secondaryClick)
        updateMode()
        val title = row()
        label("Teclado", 19, title)
        layout = button(title, layoutName(), weight=0f) {
            prefs.edit().putBoolean("latam", !spanish()).apply()
            layout.text = layoutName()
            message.text = "Usa la misma distribución configurada en la TV."
        }
        text = EditText(this).apply {
            hint = "Escribe o pega una búsqueda"
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            setPadding(dp(14),dp(10),dp(14),dp(10))
            textSize = 16f
            background = shape(panel)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setSelectAllOnFocus(true)
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { transmit(); true } else false
            }
        }.place(column,54)
        val actions = row()
        mic = button(actions,"Dictar") { if (speech != null) stopInput() else dictate() }
        send = button(actions,"Enviar",true) { if (sending) stopInput() else transmit() }
        submit = CheckBox(this).apply {
            text = "Pulsar Enter después del texto"
            textSize = 15f
            setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(mint)
            // Mostrar lo recibido antes de buscar, salvo que el usuario elija confirmar automáticamente.
            isChecked = prefs.getBoolean("enter",false)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("enter",checked).apply() }
        }.place(column,44)
        message = label("Conecta tu TV y selecciona el buscador. Dictar envía la frase al terminar.",14)
        message.setTextColor(mint)
        val keys = row()
        for ((name,code) in listOf("Esc" to 41, "Borrar" to Hid.BACKSPACE, "Enter" to Hid.ENTER)) {
            controls.add(button(keys,name) { write(listOf(Hid.key(code))) })
        }
        val arrows = row()
        for ((name,code) in listOf("←" to 80, "↑" to 82, "↓" to 81, "→" to 79)) {
            controls.add(button(arrows,name) { write(listOf(Hid.key(code))) })
        }
        label("Toca el modo para alternar entre Mando TV y Mouse. Borrar elimina un carácter en la TV.",13)
        column.requestFocus()
        refresh()
    }

    private lateinit var primaryClick: Button
    private lateinit var secondaryClick: Button

    private fun updateMode() {
        mode.text = if (pad.tvMode) "Mando TV  ⇄" else "Mouse  ⇄"
        primaryClick.text = if (pad.tvMode) "Aceptar" else "Clic izquierdo"
        secondaryClick.text = if (pad.tvMode) "Volver" else "Clic derecho"
    }

    private fun spanish() = prefs.getBoolean("latam", true)
    private fun layoutName() = if (spanish()) "Español LATAM" else "Inglés US"

    private fun refresh() {
        val idle = !sending && speech == null
        for (control in controls) {
            control.isEnabled = idle && connected
            control.alpha = if (control.isEnabled) 1f else 0.55f
        }
        text.isEnabled = idle
        submit.isEnabled = idle
        layout.isEnabled = idle
        mode.isEnabled = idle
        speed.isEnabled = idle
        mic.isEnabled = !sending
        mic.text = if (speech == null) "Dictar" else "Cancelar"
        send.isEnabled = speech == null
        send.text = if (sending) "Detener" else "Enviar"
        link.text = if (connected) "Desconectar" else "Conectar"
    }

    private fun clickMouse(button: Int) {
        remote?.pointer(button)
        remote?.pointer(0)
    }

    private fun transmit() {
        if (sending || speech != null) return
        if (!connected) { message.text = "Pulsa Conectar y elige tu TV para enviar."; return }
        val keys = try { Hid.encode(text.text.toString(), spanish(), submit.isChecked) }
        catch (e: IllegalArgumentException) { message.text = e.message; return }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(text.windowToken,0)
        Log.i("Luna","Envío de texto Bluetooth")
        write(keys, isText = true)
    }

    private fun write(keys: List<ByteArray>, isText: Boolean = false) {
        if (!connected || sending) return
        sending = true
        pad.release()
        if (isText) message.text = "Enviando al televisor…"
        refresh()
        remote?.type(keys, isText, pace) {
            sending = false
            if (isText) message.text = if (submit.isChecked) "Enviado. Comprueba los resultados en la TV."
                else "Revisa el texto en la TV. Si está completo, pulsa Enter."
            refresh()
        }
    }

    private fun stopInput() {
        speech?.cancel()
        speech = null
        pad.release()
        remote?.stop()
        if (sending) message.text = "Envío detenido. Revisa lo escrito en la TV."
        else message.text = "Listo para dictar o escribir."
        sending = false
        refresh()
    }

    private fun dictate() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),2)
            return
        }
        val host = remote?.device
        speech = Dictation(this) { phrase, error ->
            speech?.cancel()
            speech = null
            refresh()
            if (phrase.isNullOrBlank()) message.text = error
            else if (phrase.length > 200) message.text = "La frase supera los 200 caracteres. Dicta una más corta."
            else {
                text.setText(phrase)
                text.setSelection(phrase.length)
                if (host != null && remote?.device == host) transmit()
                else message.text = "Texto listo. Conecta la TV y pulsa Enviar."
            }
        }
        message.text = "Escuchando…"
        refresh()
        speech?.start()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (results.isEmpty() || results.any { it != PackageManager.PERMISSION_GRANTED }) {
            message.text = "Permiso denegado. Puedes activarlo en Ajustes de Android."
        } else if (code == 1) begin(true) else if (code == 2) dictate()
    }

    override fun onStart() {
        super.onStart()
        if (!pairing && remote == null && prefs.contains("host") && btPermissions.all {
                checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) begin(false)
    }

    private fun begin(choose: Boolean) {
        if (Build.VERSION.SDK_INT < 28 || adapter == null) {
            state.text = "Se necesita Android 9 con Bluetooth HID."
            return
        }
        if (btPermissions.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(btPermissions,1)
            return
        }
        val bluetooth = adapter ?: return
        if (!bluetooth.isEnabled) {
            state.text = "Activa Bluetooth en el celular y vuelve a conectar."
            return
        }
        remote?.close()
        connecting = choose
        remote = BluetoothRemote(this,bluetooth,{ state.text = it }, {
            val saved = bluetooth.bondedDevices.firstOrNull { it.address == prefs.getString("host",null) }
            if (connecting || saved == null) chooseHost(bluetooth)
            else remote?.connect(saved)
        }, { device ->
            dialog?.dismiss()
            connected = true
            prefs.edit().putString("host",device.address).apply()
            state.text = "●  ${device.name ?: "TV Bluetooth"}"
            message.text = "Abre Buscar y espera a que aparezca el teclado. Dictar envía la frase al terminar."
            refresh()
        }, {
            connected = false
            stopInput()
        })
        remote?.start()
    }

    private fun chooseHost(bluetooth: BluetoothAdapter) {
        state.text = "Selecciona tu televisor"
        val devices = bluetooth.bondedDevices.sortedBy { it.name ?: it.address }
        val choices = devices.map { it.name ?: "Equipo ${it.address.takeLast(5)}" } + "＋  Vincular desde la TV"
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this).setTitle("Conectar por Bluetooth")
            .setItems(choices.toTypedArray()) { _, i ->
                if (i < devices.size) remote?.connect(devices[i])
                else {
                    pairing = true
                    state.text = "En la TV, añade este teléfono como teclado Bluetooth."
                    try {
                        startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120),3)
                    } catch (_: android.content.ActivityNotFoundException) {
                        pairing = false
                        state.text = "Activa la visibilidad en Ajustes de Bluetooth."
                    }
                }
            }.setNegativeButton("Cancelar",null).show()
    }

    override fun onActivityResult(code: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(code,resultCode,data)
        if (code == 3) {
            pairing = false
            if (!connected) state.text = if (resultCode > 0)
                "Visible durante ${resultCode} s. Vincula desde la TV y pulsa Conectar si hace falta."
            else "Visibilidad cancelada."
        }
    }

    private fun disconnect() {
        prefs.edit().remove("host").apply()
        release()
    }

    private fun release() {
        dialog?.dismiss()
        connected = false
        stopInput()
        remote?.close()
        remote = null
        state.text = "Bluetooth · Sin conexión"
    }

    override fun onStop() {
        if (!pairing) release()
        super.onStop()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }
}
