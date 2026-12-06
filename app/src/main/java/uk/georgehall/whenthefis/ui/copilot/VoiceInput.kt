package uk.georgehall.whenthefis.ui.copilot

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Thin wrapper over Android's SpeechRecognizer (UK English), driven from the UI thread. */
class VoiceInput(private val ctx: Context) {
    var listening by mutableStateOf(false); private set
    var partial by mutableStateOf(""); private set
    var level by mutableStateOf(0f); private set
    val available: Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)

    private var recognizer: SpeechRecognizer? = null
    private var onFinal: ((String) -> Unit)? = null
    private var onError: ((String) -> Unit)? = null

    fun start(onResult: (String) -> Unit, onFailure: (String) -> Unit) {
        if (!available) { onFailure("Speech recognition isn't available on this phone."); return }
        onFinal = onResult; onError = onFailure
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(ctx).also { recognizer = it }
        r.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        partial = ""
        listening = true
        r.startListening(intent)
    }

    /** Stops capturing; the final result still arrives through onResults. */
    fun stop() { recognizer?.stopListening() }

    fun cancel() { recognizer?.cancel(); listening = false; partial = "" }

    fun destroy() { recognizer?.destroy(); recognizer = null; listening = false }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) {
            listening = false
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (partial.isNotBlank()) null else "Didn't catch that. Try again?"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed for voice."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice needs a connection."
                else -> "Voice input stopped (code $error)."
            }
            if (msg == null) onFinal?.invoke(partial) else onError?.invoke(msg)
            partial = ""
        }
        override fun onResults(results: Bundle?) {
            listening = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().ifBlank { partial }
            partial = ""
            if (text.isNotBlank()) onFinal?.invoke(text)
        }
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { partial = it }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
