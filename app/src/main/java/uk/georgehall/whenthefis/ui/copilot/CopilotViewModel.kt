package uk.georgehall.whenthefis.ui.copilot

import android.content.Context
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.remote.CopilotAttachment
import uk.georgehall.whenthefis.data.remote.CopilotMessage
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.HubRepository
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class ChatAttachment(val uri: Uri, val name: String, val isImage: Boolean)
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val text: String,
    val attachments: List<ChatAttachment> = emptyList(),
    val error: Boolean = false,
)

data class CopilotUi(
    val messages: List<ChatMessage> = emptyList(),
    val pendingAttachments: List<ChatAttachment> = emptyList(),
    val thinking: Boolean = false,
    val speakReplies: Boolean = false,
)

@HiltViewModel
class CopilotViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val hub: HubRepository,
    private val store: SessionStore,
) : ViewModel() {
    private val _ui = MutableStateFlow(CopilotUi(speakReplies = store.ttsEnabled))
    val ui = _ui.asStateFlow()
    private val events = Channel<String>(Channel.BUFFERED)
    val messages = events.receiveAsFlow()

    /** Encoded once when attached, keyed by Uri, so resending history doesn't re-read files. */
    private val encoded = mutableMapOf<Uri, CopilotAttachment>()

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    fun attach(uris: List<Uri>, isImage: Boolean) {
        viewModelScope.launch {
            val room = 6 - _ui.value.pendingAttachments.size
            val added = withContext(Dispatchers.IO) {
                uris.take(room).mapNotNull { u -> Attachments.encode(ctx, u)?.let { a -> encoded[u] = a; ChatAttachment(u, a.name, isImage || a.type.startsWith("image/")) } }
            }
            if (added.size < uris.size.coerceAtMost(room)) events.send("Couldn't read one of those files (max 12 MB).")
            if (uris.size > room) events.send("Up to 6 attachments per message.")
            _ui.update { it.copy(pendingAttachments = it.pendingAttachments + added) }
        }
    }

    fun removeAttachment(a: ChatAttachment) = _ui.update { it.copy(pendingAttachments = it.pendingAttachments - a) }

    fun setSpeak(on: Boolean) {
        store.ttsEnabled = on
        _ui.update { it.copy(speakReplies = on) }
        if (!on) tts?.stop()
    }

    fun send(text: String, viaVoice: Boolean = false) {
        val trimmed = text.trim()
        val atts = _ui.value.pendingAttachments
        if ((trimmed.isEmpty() && atts.isEmpty()) || _ui.value.thinking) return
        val msg = ChatMessage(role = "user", text = trimmed.ifEmpty { "Here's a photo — what do I need to do?" }, attachments = atts)
        _ui.update { it.copy(messages = it.messages + msg, pendingAttachments = emptyList(), thinking = true) }
        viewModelScope.launch {
            // Only the newest message carries file data; earlier turns are text-only to keep the request small.
            val history = _ui.value.messages.filter { !it.error }.map { m ->
                CopilotMessage(m.role, m.text, if (m.id == msg.id) m.attachments.mapNotNull { encoded[it.uri] }.takeIf { it.isNotEmpty() } else null)
            }
            hub.askCopilot(history)
                .onSuccess { r ->
                    _ui.update { it.copy(messages = it.messages + ChatMessage(role = "assistant", text = r.text), thinking = false) }
                    if (r.changed) { hub.bootstrap(); events.send("Copilot updated your checklist") }
                    if (_ui.value.speakReplies || viaVoice) speak(r.text)
                }
                .onFailure { e ->
                    _ui.update { it.copy(messages = it.messages + ChatMessage(role = "assistant", text = e.userMessage, error = true), thinking = false) }
                }
        }
    }

    fun clear() { _ui.update { CopilotUi(speakReplies = it.speakReplies) }; encoded.clear(); tts?.stop() }

    private fun speak(text: String) {
        val plain = text.replace(Regex("[*_#`>]"), "").replace(Regex("\\n+"), ". ").take(3900)
        val engine = tts
        if (engine != null && ttsReady) { engine.speak(plain, TextToSpeech.QUEUE_FLUSH, null, "copilot"); return }
        tts = TextToSpeech(ctx) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.UK
                tts?.speak(plain, TextToSpeech.QUEUE_FLUSH, null, "copilot")
            }
        }
    }

    fun stopSpeaking() { tts?.stop() }

    override fun onCleared() { tts?.shutdown(); tts = null }
}
