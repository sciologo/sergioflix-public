package cl.luna.remote

import android.app.AlertDialog
import android.content.Intent
import android.provider.Settings
import android.widget.ImageButton

/** Comprobar WiFi y recuperar el mando del mismo perfil, sin duplicar diálogos. */
internal class TvConnection(
    private val icon: ImageButton,
    private val profiles: List<TvTarget>,
    private val selected: () -> TvTarget,
    private val select: (TvTarget) -> Unit,
    private val resolve: (Boolean?) -> LinkState,
    private val reconnect: (Boolean) -> Unit
) {
    private var online: Boolean? = null
    private var returningFromWifi = false
    private var current: Thread? = null
    private var notice: AlertDialog? = null
    private val refresh = Runnable { probe(false) }

    init {
        icon.setOnClickListener { if (profiles.size == 1) probe(true) else choose() }
    }

    private fun choose() {
        val tv = selected()
        notice = AlertDialog.Builder(icon.context)
            .setTitle("Elegir televisor")
            .setSingleChoiceItems(profiles.map { it.label }.toTypedArray(),profiles.indexOf(tv)) { d,i ->
                d.dismiss()
                select(profiles[i])
                probe(true)
            }
            .setPositiveButton("Reconectar") { _,_ -> probe(true) }
            .setNegativeButton("Cancelar",null).show()
    }

    fun start() {
        if (selected().ip.isEmpty()) return
        online = null
        render()
        val manual = returningFromWifi
        returningFromWifi = false
        probe(manual)
    }

    fun render() {
        val state = resolve(online)
        icon.setImageResource(if (online == false) R.drawable.ic_wifi_off else R.drawable.ic_wifi)
        icon.setColorFilter(state.color)
        icon.contentDescription = "${selected().name} · ${state.label} · Elegir TV"
    }

    fun stop() {
        current?.interrupt()
        current = null
        icon.removeCallbacks(refresh)
        notice?.dismiss()
        notice = null
    }

    private fun probe(manual: Boolean) {
        icon.removeCallbacks(refresh)
        current?.interrupt()
        val tv = selected()
        if (manual) {
            online = null
            render()
            icon.contentDescription = "Comprobando WiFi de ${tv.name}"
        }
        val task = Thread {
            val thread = Thread.currentThread()
            val found = try { SamsungTv.matches(tv) } catch (_: Exception) { false }
            icon.post {
                if (current !== thread || tv != selected()) return@post
                current = null
                val recovered = online != true
                online = found
                render()
                icon.postDelayed(refresh,15000)
                // Si se abrió el selector durante la comprobación, no taparlo con otro diálogo.
                if (notice?.isShowing == true) return@post
                if (found && (manual || recovered)) reconnect(manual)
                else if (!found && manual) {
                    val offline = AlertDialog.Builder(icon.context).setTitle("TV sin conexión")
                        .setMessage("Enciende ${tv.name} y conecta ambos equipos a la misma red.")
                        .setPositiveButton("Reintentar") { _,_ -> probe(true) }
                        .setNeutralButton("Abrir WiFi") { _,_ ->
                            returningFromWifi = true
                            icon.context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                        }
                    if (profiles.size > 1) offline.setNegativeButton("Cambiar TV") { _,_ -> choose() }
                    else offline.setNegativeButton("Cerrar",null)
                    notice = offline.show()
                }
            }
        }
        current = task
        task.start()
    }
}
