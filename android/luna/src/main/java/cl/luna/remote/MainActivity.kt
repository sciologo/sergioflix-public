package cl.luna.remote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager

/** Mando local independiente del servidor. La actividad WiFi anterior conserva sus datos. */
@SuppressLint("SetTextI18n", "MissingPermission", "NewApi")
class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("remote", MODE_PRIVATE) }
    private val adapter by lazy { getSystemService(BluetoothManager::class.java)?.adapter }
    private var remote: BluetoothRemote? = null
    private var speech: Dictation? = null
    private var voicePrompt: AlertDialog? = null
    private val voiceRequest = 4
    private var connected = false
    private var sending = false
    private var connecting = false
    private var requestingBt = false
    private var firstCheck = true
    private var wantMouse = false
    private var pairing = false
    private var dialog: AlertDialog? = null
    private lateinit var ui: RemotePanel
    private val pad get() = ui.pad
    private val message get() = ui.message
    private val state get() = ui.state
    private val text get() = ui.text
    private val live = LiveText()
    private val profiles by lazy { TvTarget.profiles(getString(R.string.mu_ip),getString(R.string.frame_ip)) }
    private lateinit var tv: TvTarget
    private var sergio = false
    private val service by lazy { SergioSearch(getString(R.string.sergio_url),prefs) }
    private val tvConnection by lazy {
        TvConnection(ui.wifi,profiles,{ tv },::selectTv,{ online ->
            LinkState.resolve(online,frameWifi(),frameRemote?.ready == true,connected,!wifiVolume())
        },::connectControls)
    }
    private var wifiSearch: Thread? = null
    private var volumeJob: Thread? = null
    private val volumeQueue = java.util.ArrayDeque<Int>()
    private val framePin by lazy { getString(R.string.frame_pin) }
    private fun frameWifi() = tv.usesFrameRemote(framePin)
    private var frameRemote: FrameRemote? = null
    private fun frameControl(): FrameRemote =
        frameRemote ?: FrameRemote(tv,framePin,prefs) {
            tvConnection.render()
            if (!sending && speech == null) message.text = it
        }.also { frameRemote = it }

    private fun pressFrame(key: FrameKey) = frameControl().press(key)

    // Una preferencia Bluetooth del MU6100 no debe desactivar la barra de The Frame.
    private fun volumePreference() = if (frameWifi()) "frameWifiVolume" else "wifiVolume"
    private fun wifiVolume() = tv.ip.isNotEmpty() && prefs.getBoolean(volumePreference(),true)

    private fun directSearch() = youtube() && tv.ip.isNotEmpty() &&
        prefs.getBoolean("directSearch",true)

    private var inputMode = Hid.InputMode.YOUTUBE
    private var updating = false
    private var streaming = false
    private var attached = false
    private var valid = true
    private var draftOnly = false
    private val showStop = Runnable { if (streaming) ui.showStop(true) }
    private var pace = Hid.Pace.TV
    private val btPermissions get() = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        else emptyArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tv = profiles.firstOrNull { it.model == prefs.getString("tvModel",null) } ?: profiles.first()
        pace = Hid.Pace.values().firstOrNull { it.name == prefs.getString("pace", null) } ?: Hid.Pace.TV
        inputMode = Hid.InputMode.values().firstOrNull { it.name == prefs.getString("inputMode",null) }
            ?: Hid.InputMode.YOUTUBE
        ui = RemotePanel(this,::navigate) { b,x,y,w ->
            // Un clic puede llevar el foco a otro campo de la TV.
            if (b != 0 && attached) {
                detach(clear = true)
                message.text = instructions()
            }
            remote?.pointer(b,x,y,w)
        }
        setContentView(ui)
        sergio = prefs.getBoolean("sergio",false) && service.paired &&
            tv.ip.isNotEmpty() && getString(R.string.sergio_url).isNotEmpty()
        ui.destination(sergio,!sergio && directSearch())
        if (tv.ip.isEmpty()) ui.wifi.visibility = View.GONE
        if (tv.ip.isEmpty() || getString(R.string.sergio_url).isEmpty()) ui.destinations.visibility = View.GONE
        ui.youtube.setOnClickListener { selectSergio(false) }
        ui.sergio.setOnClickListener {
            if (!service.paired) linkSergio() else selectSergio(true)
        }
        state.text = "Conectar Bluetooth"
        ui.showMode(prefs.getBoolean("tvMode",true))
        state.setOnClickListener { if (connected || frameWifi()) options() else begin(false) }
        ui.more.setOnClickListener { options() }
        ui.keyboard.setOnClickListener {
            text.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(text,0)
        }
        ui.mode.setOnClickListener {
            if (frameWifi() && !connected && pad.tvMode) {
                wantMouse = true
                begin(false)
                return@setOnClickListener
            }
            if (networkSearch() && ui.destinations.visibility == View.VISIBLE) {
                // El mouse solo cambia la navegación, nunca el destino de la frase.
                ui.showMode(!pad.tvMode)
                prefs.edit().putBoolean("tvMode",pad.tvMode).apply()
            } else if (pad.tvMode) {
                val other = prefs.getString("mouseInput",null)
                val mode = if (other == Hid.InputMode.PHRASE.name) Hid.InputMode.PHRASE else Hid.InputMode.LIVE
                changeInput(mode,false)
            } else changeInput(Hid.InputMode.YOUTUBE,true)
        }
        ui.back.setOnClickListener { navigate(41) }
        ui.back.setOnLongClickListener {
            if (pad.tvMode) navigate(41) else {
                remote?.pointer(2)
                remote?.pointer(0)
            }
            true
        }
        ui.less.setOnClickListener { volume(Hid.QUIETER) }
        ui.mute.setOnClickListener { volume(Hid.MUTE) }
        ui.moreVolume.setOnClickListener { volume(Hid.LOUDER) }
        ui.mic.setOnClickListener {
            when {
                sending || speech != null -> stopInput()
                else -> dictate()
            }
        }
        // El reconocimiento integrado también se puede abrir sin cambiar de actividad.
        ui.mic.setOnLongClickListener {
            if (!sending && speech == null) dictateInline()
            true
        }
        ui.search.setOnClickListener { search() }
        text.setOnEditorActionListener { _, action, event ->
            if (action == EditorInfo.IME_ACTION_SEARCH ||
                event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
                if (event == null || event.action == android.view.KeyEvent.ACTION_DOWN) search()
                true
            } else false
        }
        text.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                if (updating) return
                if (!connected || !liveEnabled() || draftOnly) {
                    draftOnly = s.isNotEmpty()
                    message.text = instructions()
                    return
                }
                stream(s.toString())
            }
        })
        message.text = instructions()
        refresh()
    }

    private fun spanish() = prefs.getBoolean("latam",true)
    private fun youtube() = inputMode == Hid.InputMode.YOUTUBE
    private fun liveEnabled() = !sergio && inputMode.sendChanges
    private fun networkSearch() = sergio || directSearch()

    // YouTube acepta Enter, pero ignora el clic del mouse. El mouse sigue
    // disponible para el navegador hasta volver a navegar en YouTube.
    private fun restoreYoutubeOk() {
        if (!sergio && youtube() && !pad.tvMode) ui.showMode(true)
    }

    private fun selectSergio(enabled: Boolean) {
        detach()
        sergio = enabled
        inputMode = Hid.InputMode.YOUTUBE
        prefs.edit().putBoolean("sergio",enabled).putBoolean("directSearch",true)
            .putString("inputMode",inputMode.name).apply()
        ui.destination(enabled,!enabled)
        restoreYoutubeOk()
        message.text = instructions()
    }

    // Reutilizar el vínculo de dispositivo de SergioFlix, nunca la clave del administrador.
    private fun linkSergio() {
        val code = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(8))
            gravity = android.view.Gravity.CENTER
            hint = "8 dígitos"
        }
        AlertDialog.Builder(this).setTitle("Vincular SergioFlix")
            .setMessage("En el panel del PC, toca «Generar código para el televisor». Escríbelo aquí una sola vez.")
            .setView(code).setNegativeButton("Cancelar",null)
            .setPositiveButton("Vincular") { _,_ ->
                val pin = code.text.toString()
                if (pin.length != 8) {
                    message.text = "Toca la S e ingresa los 8 dígitos"
                    return@setPositiveButton
                }
                sending = true
                refresh()
                message.text = "Vinculando SergioFlix…"
                val worker = Thread {
                    val current = Thread.currentThread()
                    val error = try {
                        if (service.pair(pin)) null else "Código inválido o vencido. Genera otro en el PC."
                    } catch (_: Exception) { "No se pudo conectar con el PC de SergioFlix." }
                    runOnUiThread {
                        if (wifiSearch === current) {
                            wifiSearch = null
                            sending = false
                            if (error == null) selectSergio(true) else message.text = error
                            refresh()
                        }
                    }
                }
                wifiSearch = worker
                worker.start()
            }.show()
    }

    private fun changeInput(mode: Hid.InputMode, tv: Boolean) {
        if (attached) detach(clear = true)
        inputMode = mode
        ui.showMode(tv)
        val edit = prefs.edit().putString("inputMode",mode.name).putBoolean("tvMode",tv)
        if (!tv) edit.putString("mouseInput",mode.name)
        edit.apply()
        message.text = instructions()
    }

    // El ritmo YouTube puede desactivar Enter en un teclado físico. DIAL no usa Enter.
    private fun voicePreference() = if (networkSearch()) "wifiVoiceSearch" else "enter"
    private fun autoEnter() = prefs.getBoolean(voicePreference(),networkSearch())

    private fun instructions() = when {
        sergio -> "SergioFlix IA · ${tv.name} · Dicta o busca"
        directSearch() -> "YouTube · ${tv.name} por WiFi · Toca la lupa"
        !connected -> "Conecta el mando para usar el teclado"
        youtube() -> "YouTube · Edita aquí y busca con la lupa"
        !liveEnabled() -> "Por frase · Toca la lupa para enviar y buscar"
        !attached && text.length() > 0 -> "Borrador · La lupa enviará la frase completa"
        else -> "En vivo · Abre un campo vacío en la TV"
    }

    // El borrador no se retransmite al volver a conectar o al cambiar de pantalla.
    private fun detach(clear: Boolean = false) {
        live.reset()
        attached = false
        valid = true
        if (clear) setDraft("")
        draftOnly = text.length() > 0
    }

    private fun setDraft(value: String) {
        updating = true
        text.setText(value)
        text.setSelection(value.length)
        updating = false
    }

    private fun options() {
        val items = linkedMapOf<String, () -> Unit>()
        items[if (connected) "Desconectar TV" else "Conectar Bluetooth"] = {
            if (connected) disconnect() else begin(true)
        }
        if (tv.ip.isNotEmpty()) {
            items[if (wifiVolume()) "Volumen · ${tv.name} por WiFi" else "Volumen · Bluetooth"] = {
                AlertDialog.Builder(this).setTitle("Control de volumen")
                    .setSingleChoiceItems(arrayOf("${tv.name} por WiFi","TV conectada por Bluetooth"),
                        if (wifiVolume()) 0 else 1) { d, i ->
                        cancelVolume()
                        prefs.edit().putBoolean(volumePreference(),i == 0).apply()
                        refresh()
                        message.text = if (wifiVolume()) "Volumen · ${tv.name} por WiFi" else "Volumen · Bluetooth"
                        d.dismiss()
                        if (!wifiVolume() && !connected) begin(false)
                    }.show()
            }
        }
        items["Escritura · ${inputMode.title}"] = {
            val modes = Hid.InputMode.values()
            AlertDialog.Builder(this).setTitle("Escritura")
                .setSingleChoiceItems(modes.map { it.title }.toTypedArray(),inputMode.ordinal) { d, i ->
                    val mode = modes[i]
                    sergio = false
                    prefs.edit().putBoolean("sergio",false).apply()
                    changeInput(mode,mode == Hid.InputMode.YOUTUBE || pad.tvMode)
                    ui.destination(false,directSearch())
                    d.dismiss()
                }.show()
        }
        if (!sergio && youtube() && tv.ip.isNotEmpty()) {
            items[if (directSearch()) "Búsqueda · ${tv.name} por WiFi" else "Búsqueda · Teclado Bluetooth"] = {
                prefs.edit().putBoolean("directSearch",!directSearch()).apply()
                ui.destination(false,directSearch())
                message.text = instructions()
            }
        }
        items["Ritmo de escritura · ${pace.title}"] = {
            AlertDialog.Builder(this).setTitle("Ritmo de escritura")
                .setItems(arrayOf("TV", "Lento", "Rápido", "YouTube · pausa entre palabras")) { _, i ->
                    pace = Hid.Pace.values()[i]
                    val edit = prefs.edit().putString("pace",pace.name)
                    if (pace == Hid.Pace.YOUTUBE) edit.putBoolean("enter",false)
                    edit.apply()
                    message.text = "Ritmo · ${pace.title}"
                }.show()
        }
        items[if (spanish()) "Teclado · Español LATAM" else "Teclado · Inglés US"] = {
            prefs.edit().putBoolean("latam", !spanish()).apply()
            message.text = "Usa la misma distribución que en la TV"
        }
        items["Buscar al dictar · " + if (autoEnter()) "Sí" else "No"] = {
            prefs.edit().putBoolean(voicePreference(), !autoEnter()).apply()
            message.text = if (autoEnter()) "Buscar al dictar activado" else "Revisa el dictado antes de buscar"
        }
        if (connected && !sergio) {
            if (!liveEnabled() && !directSearch()) items["Escribir frase sin buscar"] = { transmit(false) }
            if (!youtube()) items["Borrar una letra en la TV"] = {
                if (attached && valid && text.length() > 0) text.text.delete(text.length()-1,text.length())
                else navigate(Hid.BACKSPACE)
            }
            items["Enter en la TV"] = { navigate(Hid.ENTER) }
        }
        items["Limpiar solo el celular"] = {
            detach(clear = true)
            message.text = instructions()
        }
        items["Mando WiFi"] = {
            stopInput()
            startActivity(Intent(this,WifiActivity::class.java))
        }
        AlertDialog.Builder(this).setTitle("Luna Remote")
            .setItems(items.keys.toTypedArray()) { _, i -> items.values.elementAt(i)() }.show()
    }

    private fun refresh() {
        tvConnection.render()
        val idle = !sending && speech == null
        if (!connected && frameWifi()) state.text = tv.name
        val canEdit = speech == null && (!sending || (streaming && !live.submit))
        val canNavigate = connected || frameWifi()
        if (frameWifi() && !connected && !pad.tvMode) ui.showMode(true)
        for (control in listOf<View>(pad,ui.back) + ui.arrows.map { it.first }) {
            control.isEnabled = idle && canNavigate
            control.alpha = if (control.isEnabled) 1f else .66f
        }
        val canAdjust = wifiVolume() || (idle && connected)
        for (control in listOf(ui.less,ui.mute,ui.moreVolume)) {
            control.isEnabled = canAdjust
            control.alpha = if (canAdjust) 1f else .66f
        }
        // OK durante la última letra se encola como una única confirmación.
        if (connected && streaming && pad.tvMode && canEdit) {
            pad.isEnabled = true
            pad.alpha = 1f
        }
        state.isEnabled = idle
        ui.wifi.isEnabled = idle
        ui.sergio.isEnabled = idle
        ui.youtube.isEnabled = idle
        ui.mode.isEnabled = idle
        text.isEnabled = canEdit
        ui.keyboard.isEnabled = canEdit
        ui.search.isEnabled = canEdit
        ui.mic.removeCallbacks(showStop)
        // Evitar que el icono cambie por cada pulsación corta.
        if (streaming && !live.submit) ui.mic.postDelayed(showStop,240)
        else ui.showStop(!idle)
        ui.more.isEnabled = idle
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(text.windowToken,0)
        text.clearFocus()
    }

    private fun navigate(code: Int) {
        if ((!connected && !frameWifi()) || speech != null || !inputMode.allows(code)) return
        if (sending) {
            if (streaming && code == Hid.ENTER && !live.submit) search()
            return
        }
        if (code in 79..82) restoreYoutubeOk()
        hideKeyboard()
        if (attached) detach(clear = true)
        if (frameWifi()) {
            FrameKey.navigation(code)?.let(::pressFrame)
            return
        }
        write(listOf(Hid.key(code)))
        if (connected) message.text = instructions()
    }

    // Serializar los toques rápidos para que dos lecturas no usen el mismo nivel.
    private fun nextVolume() {
        val key = volumeQueue.pollFirst() ?: return
        val steps = TvVolume.takeSteps(key,volumeQueue)
        val host = tv
        val worker = Thread {
            val current = Thread.currentThread()
            val result = try { TvVolume.send(host,key,steps) } catch (_: Exception) { null }
            runOnUiThread {
                if (volumeJob === current) {
                    volumeJob = null
                    if (result == null) volumeQueue.clear()
                    val status = result?.let { "${host.name} · $it" } ?: "Sin respuesta de volumen · Revisa el WiFi"
                    if (!sending && speech == null) message.text = status
                    else android.widget.Toast.makeText(this,status,android.widget.Toast.LENGTH_SHORT).show()
                    nextVolume()
                }
            }
        }
        volumeJob = worker
        worker.start()
    }

    private fun cancelVolume() {
        volumeQueue.clear()
        volumeJob?.interrupt()
        volumeJob = null
    }

    private fun volume(mask: Int) {
        if (wifiVolume()) {
            if (frameWifi()) {
                FrameKey.volume(mask)?.let(::pressFrame)
                return
            }
            if (volumeQueue.size < 5) volumeQueue.addLast(mask)
            if (volumeJob == null) {
                if (!sending && speech == null) message.text = "${tv.name} · Ajustando volumen…"
                nextVolume()
            }
            return
        }
        if (!connected || sending || speech != null) return
        pad.release()
        sending = true
        refresh()
        remote?.volume(mask) {
            sending = false
            refresh()
        }
    }

    private fun search() {
        if (!networkSearch() && !connected) { begin(true); return }
        if (speech != null || (sending && !streaming) || live.submit) return
        if (text.text.isBlank()) {
            message.text = "Escribe o dicta una búsqueda"
            return
        }
        if (sergio && !service.paired) linkSergio()
        else if (networkSearch()) searchOnWifi(text.text.toString())
        else if (liveEnabled() && attached) stream(text.text.toString(),true)
        else transmit(true)
    }

    // No limpiar el borrador. La siguiente petición sustituye la búsqueda completa.
    private fun searchOnWifi(query: String) {
        hideKeyboard()
        restoreYoutubeOk()
        pad.release()
        sending = true
        val useSergio = sergio
        message.text = if (useSergio) "Abriendo SergioFlix IA…" else "Buscando en YouTube…"
        refresh()
        Log.i("Luna",if (useSergio) "Búsqueda en SergioFlix" else "Búsqueda DIAL en YouTube")
        val host = tv
        val worker = Thread {
            val current = Thread.currentThread()
            val result = try {
                if (useSergio) service.send(host,query) else YoutubeSearch.send(host,query)
            } catch (_: IllegalArgumentException) {
                "Usa de 1 a 200 caracteres visibles."
            } catch (_: Exception) {
                "Sin confirmación. Revisa el WiFi y ${host.name}."
            }
            runOnUiThread {
                if (wifiSearch === current) {
                    wifiSearch = null
                    sending = false
                    message.text = result
                    refresh()
                }
            }
        }
        wifiSearch = worker
        worker.start()
    }

    /** Cada cambio del IME reemplaza el objetivo, incluso pegado y autocorrecciones. */
    private fun stream(value: String, enter: Boolean = false) {
        try {
            live.edit(value,spanish(),enter)
            valid = true
        } catch (e: IllegalArgumentException) {
            valid = false
            message.text = e.message
            return
        }
        attached = true
        draftOnly = false
        if (enter) hideKeyboard()
        if (!streaming) {
            pad.release()
            sending = true
            streaming = true
            Log.i("Luna","Edición Bluetooth")
            message.text = "En vivo · Lupa para buscar"
            refresh()
            nextEdit()
        } else if (enter) refresh()
    }

    private fun nextEdit() {
        val keys = if (valid) live.next() else null
        if (keys == null) {
            sending = false
            streaming = false
            if (valid) message.text = "En vivo · Lupa para buscar"
            refresh()
            return
        }
        val enter = keys.singleOrNull()?.get(2)?.toInt() == Hid.ENTER
        if (enter) streaming = false
        if (enter) {
            message.text = "Buscando…"
            refresh()
        }
        remote?.type(keys,true,pace,live = true) {
            if (enter) finishSearch() else nextEdit()
        }
    }

    private fun finishSearch() {
        sending = false
        streaming = false
        detach(clear = true)
        message.text = "Búsqueda enviada · Revisa la TV"
        refresh()
    }

    private fun transmit(enter: Boolean) {
        if (sending || speech != null || !connected) return
        val keys = try { Hid.encode(text.text.toString(),spanish(),enter) }
        catch (e: IllegalArgumentException) { message.text = e.message; return }
        hideKeyboard()
        Log.i("Luna","Envío de frase Bluetooth")
        write(keys, isText = true, enter = enter)
    }

    private fun write(keys: List<ByteArray>, isText: Boolean = false, enter: Boolean = false) {
        if (!connected || sending) return
        sending = true
        pad.release()
        if (isText) message.text = "Enviando al televisor…"
        refresh()
        remote?.type(keys, isText, pace) {
            if (enter) finishSearch()
            else {
                sending = false
                if (isText) {
                    detach(clear = true)
                    message.text = "Frase enviada · Pulsa OK para confirmar"
                }
                refresh()
            }
        }
    }

    private fun stopInput() {
        wifiSearch?.interrupt()
        wifiSearch = null
        val cancelDictation = speech != null && connected
        closeVoice()
        pad.release()
        remote?.stop()
        val interrupted = sending
        sending = false
        streaming = false
        if (!cancelDictation) detach()
        message.text = if (interrupted) "Envío detenido · Revisa la TV antes de continuar" else instructions()
        refresh()
    }

    private fun dictate() {
        hideKeyboard()
        Log.i("Luna","Solicitud de dictado")
        // El diálogo nativo es visible incluso si no hay un RecognitionService
        // disponible para Luna. Solo Android captura audio en este recorrido.
        if (networkSearch()) {
            try {
                startActivityForResult(Dictation.request(),voiceRequest)
                return
            } catch (_: ActivityNotFoundException) {
                Log.i("Luna","Sin actividad de voz del sistema")
            } catch (_: SecurityException) {
                Log.i("Luna","Dictado del sistema no disponible")
            }
        }
        dictateInline()
    }

    private fun closeVoice() {
        voicePrompt?.dismiss()
        voicePrompt = null
        speech?.cancel()
        speech = null
    }

    private fun voiceError(reason: String, permission: Boolean = false) {
        if (isFinishing || isDestroyed) return
        message.text = reason
        voicePrompt?.dismiss()
        voicePrompt = AlertDialog.Builder(this).setTitle("Dictado de voz")
            .setMessage(reason)
            .setNegativeButton("Cerrar",null)
            .setNeutralButton("Teclado") { _,_ -> ui.keyboard.performClick() }
            .apply {
                if (permission) setPositiveButton("Permisos") { _,_ ->
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$packageName")))
                }
                else setPositiveButton("Reintentar") { _,_ -> dictate() }
            }.show()
    }

    private fun dictateInline() {
        if (sending || speech != null) return
        hideKeyboard()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),2)
            return
        }
        val host = remote?.device
        voicePrompt = AlertDialog.Builder(this).setTitle("Dictar")
            .setMessage("Preparando el micrófono…")
            .setNegativeButton("Cancelar") { _,_ -> stopInput() }
            .setOnCancelListener { stopInput() }.show()
        speech = Dictation(this, { voicePrompt?.setMessage(it) }) { phrase, error ->
            closeVoice()
            refresh()
            if (phrase.isNullOrBlank()) voiceError(error)
            else acceptVoice(phrase,host)
        }
        refresh()
        speech?.start()
    }

    private fun acceptVoice(phrase: String, host: BluetoothDevice?) {
        if (phrase.isBlank() || phrase.length > 200 || phrase.any { it.isISOControl() }) {
            voiceError("Usa una frase de hasta 200 caracteres.")
            return
        }
        if (sending || speech != null) return
        Log.i("Luna","Dictado final recibido")
        setDraft(phrase)
        if (networkSearch()) {
            if (autoEnter()) search()
            else message.text = "${tv.name} · Revisa el dictado y toca la lupa"
        } else if (host != null && remote?.device == host) {
            when {
                liveEnabled() -> stream(phrase,autoEnter())
                youtube() && !autoEnter() -> message.text = "Revisa el dictado y toca la lupa"
                else -> transmit(autoEnter())
            }
        } else {
            detach()
            message.text = "Borrador listo · Conecta la TV y toca la lupa"
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 1) requestingBt = false
        if (results.isEmpty() || results.any { it != PackageManager.PERMISSION_GRANTED }) {
            if (code == 2) voiceError("Para dictar en Luna, permite el micrófono en los ajustes de la app.",true)
            else {
                wantMouse = false
                message.text = "Bluetooth sin permiso · Activa Dispositivos cercanos en Ajustes"
            }
        } else if (code == 1) begin(connecting) else if (code == 2) dictateInline()
    }

    override fun onStart() {
        super.onStart()
        restoreYoutubeOk()
        tvConnection.start()
        // El enlace guardado también sirve cuando la red local está caída.
        if (!frameWifi() || !wifiVolume()) reconnectSavedHost()
    }

    private fun selectTv(next: TvTarget) {
        if (next == tv) return
        // Soltar el dispositivo anterior antes de dirigir órdenes al nuevo.
        cancelVolume()
        frameRemote?.close()
        frameRemote = null
        wantMouse = false
        release()
        tv = next
        ui.showMode(true)
        state.text = if (frameWifi()) tv.name else "Conectar Bluetooth"
        refresh()
        prefs.edit().putString("tvModel",tv.model).apply()
        message.text = instructions()
        Log.i("Luna","TV seleccionada: ${tv.name}")
    }

    // Seleccionar la misma TV también repara una conexión incompleta.
    private fun connectControls(manual: Boolean) {
        // Si la app se abre con una TV ya vinculada, permitir activar Bluetooth
        // una vez. Volver de Android o cancelar nunca debe repetir el aviso.
        val resumeSaved = firstCheck && prefs.contains(tv.bluetoothKey) && remote == null
        firstCheck = false
        if (frameWifi()) frameControl().connect(manual)
        if (connected || pairing || requestingBt || dialog?.isShowing == true) return
        if (frameWifi() && wifiVolume()) return
        if (manual || resumeSaved) begin(false) else reconnectSavedHost()
    }

    private fun reconnectSavedHost() {
        if (!pairing && !requestingBt && remote == null && prefs.contains(tv.bluetoothKey) && btPermissions.all {
                checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } && adapter?.isEnabled == true) begin(false)
    }

    private fun begin(choose: Boolean) {
        if (requestingBt || pairing) return
        firstCheck = false
        connecting = choose
        if (Build.VERSION.SDK_INT < 28 || adapter == null) {
            wantMouse = false
            message.text = "Se necesita Android 9 con Bluetooth HID."
            return
        }
        if (btPermissions.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestingBt = true
            requestPermissions(btPermissions,1)
            return
        }
        val bluetooth = adapter ?: return
        if (!bluetooth.isEnabled) {
            // Android muestra su propio botón de autorización y devuelve el resultado.
            requestingBt = true
            try {
                startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),5)
            } catch (_: ActivityNotFoundException) {
                requestingBt = false
                wantMouse = false
                message.text = "Activa Bluetooth en Ajustes y toca Reconectar"
            }
            return
        }
        remote?.close()
        val otherHosts = profiles.filter { it != tv }.mapNotNull { prefs.getString(it.bluetoothKey,null) }
        remote = BluetoothRemote(this,bluetooth,otherHosts,{
            state.text = "Conectar Bluetooth"
            if (wifiSearch == null && speech == null) message.text = it
        }, {
            val saved = bluetooth.bondedDevices.firstOrNull {
                it.address == prefs.getString(tv.bluetoothKey,null) && remote?.allowed(it) == true
            }
            if (connecting || saved == null) chooseHost(bluetooth)
            else remote?.connect(saved)
        }, { device ->
            dialog?.dismiss()
            connected = true
            if (wantMouse) ui.showMode(false)
            wantMouse = false
            prefs.edit().putString(tv.bluetoothKey,device.address).apply()
            state.text = "●  ${device.name ?: "TV Bluetooth"}"
            if (wifiSearch == null && speech == null) message.text = instructions()
            refresh()
        }, {
            connected = false
            // La conexión HID puede cambiar al regresar del diálogo de Android.
            if (wifiSearch != null || (networkSearch() && speech != null)) refresh()
            else stopInput()
        })
        remote?.start()
    }

    private fun chooseHost(bluetooth: BluetoothAdapter) {
        state.text = "Selecciona tu televisor"
        val devices = bluetooth.bondedDevices.filter { remote?.allowed(it) == true }.sortedBy { it.name ?: it.address }
        val choices = devices.map { it.name ?: "Equipo ${it.address.takeLast(5)}" } + "＋  Vincular desde la TV"
        dialog?.dismiss()
        dialog = AlertDialog.Builder(this).setTitle("Bluetooth · ${tv.label}")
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
            }.setNegativeButton("Cancelar") { _,_ -> cancelHostSelection() }
            .setOnCancelListener { cancelHostSelection() }.show()
    }

    private fun cancelHostSelection() {
        wantMouse = false
        remote?.close()
        remote = null
        state.text = if (frameWifi()) tv.name else "Conectar Bluetooth"
        message.text = instructions()
    }

    override fun onActivityResult(code: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(code,resultCode,data)
        if (code == 5) {
            requestingBt = false
            if (resultCode == RESULT_OK && adapter?.isEnabled == true) begin(connecting)
            else {
                wantMouse = false
                message.text = "Bluetooth desactivado · Toca Reconectar para intentarlo de nuevo"
            }
            return
        }
        if (code == voiceRequest) {
            if (resultCode == RESULT_CANCELED) {
                message.text = "Dictado cancelado · Mantén pulsado el micrófono para dictar en Luna"
                return
            }
            val phrase = Dictation.finalText(data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS))
            if (resultCode == RESULT_OK && phrase != null) acceptVoice(phrase,null)
            else voiceError("Android no devolvió una frase. Mantén pulsado el micrófono para dictar en Luna.")
            return
        }
        if (code == 3) {
            pairing = false
            if (!connected) state.text = if (resultCode > 0)
                "Visible durante ${resultCode} s. Vincula desde la TV y pulsa Conectar si hace falta."
            else "Visibilidad cancelada."
        }
    }

    private fun disconnect() {
        prefs.edit().remove(tv.bluetoothKey).apply()
        release()
    }

    private fun release() {
        dialog?.dismiss()
        connected = false
        stopInput()
        remote?.close()
        remote = null
        state.text = "Conectar Bluetooth"
    }

    override fun onStop() {
        tvConnection.stop()
        frameRemote?.close()
        cancelVolume()
        if (!pairing) release()
        super.onStop()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }
}
