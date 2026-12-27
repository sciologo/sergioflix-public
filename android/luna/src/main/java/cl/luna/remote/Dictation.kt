package cl.luna.remote

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Mantiene el mando en primer plano durante el dictado. Nunca guarda el audio. */
internal class Dictation(private val context: Context, private val finish: (String?,String) -> Unit) :
    RecognitionListener {
    private var speech: SpeechRecognizer? = null

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            finish(null, "Sin reconocimiento de voz. Usa el micrófono del teclado del celular.")
            return
        }
        val engine = SpeechRecognizer.createSpeechRecognizer(context)
        speech = engine
        engine.setRecognitionListener(this)
        engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        })
    }

    fun cancel() {
        val active = speech
        speech = null
        active?.cancel()
        active?.destroy()
    }

    override fun onResults(data: Bundle) {
        val result = data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        if (speech != null) finish(result, "No se detectó voz. Inténtalo otra vez.")
    }

    override fun onError(error: Int) {
        if (speech == null) return
        val message = when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Revisa el permiso del micrófono."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "El dictado necesita conexión a Internet."
            else -> "No pude reconocer la frase. Inténtalo otra vez o usa el teclado."
        }
        finish(null, message)
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}
}
