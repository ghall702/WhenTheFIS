package uk.georgehall.whenthefis.ui.kitchen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.data.repo.SlotActions
import uk.georgehall.whenthefis.domain.Slot
import java.time.LocalDate
import java.time.ZonedDateTime
import javax.inject.Inject

/** Text/card scale steps: smaller fits more jobs per column, bigger reads from across the room. */
enum class KitchenSize(val label: String, val scale: Float) {
    XS("XS", 0.72f), S("S", 0.86f), M("M", 1f), L("L", 1.25f), XL("XL", 1.6f), XXL("XXL", 2f);
}

/** How far ahead the kitchen display looks: today only, or on to the end of this week, month or year. */
enum class KitchenAhead(val label: String) {
    Today("Today"), Week("This week"), Month("This month"), Year("This year");

    /** The last day shown (UK weeks end on Sunday). */
    fun end(today: LocalDate): LocalDate = when (this) {
        Today -> today
        Week -> today.with(java.time.DayOfWeek.SUNDAY)
        Month -> today.withDayOfMonth(today.lengthOfMonth())
        Year -> today.withDayOfYear(today.lengthOfYear())
    }
}

data class KitchenPrefs(
    val size: KitchenSize = KitchenSize.M,
    val showDone: Boolean = false,
    val showOverdue: Boolean = true,
    val keepAwake: Boolean = true,
    /** Minutes without a touch before the screensaver starts; 0 = never on its own. */
    val screensaverMinutes: Int = 15,
    val ahead: KitchenAhead = KitchenAhead.Today,
    val calendar: Boolean = true,
    val calendarOpacity: Float = 0.45f,
    val calendarMonth: Boolean = false,
    val calendarTasks: Boolean = false,
)

/** A slide and the part of it (fractions of the 16:9 picture) where the calendar can go without covering anyone. */
data class Slide(val url: String, val area: uk.georgehall.whenthefis.data.remote.AreaFraction)

/** The server's safe default: the top-right corner (2592, 96, 1152 × 864 at 3840 × 2160). */
val DefaultCalendarArea = uk.georgehall.whenthefis.data.remote.AreaFraction(0.675f, 96f / 2160f, 0.3f, 0.4f)

/** One line in the screensaver calendar. */
data class CalendarLine(val date: LocalDate, val time: String?, val title: String, val colour: String?, val isEvent: Boolean)

/** What the screensaver shows. Photo links are private and expire, so they're never stored. */
/** How long a ticked job celebrates on the kitchen display before it leaves. */
const val CELEBRATE_MS = 1900L

/** What the screensaver shows. */
data class SaverData(
    val slides: List<Slide> = emptyList(),
    /** Events (and jobs, if chosen) from today on, soonest first. */
    val calendar: List<CalendarLine> = emptyList(),
    val next: String? = null,
    val missed: Int = 0,
    val countdowns: List<uk.georgehall.whenthefis.data.remote.IdleItem> = emptyList(),
)

data class KitchenColumn(
    val id: String,
    val name: String,
    val colour: String,
    val overdue: List<Slot>,
    val today: List<Slot>,
    val done: Int,
    val total: Int,
    /** Later days in the chosen range that have something for this column, soonest first. */
    val later: List<Pair<LocalDate, List<Slot>>> = emptyList(),
)

data class KitchenUi(
    val date: LocalDate = UkTime.today(),
    val now: ZonedDateTime = UkTime.now(),
    val columns: List<KitchenColumn> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val prefs: KitchenPrefs = KitchenPrefs(),
    val refreshing: Boolean = false,
    val error: String? = null,
    val pending: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class KitchenViewModel @Inject constructor(
    private val hub: HubRepository,
    private val actions: SlotActions,
    private val store: SessionStore,
    private val goodStuff: uk.georgehall.whenthefis.data.repo.GoodStuffRepository,
    private val live: uk.georgehall.whenthefis.sync.LiveSync,
) : ViewModel() {
    fun setDisplayOpen(open: Boolean) { live.displayOpen = open; if (open) live.poke(force = true) }
    private val clock = MutableStateFlow(UkTime.now())
    private val prefs = MutableStateFlow(
        KitchenPrefs(
            size = KitchenSize.entries.getOrElse(store.kitchenSize) { KitchenSize.M },
            showDone = store.kitchenShowDone,
            showOverdue = store.kitchenShowOverdue,
            keepAwake = store.kitchenKeepAwake,
            screensaverMinutes = store.screensaverMinutes,
            ahead = KitchenAhead.entries.getOrElse(store.kitchenAhead) { KitchenAhead.Today },
            calendar = store.saverCalendar,
            calendarOpacity = store.saverCalendarOpacity,
            calendarMonth = store.saverCalendarMonth,
            calendarTasks = store.saverCalendarTasks,
        ),
    )

    private val slides = MutableStateFlow<List<Slide>>(emptyList())
    private var calendarAt = 0L
    private val countdowns = MutableStateFlow<List<uk.georgehall.whenthefis.data.remote.IdleItem>>(emptyList())
    private var slidesExpire = 0L
    private var countdownsAt = 0L
    private val status = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    /** Jobs ticked in the last moment, kept in place while their celebration plays before they leave. */
    private val recentlyDone = MutableStateFlow<Set<String>>(emptySet())
    private var seenDone: Set<String>? = null

    private val date = clock.map { it.toLocalDate() }.distinctUntilChanged()
    private val board = date.flatMapLatest { hub.observeBoard(it.toString()) }
    /** Today to the end of next month, for the screensaver calendar. */
    private val calendarDays = date.flatMapLatest { d -> hub.observeRange(d.toString(), d.plusMonths(1).withDayOfMonth(d.plusMonths(1).lengthOfMonth()).toString()) }
    /** Tomorrow to the end of the chosen range (empty for Today). */
    private val laterDays = combine(date, prefs.map { it.ahead }.distinctUntilChanged()) { d, a -> d to a }.flatMapLatest { (d, a) ->
        if (a == KitchenAhead.Today) kotlinx.coroutines.flow.flowOf(emptyMap())
        else hub.observeRange(d.plusDays(1).toString(), a.end(d).toString())
    }

    val ui: StateFlow<KitchenUi> = combine(
        combine(date, clock, board, laterDays) { d, c, b, l -> Triple(d, c, b to l) },
        hub.observePeople(), hub.observeCategories(), prefs, combine(status, hub.observePendingCount(), recentlyDone) { s, p, r -> Triple(s, p, r) },
    ) { (d, c, bl), people, categories, p, (st, pending, recent) ->
        val (b, laterMap) = bl
        // Like the web kitchen page: private categories never go on the shared screen.
        val hidden = categories.filter { it.isPrivate }.map { it.id }.toSet()
        fun visible(s: Slot) = s.categoryId == null || s.categoryId !in hidden
        val today = b.today.filter(::visible)
        // Calendar events are never "missed": they just happened.
        val overdue = b.overdue.filter { visible(it) && (!it.completed || it.key in recent) && !it.isGoodStuff && it.kind != "appointment" }
        fun chore(s: Slot) = !s.isGoodStuff && s.kind != "appointment"
        val cols = people.map { Triple(it.id, it.name, it.colour) } + Triple("shared", "Household", "slate")
        KitchenUi(
            date = d, now = c,
            columns = cols.map { (id, name, colour) ->
                val mine = today.filter { it.column == id }
                KitchenColumn(
                    id, name, colour,
                    overdue = if (p.showOverdue) overdue.filter { it.column == id } else emptyList(),
                    // A job that's just been ticked stays where it is while it celebrates, then leaves (or drops to the bottom).
                    today = mine.filter { !it.completed || it.key in recent } + if (p.showDone) mine.filter { it.completed && it.key !in recent } else emptyList(),
                    // Counts use every job, even when done ones are hidden.
                    done = mine.count { it.completed && chore(it) }, total = mine.count { chore(it) },
                    later = laterMap.entries.sortedBy { it.key }.mapNotNull { (day, slots) ->
                        val list = slots.filter { visible(it) && it.column == id && (p.showDone || !it.completed || it.key in recent) }
                        if (list.isEmpty()) null else UkTime.parse(day) to list
                    },
                )
            },
            done = today.count { it.completed && chore(it) }, total = today.count { chore(it) },
            prefs = p, refreshing = st.first, error = st.second, pending = pending,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KitchenUi(prefs = prefs.value))

    /** Fresh slideshow links and countdowns, fetched only when the screensaver needs them and they're due. */
    val refreshingPhotos = MutableStateFlow(false)
    val photosMessage = MutableStateFlow<String?>(null)

    /** Fetches the slideshow again straight away: new photos, fresh links, and the latest countdowns. */
    fun refreshPhotos() = viewModelScope.launch {
        refreshingPhotos.value = true
        slidesExpire = 0L; countdownsAt = 0L
        loadSaver().join()
        photosMessage.value = when (val n = slides.value.size) { 0 -> "No slideshow photos yet"; 1 -> "1 photo ready"; else -> "$n photos ready" }
        refreshingPhotos.value = false
    }

    fun loadSaver() = viewModelScope.launch {
        val now = System.currentTimeMillis()
        if (now > slidesExpire) goodStuff.slideshow().onSuccess { l ->
            slides.value = l.map { Slide(it.slideUrl, it.calendarArea?.fraction?.takeIf { f -> f.width > 0.05f && f.height > 0.05f } ?: DefaultCalendarArea) }
            val exp = l.mapNotNull { p -> p.urlsExpireAt?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } }.minOrNull()
            // Refetch an hour before the links stop working (or in six hours when there's nothing to go by).
            slidesExpire = (exp?.minus(3_600_000) ?: (now + 6 * 3_600_000)).coerceAtLeast(now + 600_000)
        }
        if (now > calendarAt && prefs.value.calendar) {
            val today = UkTime.today()
            if (hub.refreshLongRange(today, today.plusMonths(1).withDayOfMonth(today.plusMonths(1).lengthOfMonth())).isSuccess) calendarAt = now + 30 * 60_000
        }
        if (now > countdownsAt) {
            val caps = goodStuff.capabilities.value ?: goodStuff.loadCapabilities()
            if (caps?.features?.idleDisplay == true) goodStuff.idle().onSuccess { d -> countdowns.value = if (d.enabled) d.items else emptyList(); countdownsAt = now + 30 * 60_000 }
            else { countdowns.value = emptyList(); countdownsAt = now + 30 * 60_000 }
        }
    }

    val saver: StateFlow<SaverData> = combine(ui, slides, countdowns, combine(calendarDays, hub.observeCategories()) { d, c -> d to c }) { u, s, c, (days, categories) ->
        val hidden = categories.filter { it.isPrivate }.map { it.id }.toSet()
        val colours = categories.associate { it.id to it.colour }
        val cal = days.toSortedMap().flatMap { (date, list) ->
            list.filter { (it.categoryId == null || it.categoryId !in hidden) && !it.isGoodStuff && (it.kind == "appointment" || u.prefs.calendarTasks) }
                .filter { !(date == u.date.toString() && it.completed && it.kind != "appointment") }
                .distinctBy { it.taskId + it.dueDate }
                .sortedBy { it.dueTime ?: "99" }
                .map { CalendarLine(LocalDate.parse(date), it.dueTime?.take(5), it.title, it.categoryId?.let(colours::get), it.kind == "appointment") }
        }
        val nowMin = u.now.hour * 60 + u.now.minute
        val jobs = u.columns.flatMap { it.today }.filter { !it.completed && !it.isGoodStuff }.distinctBy { it.taskId + it.dueDate }
        fun mins(t: String?) = UkTime.parseTime(t)?.let { it.hour * 60 + it.minute }
        val next = jobs.filter { (mins(it.dueTime) ?: Int.MAX_VALUE) >= nowMin }.sortedBy { mins(it.dueTime) ?: Int.MAX_VALUE }.firstOrNull() ?: jobs.firstOrNull()
        SaverData(
            slides = s,
            next = next?.let { n -> n.title + (n.dueTime?.let { " · ${it.take(5)}" } ?: "") },
            missed = u.columns.sumOf { col -> col.overdue.count { !it.completed } },
            countdowns = c,
            calendar = cal,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SaverData())

    init {
        // Something changed on the server: refetch the later days and the screensaver calendar too.
        viewModelScope.launch { live.changed.collect { refreshLater(); calendarAt = 0L } }
        // Spot jobs that become done (here, on a phone, or on the website) and give them their moment.
        viewModelScope.launch {
            combine(board, laterDays) { b, l -> (b.today + b.overdue + l.values.flatten()).filter { it.completed }.map { it.key }.toSet() }
                .collect { done ->
                    val before = seenDone
                    seenDone = done
                    if (before == null) return@collect // first load: nothing to celebrate
                    val fresh = done - before
                    if (fresh.isEmpty()) return@collect
                    recentlyDone.update { it + fresh }
                    launch { delay(CELEBRATE_MS); recentlyDone.update { it - fresh } }
                }
        }
        refresh()
        viewModelScope.launch {
            // Clock for the header (and to roll over to the new day at midnight).
            while (true) { delay(15_000); clock.value = UkTime.now() }
        }
        viewModelScope.launch {
            // A wall display should stay current without anyone touching it.
            while (true) { delay(5 * 60_000); refresh(quiet = true) }
        }
    }

    fun refresh(quiet: Boolean = false) {
        viewModelScope.launch {
            if (!quiet) status.update { true to it.second }
            val r = hub.bootstrap(UkTime.todayIso())
            refreshLater()
            status.value = false to r.exceptionOrNull()?.let { if (quiet) null else it.userMessage }
        }
    }

    fun toggle(slot: Slot, doneBy: uk.georgehall.whenthefis.domain.Person? = null) { viewModelScope.launch { actions.toggle(slot, doneBy) } }
    fun clearError() = status.update { it.first to null }

    fun setSize(s: KitchenSize) { store.kitchenSize = s.ordinal; prefs.update { it.copy(size = s) } }
    fun setShowDone(v: Boolean) { store.kitchenShowDone = v; prefs.update { it.copy(showDone = v) } }
    fun setShowOverdue(v: Boolean) { store.kitchenShowOverdue = v; prefs.update { it.copy(showOverdue = v) } }
    fun setKeepAwake(v: Boolean) { store.kitchenKeepAwake = v; prefs.update { it.copy(keepAwake = v) } }
    fun setAhead(a: KitchenAhead) {
        store.kitchenAhead = a.ordinal
        prefs.update { it.copy(ahead = a) }
        viewModelScope.launch { refreshLater() }
    }

    private suspend fun refreshLater() {
        val a = prefs.value.ahead
        if (a == KitchenAhead.Today) return
        val today = UkTime.today()
        if (a.end(today) > today) hub.refreshLongRange(today.plusDays(1), a.end(today))
    }

    fun setCalendar(v: Boolean) { store.saverCalendar = v; prefs.update { it.copy(calendar = v) } }
    fun setCalendarOpacity(v: Float) { store.saverCalendarOpacity = v; prefs.update { it.copy(calendarOpacity = v) } }
    fun setCalendarMonth(v: Boolean) { store.saverCalendarMonth = v; prefs.update { it.copy(calendarMonth = v) } }
    fun setCalendarTasks(v: Boolean) { store.saverCalendarTasks = v; prefs.update { it.copy(calendarTasks = v) } }

    fun setScreensaverMinutes(m: Int) { store.screensaverMinutes = m; prefs.update { it.copy(screensaverMinutes = m) } }
}
