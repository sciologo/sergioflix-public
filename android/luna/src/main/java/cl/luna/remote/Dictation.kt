package cl.luna.remote

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Mantiene el mando en primer plano durante el dictado. Nunca guarda el audio. */
internal class Dictation(private val context: Context, private val progress: (String) -> Unit,
                          private val finish: (String?,String) -> Unit) :
    RecognitionListener {
    private var speech: SpeechRecognizer? = null

    companion object {
        // Una sola alternativa final. Android puede devolver una lista vacía o con espacios.
        fun finalText(results: List<String?>?): String? = results?.firstOrNull { !it.isNullOrBlank() }
            ?.trim()?.replace(Regex("\\s+")," ")

        fun request() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Qué quieres buscar en YouTube?")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
    }

    private val timer = Handler(Looper.getMainLooper())
    private val timeout = Runnable {
        if (speech != null) finish(null,"El servicio de voz no respondió. Vuelve a intentarlo.")
    }

    fun start() {
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                finish(null,"Android no encontró un servicio de voz. Revisa el dictado de Android o usa el micrófono del teclado.")
                return
            }
            val engine = SpeechRecognizer.createSpeechRecognizer(context)
            speech = engine
            engine.setRecognitionListener(this)
            timer.postDelayed(timeout, 15000)
            engine.startListening(request().putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true))
        } catch (e: RuntimeException) {
            Log.w("Luna","No se inició el dictado: ${e.javaClass.simpleName}")
            finish(null,"Android no pudo abrir el micrófono. Revisa el permiso de audio y el servicio de voz.")
        }
    }

    fun cancel() {
        timer.removeCallbacks(timeout)
        val active = speech
        speech = null
        active?.destroy()
    }

    override fun onResults(data: Bundle) {
        val result = finalText(data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
        if (speech != null) finish(result, "No se detectó voz. Inténtalo otra vez.")
    }

    override fun onError(error: Int) {
        if (speech == null) return
        Log.w("Luna","Error de reconocimiento $error")
        val message = when (error) {
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH ->
                "No oí una frase completa. Espera a ver «Habla ahora» antes de hablar."
            SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "El micrófono no está disponible. Cierra otras apps que usen audio."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                "El servicio no tiene español de Chile. Revisa los idiomas del dictado en Android."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Revisa el permiso del micrófono."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "El dictado necesita conexión a Internet."
            else -> "No pude reconocer la frase. Inténtalo otra vez o usa el teclado."
        }
        finish(null, message)
    }

    override fun onReadyForSpeech(params: Bundle?) { if (speech != null) progress("Habla ahora…") }
    override fun onBeginningOfSpeech() { if (speech != null) progress("Escuchando…") }
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { if (speech != null) progress("Reconociendo…") }
    override fun onPartialResults(partialResults: Bundle?) {
        // Mostrar solo en la ventana de dictado. Nunca enviar resultados parciales.
        if (speech == null) return
        val preview = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull { it.isNotBlank() } ?: return
        progress(preview.take(200))
    }
    override fun onEvent(eventType: Int, params: Bundle?) {}
}
