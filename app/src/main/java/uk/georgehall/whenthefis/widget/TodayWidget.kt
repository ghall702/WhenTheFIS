package uk.georgehall.whenthefis.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as FixedColor
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import uk.georgehall.whenthefis.MainActivity
import uk.georgehall.whenthefis.R
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.domain.Board
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.domain.filtered
import uk.georgehall.whenthefis.sync.SyncScheduler
import uk.georgehall.whenthefis.ui.theme.colourFor
import java.time.Instant
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun hub(): HubRepository
    fun store(): SessionStore
    fun sync(): SyncScheduler
}

private fun entry(ctx: Context) = EntryPointAccessors.fromApplication(ctx.applicationContext, WidgetEntryPoint::class.java)

// Widget colours follow the theme chosen in Settings (set at app start, and on change).
private val Theme get() = uk.georgehall.whenthefis.ui.theme.Themes.current
private val Violet get() = Theme.accent
private val VioletWash get() = Theme.accentWash
private val Ink get() = Theme.ink
private val Muted get() = Theme.muted
private val Overdue get() = if (Theme.dark) Color(0xFFFF9A8A) else Color(0xFFC2410C)
private val Done get() = if (Theme.dark) Color(0xFF5FCF8E) else Color(0xFF22A06B)
private fun tinted(c: Color) = androidx.glance.ColorFilter.tint(FixedColor(c))

/** Per-widget state: which person this instance shows, and whether a refresh is running. */
internal val FILTER_KEY = stringPreferencesKey("filter")
internal val REFRESHING_KEY = booleanPreferencesKey("refreshing")

private val COMPACT = DpSize(110.dp, 100.dp)
private val MEDIUM = DpSize(240.dp, 100.dp)

enum class WidgetKind { Mine, Everyone, Shared, Upcoming }

private data class WidgetData(
    val signedIn: Boolean,
    val me: String?,
    val defaultFilter: String,
    val board: Board,
    val people: List<Person>,
    val lastSync: Long?,
    val kiosk: Boolean,
)

/**
 * Resizable home-screen checklists, read from the offline cache. Each instance remembers its own
 * person filter (tap the filter chip to cycle), has a refresh button, and ticks go through the outbox.
 */
abstract class ChecklistWidget(private val kind: WidgetKind) : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val e = entry(context)
        val me = e.store().current?.profileId
        val data = WidgetData(
            signedIn = me != null,
            me = me,
            defaultFilter = when (kind) {
                WidgetKind.Mine -> e.store().widgetPerson
                WidgetKind.Everyone -> "all"
                WidgetKind.Shared -> "shared"
                WidgetKind.Upcoming -> e.store().widgetPerson
            },
            board = e.hub().observeBoard(UkTime.todayIso()).first(),
            people = e.hub().observePeople().first(),
            lastSync = e.hub().observeLastSync().first(),
            kiosk = e.store().isKiosk,
        )
        provideContent { GlanceTheme { Content(data) } }
    }

    @Composable
    private fun Content(d: WidgetData) {
        // My own id means "Me", so shared jobs are included as well.
        val filterKey = (currentState(FILTER_KEY) ?: d.defaultFilter).let { if (it == d.me) "me" else it }
        val refreshing = currentState(REFRESHING_KEY) ?: false
        val filter = PersonFilter.fromKey(filterKey)
        val board = d.board.filtered(filter, d.me)
        val size = LocalSize.current
        val small = size.height < COMPACT.height
        val narrow = size.width < MEDIUM.width
        val open = openApp("whenthef://today")

        val filterKeys = listOf("me", "shared", "all") + d.people.filter { it.id != d.me }.map { it.id }
        val nextFilter = filterKeys[(filterKeys.indexOf(filterKey).coerceAtLeast(0) + 1) % filterKeys.size]
        val filterLabel = when (filter) {
            PersonFilter.Me -> "Me"
            PersonFilter.Shared -> "Household"
            PersonFilter.Everyone -> "Everyone"
            is PersonFilter.Of -> d.people.firstOrNull { it.id == filter.id }?.name?.substringBefore(' ') ?: "Person"
        }
        val title = when (kind) {
            WidgetKind.Upcoming -> "Coming up"
            else -> "Today"
        }
        // Good Stuff plans are never chores: they stay off the checklist widgets.
        val today = board.today.filter { !it.isGoodStuff }
        val overdue = board.overdue.filter { !it.completed && !it.isGoodStuff }
        val done = today.count { it.completed }

        Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_bg), colorFilter = tinted(Theme.canvasSoft)).cornerRadius(24.dp).padding(horizontal = 12.dp, vertical = if (small) 8.dp else 12.dp)) {
            // ---- Header: title + refresh; then filter chip + count ----
            val chip: @Composable () -> Unit = {
                Box(
                    GlanceModifier.background(ImageProvider(R.drawable.widget_chip_bg), colorFilter = tinted(Theme.accentWash)).cornerRadius(20.dp).padding(horizontal = 10.dp, vertical = 4.dp)
                        .clickable(actionRunCallback<FilterAction>(actionParametersOf(FilterAction.Next to nextFilter))),
                ) {
                    Text("$filterLabel ▾", style = TextStyle(color = FixedColor(Violet), fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
            val count: @Composable () -> Unit = {
                if (kind != WidgetKind.Upcoming) Box(GlanceModifier.background(ImageProvider(R.drawable.widget_pill_bg), colorFilter = tinted(Theme.accent)).cornerRadius(20.dp).padding(horizontal = 9.dp, vertical = 4.dp).clickable(open)) {
                    Text("$done/${today.size}", style = TextStyle(color = FixedColor(Theme.onAccent), fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight().clickable(open)) {
                    Text(title, style = TextStyle(color = FixedColor(Ink), fontSize = if (small) 15.sp else 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    if (!small) Text(
                        if (narrow) UkTime.shortDate(UkTime.today()) else UkTime.longDate(UkTime.today()) + (d.lastSync?.let { " · " + syncedAt(it) } ?: ""),
                        style = TextStyle(color = FixedColor(Muted), fontSize = 11.sp), maxLines = 1,
                    )
                }
                if (d.signedIn) {
                    if (!narrow && !small) { chip(); Spacer(GlanceModifier.width(4.dp)); count(); Spacer(GlanceModifier.width(2.dp)) }
                    Box(GlanceModifier.size(36.dp).cornerRadius(18.dp).clickable(actionRunCallback<RefreshAction>()), contentAlignment = Alignment.Center) {
                        if (refreshing) Text("…", style = TextStyle(color = FixedColor(Violet), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                        else Image(ImageProvider(R.drawable.ic_widget_refresh), "Refresh", GlanceModifier.size(22.dp))
                    }
                }
            }
            if (d.signedIn && (narrow || small)) {
                Spacer(GlanceModifier.height(4.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    chip(); Spacer(GlanceModifier.defaultWeight()); count()
                }
            }
            if (!d.signedIn) {
                Spacer(GlanceModifier.height(8.dp))
                Text("Open the app to sign in", style = TextStyle(color = FixedColor(Muted)), modifier = GlanceModifier.clickable(open))
                return@Column
            }
            if (kind != WidgetKind.Upcoming && today.isNotEmpty()) {
                Spacer(GlanceModifier.height(6.dp))
                LinearProgressIndicator(
                    progress = done.toFloat() / today.size,
                    modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
                    color = FixedColor(Done), backgroundColor = FixedColor(VioletWash),
                )
            }
            if (small) {
                // Tiny size: just the next job.
                val next = (overdue + today.filter { !it.completed }).firstOrNull()
                Spacer(GlanceModifier.height(4.dp))
                Text((next?.let { "Next: ${it.title}" } ?: "All done 🎉"), style = TextStyle(color = FixedColor(Ink), fontSize = 12.sp), maxLines = 1, modifier = GlanceModifier.clickable(open))
                return@Column
            }
            Spacer(GlanceModifier.height(6.dp))
            when (kind) {
                WidgetKind.Upcoming -> UpcomingList(board.upcoming, filter)
                else -> TodayList(overdue, today, filter, d.people, wide = !narrow, kiosk = d.kiosk)
            }
        }
    }

    @Composable
    private fun TodayList(overdue: List<Slot>, today: List<Slot>, filter: PersonFilter, people: List<Person>, wide: Boolean, kiosk: Boolean) {
        if (today.isEmpty() && overdue.isEmpty()) {
            Text("Nothing due today 🎉", style = TextStyle(color = FixedColor(Muted)))
            return
        }
        val showOwner = filter == PersonFilter.Everyone
        LazyColumn {
            if (overdue.isNotEmpty()) item(itemId = "h-missed".hashCode().toLong()) { GroupHeader("Missed") }
            items(overdue, itemId = { ("o" + it.key).hashCode().toLong() }) { Item(it, isOverdue = true, showOwner = showOwner, wide = wide, kiosk = kiosk) }
            if (filter == PersonFilter.Everyone) {
                // Group by kitchen column: each person, then Shared.
                val cols = people.map { it.id to it.name } + ("shared" to "Household")
                cols.forEach { (id, name) ->
                    val slots = today.filter { it.column == id }.sortedBy { it.completed }
                    if (slots.isNotEmpty()) {
                        item(itemId = ("h$id").hashCode().toLong()) { GroupHeader("$name · ${slots.count { it.completed }}/${slots.size}") }
                        items(slots, itemId = { it.key.hashCode().toLong() }) { Item(it, isOverdue = false, showOwner = false, wide = wide, kiosk = kiosk) }
                    }
                }
                val known = cols.map { it.first }.toSet()
                val rest = today.filter { it.column !in known }
                items(rest, itemId = { it.key.hashCode().toLong() }) { Item(it, isOverdue = false, showOwner = true, wide = wide, kiosk = kiosk) }
            } else {
                items(today.sortedBy { it.completed }, itemId = { it.key.hashCode().toLong() }) { Item(it, isOverdue = false, showOwner = showOwner, wide = wide, kiosk = kiosk) }
            }
        }
    }

    @Composable
    private fun UpcomingList(upcoming: List<Slot>, filter: PersonFilter) {
        if (upcoming.isEmpty()) {
            Text("Nothing coming up. Tap ↻ to check.", style = TextStyle(color = FixedColor(Muted)))
            return
        }
        val byDate = upcoming.groupBy { it.dueDate }.toSortedMap()
        LazyColumn {
            byDate.forEach { (date, slots) ->
                item(itemId = ("d$date").hashCode().toLong()) {
                    GroupHeader(runCatching { UkTime.relative(UkTime.parse(date)) }.getOrDefault(date))
                }
                items(slots, itemId = { ("u" + it.key).hashCode().toLong() }) { s ->
                    Row(
                        GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(openApp("whenthef://task/${s.taskId}?date=${s.dueDate}")),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(GlanceModifier.size(width = 4.dp, height = 18.dp).background(colourFor(s.categoryColour ?: s.ownerColour)).cornerRadius(2.dp)) {}
                        Spacer(GlanceModifier.width(8.dp))
                        Text(
                            buildString {
                                append(s.title)
                                s.dueTime?.let { append(" · ").append(it.take(5)) }
                                if (filter == PersonFilter.Everyone) s.owner?.let { append(" · ").append(it.substringBefore(' ')) }
                            },
                            style = TextStyle(color = FixedColor(Ink), fontSize = 14.sp), maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun GroupHeader(text: String) {
        Text(
            text.uppercase(), style = TextStyle(color = FixedColor(Muted), fontSize = 11.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.padding(top = 6.dp, bottom = 2.dp), maxLines = 1,
        )
    }

    @Composable
    private fun Item(s: Slot, isOverdue: Boolean, showOwner: Boolean, wide: Boolean, kiosk: Boolean) {
        val params = actionParametersOf(
            TickAction.Task to s.taskId, TickAction.Date to s.dueDate,
            TickAction.Profile to (s.profileIdForApi ?: ""), TickAction.Done to !s.completed,
            TickAction.DoneBy to (if (kiosk && s.assigneeType == "both") s.ownerId.orEmpty() else ""),
        )
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(width = 4.dp, height = 22.dp).background(colourFor(s.categoryColour ?: s.ownerColour)).cornerRadius(2.dp)) {}
            Spacer(GlanceModifier.width(4.dp))
            CheckBox(
                checked = s.completed,
                // Kitchen account: a widget can't ask "Who did this?", so ticking an either/person job opens it in the app.
                onCheckedChange = if (kiosk && !s.completed && s.assigneeType != "both") openApp("whenthef://task/${s.taskId}?date=${s.dueDate}")
                    else actionRunCallback<TickAction>(params),
                text = buildString {
                    append(s.title)
                    s.dueTime?.let { append(" · ").append(it.take(5)) }
                    if (showOwner) s.owner?.let { append(" · ").append(it.substringBefore(' ')) }
                    if (isOverdue && wide) append(" · since ").append(runCatching { UkTime.shortDate(UkTime.parse(s.dueDate)) }.getOrDefault(s.dueDate))
                },
                style = TextStyle(
                    color = FixedColor(if (isOverdue) Overdue else if (s.completed) Muted else Ink), fontSize = if (wide) 15.sp else 14.sp,
                    textDecoration = if (s.completed) TextDecoration.LineThrough else TextDecoration.None,
                ),
                maxLines = 2,
            )
        }
    }
}

private fun openApp(uri: String): Action =
    actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setClassName("uk.georgehall.whenthefis", MainActivity::class.java.name))

private fun syncedAt(ms: Long): String {
    val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), UkTime.ZONE)
    return if (t.toLocalDate() == UkTime.today()) "updated %02d:%02d".format(t.hour, t.minute) else "updated ${UkTime.shortDate(t.toLocalDate())}"
}

class TodayWidget : ChecklistWidget(WidgetKind.Mine)
class EveryoneWidget : ChecklistWidget(WidgetKind.Everyone)
class SharedWidget : ChecklistWidget(WidgetKind.Shared)
class UpcomingWidget : ChecklistWidget(WidgetKind.Upcoming)

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
class EveryoneWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = EveryoneWidget() }
class SharedWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SharedWidget() }
class UpcomingWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = UpcomingWidget() }

internal suspend fun updateAllWidgets(ctx: Context) {
    val m = GlanceAppWidgetManager(ctx)
    listOf(TodayWidget(), EveryoneWidget(), SharedWidget(), UpcomingWidget()).forEach { w ->
        runCatching { if (m.getGlanceIds(w.javaClass).isNotEmpty()) w.updateAll(ctx) }
    }
}

private fun widgetFor(ctx: Context, id: GlanceId): GlanceAppWidget? = runCatching {
    val m = GlanceAppWidgetManager(ctx)
    val info = android.appwidget.AppWidgetManager.getInstance(ctx).getAppWidgetInfo(m.getAppWidgetId(id))
    when (info?.provider?.className) {
        EveryoneWidgetReceiver::class.java.name -> EveryoneWidget()
        SharedWidgetReceiver::class.java.name -> SharedWidget()
        UpcomingWidgetReceiver::class.java.name -> UpcomingWidget()
        else -> TodayWidget()
    }
}.getOrNull()

class TickAction : ActionCallback {
    companion object {
        val Task = ActionParameters.Key<String>("task")
        val Date = ActionParameters.Key<String>("date")
        val Profile = ActionParameters.Key<String>("profile")
        val Done = ActionParameters.Key<Boolean>("done")
        val DoneBy = ActionParameters.Key<String>("done_by")
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val e = entry(context)
        val task = parameters[Task] ?: return
        val date = parameters[Date] ?: return
        val done = parameters[Done] ?: true
        e.hub().setDone(task, date, parameters[Profile]?.ifBlank { null }, done, completedBy = parameters[DoneBy]?.ifBlank { null }?.takeIf { done })
        updateAllWidgets(context)
        if (!e.hub().flushOutbox()) e.sync().flushOutbox()
    }
}

/** Cycles this widget's person filter: Me → Shared → Everyone → each other person. */
class FilterAction : ActionCallback {
    companion object { val Next = ActionParameters.Key<String>("next") }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val next = parameters[Next] ?: return
        updateAppWidgetState(context, glanceId) { it[FILTER_KEY] = next }
        widgetFor(context, glanceId)?.update(context, glanceId)
    }
}

/** Pulls the latest board from the server (sending queued ticks first), then redraws every widget. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val widget = widgetFor(context, glanceId)
        updateAppWidgetState(context, glanceId) { it[REFRESHING_KEY] = true }
        widget?.update(context, glanceId)
        val ok = entry(context).hub().bootstrap(UkTime.todayIso()).isSuccess
        updateAppWidgetState(context, glanceId) { it[REFRESHING_KEY] = false }
        if (!ok) entry(context).sync().syncNow()
        updateAllWidgets(context)
    }
}

@Singleton
class WidgetUpdater @Inject constructor(@ApplicationContext private val ctx: Context) {
    suspend fun updateAll() = updateAllWidgets(ctx)
}
