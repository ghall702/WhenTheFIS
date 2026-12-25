package uk.georgehall.whenthefis.ui.goodstuff

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.Photos
import uk.georgehall.whenthefis.data.remote.ApiException
import uk.georgehall.whenthefis.data.remote.GoodStuffCapabilities
import uk.georgehall.whenthefis.data.remote.IdeaDto
import uk.georgehall.whenthefis.data.remote.MemoryDto
import uk.georgehall.whenthefis.data.remote.OccurrenceDto
import uk.georgehall.whenthefis.data.remote.ScheduleIdeaRequest
import uk.georgehall.whenthefis.data.remote.SummaryDto
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.GoodStuffRepository
import javax.inject.Inject

enum class GoodTab(val label: String) { Ideas("Ideas"), Upcoming("Coming up"), Memories("Happy memories") }

/** A paged feed: what's loaded, and the cursor for more. */
data class Feed(val items: List<OccurrenceDto> = emptyList(), val cursor: String? = null, val end: Boolean = false, val loading: Boolean = false, val loaded: Boolean = false)

data class GoodStuffUi(
    val caps: GoodStuffCapabilities? = null,
    val loading: Boolean = true,
    val next: List<OccurrenceDto> = emptyList(),
    val summary: SummaryDto? = null,
    val tab: GoodTab = GoodTab.Ideas,
    val ideas: List<IdeaDto> = emptyList(),
    val ideaState: String = "active",
    val upcoming: Feed = Feed(),
    val past: Feed = Feed(),
    val showHidden: Boolean = false,
    val offline: Boolean = false,
)

/** The memory open in the sheet: the occurrence it belongs to and the fetched record (photo link lasts an hour). */
data class OpenMemory(val occ: OccurrenceDto, val memory: MemoryDto? = null, val busy: Boolean = false)

@HiltViewModel
class GoodStuffViewModel @Inject constructor(
    private val repo: GoodStuffRepository,
    @ApplicationContext private val ctx: Context,
) : ViewModel() {
    private val _ui = MutableStateFlow(GoodStuffUi(caps = repo.capabilities.value))
    val ui: StateFlow<GoodStuffUi> = _ui
    val message = MutableStateFlow<String?>(null)
    val open = MutableStateFlow<OpenMemory?>(null)

    init {
        refresh()
        viewModelScope.launch { repo.changes.collect { refresh(quiet = true) } }
    }

    fun refresh(quiet: Boolean = false) = viewModelScope.launch {
        if (!quiet) _ui.update { it.copy(loading = true) }
        val caps = repo.capabilities.value ?: repo.loadCapabilities()
        _ui.update { it.copy(caps = caps) }
        repo.home()
            .onSuccess { h -> _ui.update { it.copy(next = h.items, summary = h.summary?.takeIf { s -> s.available && caps?.features?.sharedSummary == true }, offline = false) } }
            .onFailure { e -> _ui.update { it.copy(offline = (e as? ApiException)?.isOffline == true) } }
        loadTab(_ui.value.tab, reset = true)
        _ui.update { it.copy(loading = false) }
    }

    fun selectTab(t: GoodTab) {
        _ui.update { it.copy(tab = t) }
        val loaded = when (t) { GoodTab.Ideas -> true; GoodTab.Upcoming -> _ui.value.upcoming.loaded; GoodTab.Memories -> _ui.value.past.loaded }
        if (!loaded || t == GoodTab.Ideas) viewModelScope.launch { loadTab(t, reset = true) }
    }

    private suspend fun loadTab(t: GoodTab, reset: Boolean) {
        when (t) {
            GoodTab.Ideas -> repo.ideas(_ui.value.ideaState).onSuccess { l -> _ui.update { it.copy(ideas = l) } }
            GoodTab.Upcoming -> page(upcoming = true, reset)
            GoodTab.Memories -> page(upcoming = false, reset)
        }
    }

    fun more(upcoming: Boolean) = viewModelScope.launch { page(upcoming, reset = false) }

    private suspend fun page(upcoming: Boolean, reset: Boolean) {
        val cur = if (upcoming) _ui.value.upcoming else _ui.value.past
        if (cur.loading || (!reset && cur.end)) return
        set(upcoming) { it.copy(loading = true) }
        val cursor = if (reset) null else cur.cursor
        val r = if (upcoming) repo.upcoming(cursor) else repo.past(cursor, _ui.value.showHidden)
        r.onSuccess { p ->
            set(upcoming) { f -> Feed((if (reset) emptyList() else f.items) + p.items, p.nextCursor, p.end || p.nextCursor == null, false, true) }
        }.onFailure { e -> set(upcoming) { it.copy(loading = false) }; message.value = e.userMessage }
    }

    private fun set(upcoming: Boolean, f: (Feed) -> Feed) =
        _ui.update { if (upcoming) it.copy(upcoming = f(it.upcoming)) else it.copy(past = f(it.past)) }

    fun setShowHidden(v: Boolean) { _ui.update { it.copy(showHidden = v) }; viewModelScope.launch { page(false, reset = true) } }
    fun setIdeaState(s: String) { _ui.update { it.copy(ideaState = s) }; viewModelScope.launch { loadTab(GoodTab.Ideas, true) } }

    // ---- Ideas ----
    fun addIdea(title: String, notes: String?) = act("Saved to Ideas") { repo.createIdea(title, notes) }
    fun editIdea(idea: IdeaDto, title: String, notes: String?) = act("Idea updated") { repo.updateIdea(idea, title, notes) }
    fun archiveIdea(idea: IdeaDto) = act("Idea archived") { repo.archiveIdea(idea.id) }
    fun restoreIdea(idea: IdeaDto) = act("Idea restored") { repo.restoreIdea(idea.id) }
    fun returnIdea(idea: IdeaDto) = act("Back on the Ideas list. The plan was archived.") { repo.returnIdea(idea.id) }
    fun scheduleIdea(idea: IdeaDto, date: String, time: String?, onKitchen: Boolean) = viewModelScope.launch {
        repo.scheduleIdea(idea.id, ScheduleIdeaRequest(date = date, time = time, assigneeType = "either", displayOnIdle = onKitchen.takeIf { it }))
            .onSuccess { r -> message.value = if (r.alreadyScheduled) "That one's already planned." else "It's in the diary!"; refresh(quiet = true) }
            .onFailure { e ->
                message.value = if ((e as? ApiException)?.code == "conflict") "That idea has been archived, so it can't be planned." else e.userMessage
                refresh(quiet = true)
            }
    }

    // ---- Plans ----
    fun unfeature(o: OccurrenceDto) = act("Taken out of The Good Stuff. The appointment is still in the calendar.") { repo.unfeature(o.appointmentId) }

    // ---- Happy memories ----
    fun openMemory(o: OccurrenceDto) {
        open.value = OpenMemory(o, busy = true)
        viewModelScope.launch {
            repo.memory(o.appointmentId, o.date)
                .onSuccess { m -> open.update { it?.copy(memory = m, busy = false) } }
                .onFailure { e -> open.update { it?.copy(busy = false) }; message.value = e.userMessage }
        }
    }

    fun closeMemory() { open.value = null }

    fun saveNote(note: String) = memoryAct("Memory saved") { o -> repo.saveNote(o.appointmentId, o.date, note) }
    fun removePhoto() = memoryAct("Photo removed") { o -> repo.removeMemoryPhoto(o.appointmentId, o.date) }
    fun uploadPhoto(uri: Uri) = memoryAct("Photo added") { o ->
        val lim = _ui.value.caps?.limits
        val jpeg = runCatching { Photos.prepare(ctx, uri, lim?.memoryPhotoMaxMegapixels ?: 12.5, lim?.memoryPhotoMaxBytes ?: 10_000_000) }
            .getOrElse { e -> return@memoryAct Result.failure<Unit>(e) }
        repo.uploadMemoryPhoto(o.appointmentId, o.date, jpeg.bytes)
    }
    fun hide(o: OccurrenceDto) = act("Hidden from Happy memories") { repo.hide(o.appointmentId, o.date) }.also { open.value = null }
    fun restore(o: OccurrenceDto) = act("Back in Happy memories") { repo.restore(o.appointmentId, o.date) }.also { open.value = null }
    fun removeMemory(o: OccurrenceDto) = act("Memory removed. The plan is untouched.") { repo.removeMemory(o.appointmentId, o.date) }.also { open.value = null }

    private fun memoryAct(done: String, block: suspend (OccurrenceDto) -> Result<*>) {
        val o = open.value?.occ ?: return
        open.update { it?.copy(busy = true) }
        viewModelScope.launch {
            block(o).onSuccess {
                message.value = done
                repo.memory(o.appointmentId, o.date).onSuccess { m -> open.update { it?.copy(memory = m) } }
                page(false, reset = true)
            }.onFailure { e -> message.value = e.userMessage }
            open.update { it?.copy(busy = false) }
        }
    }

    private fun act(done: String, block: suspend () -> Result<*>) = viewModelScope.launch {
        block().onSuccess { message.value = done; refresh(quiet = true) }.onFailure { e -> message.value = e.userMessage }
    }
}
