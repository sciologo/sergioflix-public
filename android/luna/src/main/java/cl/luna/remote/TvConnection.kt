package cl.luna.remote

import android.app.AlertDialog
import android.content.Intent
import android.provider.Settings
import android.widget.ImageButton
import android.widget.Toast

/** WiFi usa peticiones independientes. Reconectar es verificar la TV de nuevo. */
internal class TvConnection(private val icon: ImageButton, private val host: String) {
    private var current: Thread? = null
    private var notice: AlertDialog? = null
    private val refresh = Runnable { probe(false) }

    init { icon.setOnClickListener { probe(true) } }

    fun start() {
        if (host.isEmpty()) return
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
        if (manual) {
            icon.alpha = .5f
            icon.contentDescription = "Comprobando WiFi"
        }
        val task = Thread {
            val thread = Thread.currentThread()
            val online = try { SamsungTv.isMu6100(host) } catch (_: Exception) { false }
            icon.post {
                if (current !== thread) return@post
                current = null
                icon.alpha = 1f
                icon.setImageResource(if (online) R.drawable.ic_wifi else R.drawable.ic_wifi_off)
                icon.setColorFilter(if (online) 0xff64d9ac.toInt() else 0xffb0acb3.toInt())
                icon.contentDescription = if (online) "MU6100 conectado por WiFi" else "Reconectar TV por WiFi"
                icon.postDelayed(refresh,15000)
                if (manual && online) Toast.makeText(icon.context,icon.contentDescription,Toast.LENGTH_SHORT).show()
                else if (manual) {
                    notice = AlertDialog.Builder(icon.context).setTitle("TV sin conexión")
                        .setMessage("Enciende el MU6100 y conecta ambos equipos a la misma red.")
                        .setPositiveButton("Reintentar") { _,_ -> probe(true) }
                        .setNeutralButton("WiFi") { _,_ ->
                            icon.context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                        }.setNegativeButton("Cerrar",null).show()
                }
            }
        }
        current = task
        task.start()
    }
}
