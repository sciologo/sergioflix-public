package cl.luna.remote

import android.app.AlertDialog
import android.content.Intent
import android.provider.Settings
import android.widget.ImageButton
import android.widget.Toast

/** WiFi usa peticiones independientes. Reconectar es verificar la TV de nuevo. */
internal class TvConnection(
    private val icon: ImageButton,
    private val profiles: List<TvTarget>,
    private val selected: () -> TvTarget,
    private val select: (TvTarget) -> Unit
) {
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
        icon.alpha = .5f
        probe(false)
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
            icon.alpha = .5f
            icon.contentDescription = "Comprobando WiFi de ${tv.name}"
        }
        val task = Thread {
            val thread = Thread.currentThread()
            val online = try { SamsungTv.matches(tv) } catch (_: Exception) { false }
            icon.post {
                if (current !== thread || tv != selected()) return@post
                current = null
                icon.alpha = 1f
                icon.setImageResource(if (online) R.drawable.ic_wifi else R.drawable.ic_wifi_off)
                icon.setColorFilter(if (online) 0xff64d9ac.toInt() else 0xffb0acb3.toInt())
                icon.contentDescription = if (online) "${tv.name} conectado por WiFi" else "${tv.name} sin conexión · Elegir TV"
                icon.postDelayed(refresh,15000)
                // Si se abrió el selector durante la comprobación, no taparlo con otro diálogo.
                if (!manual || notice?.isShowing == true) return@post
                if (online) Toast.makeText(icon.context,icon.contentDescription,Toast.LENGTH_SHORT).show()
                else {
                    val offline = AlertDialog.Builder(icon.context).setTitle("TV sin conexión")
                        .setMessage("Enciende ${tv.name} y conecta ambos equipos a la misma red.")
                        .setPositiveButton("Reintentar") { _,_ -> probe(true) }
                        .setNeutralButton("WiFi") { _,_ ->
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
