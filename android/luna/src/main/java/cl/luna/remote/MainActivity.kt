package cl.luna.remote

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognizerIntent
import android.webkit.*
import android.widget.Button
import org.json.JSONObject

/** La única página de confianza es el servidor HTTPS privado de este hogar. */
class MainActivity : Activity() {
    private lateinit var page: WebView
    private val origin by lazy { getString(R.string.server) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Android 15 dibuja detrás de las barras y del teclado por defecto.
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            window.decorView.setOnApplyWindowInsetsListener { view, insets ->
                val edges = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime())
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
                insets
            }
        }
        page = WebView(this)
        page.setBackgroundColor(Color.rgb(13, 18, 28))
        with(page.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            userAgentString += " LunaRemote/1"
        }
        page.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame && request.hasGesture() && view.url == "$origin/" &&
                    request.url.toString() == "luna://dictar") dictate()
                return request.url.toString() != "$origin/"
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showRetry()
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) {
                handler.cancel()
                showRetry()
            }
        }
        connect()
    }

    private fun showRetry() {
        setContentView(Button(this).apply {
            text = "No se pudo conectar de forma segura. Revisa la red y el servidor Luna.\n\nReintentar"
            setOnClickListener { connect() }
        })
    }

    private fun connect() {
        setContentView(page)
        page.loadUrl("$origin/")
    }

    // El reconocedor del sistema gestiona el audio. Luna solo recibe la transcripción.
    private fun dictate() {
        try {
            startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Qué quieres buscar en YouTube?")
            }, 10)
        } catch (_: ActivityNotFoundException) {
            result(null, true)
        }
    }

    override fun onActivityResult(code: Int, status: Int, data: Intent?) {
        super.onActivityResult(code, status, data)
        if (code == 10) {
            val text = if (status == RESULT_OK)
                data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
            result(text, false)
        }
    }

    private fun result(text: String?, missing: Boolean) {
        if (page.url == "$origin/") {
            val value = JSONObject.quote(text.orEmpty())
            page.evaluateJavascript("window.dictation($value, $missing)", null)
        }
    }

    override fun onDestroy() {
        page.destroy()
        super.onDestroy()
    }
}
