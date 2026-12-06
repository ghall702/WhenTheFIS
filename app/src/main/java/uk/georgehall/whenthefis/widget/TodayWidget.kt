package uk.georgehall.whenthefis.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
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
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.domain.filtered
import uk.georgehall.whenthefis.sync.SyncScheduler
import uk.georgehall.whenthefis.ui.theme.colourFor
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

private val Violet = Color(0xFF7C3AED)
private val Ink = Color(0xFF1E1B2E)
private val Muted = Color(0xFF6B6880)
private val Canvas = Color(0xFFFAF8FF)
private val Overdue = Color(0xFFC2410C)

/** Home-screen checklist for today, read from the offline cache; ticks go through the outbox. */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val e = entry(context)
        val today = UkTime.todayIso()
        val me = e.store().current?.profileId
        val board = e.hub().observeBoard(today).first().filtered(PersonFilter.fromKey(e.store().widgetPerson), me)
        val signedIn = me != null
        provideContent {
            GlanceTheme {
                Content(signedIn, board.overdue.filter { !it.completed }, board.today)
            }
        }
    }

    @Composable
    private fun Content(signedIn: Boolean, overdue: List<Slot>, today: List<Slot>) {
        val open = actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("whenthef://today")).setClassName("uk.georgehall.whenthefis", MainActivity::class.java.name))
        Column(GlanceModifier.fillMaxSize().background(Canvas).cornerRadius(24.dp).padding(14.dp)) {
            Row(GlanceModifier.fillMaxWidth().clickable(open), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Text("Today", style = TextStyle(color = FixedColor(Ink), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Text(UkTime.longDate(UkTime.today()), style = TextStyle(color = FixedColor(Muted), fontSize = 12.sp))
                }
                if (signedIn) {
                    Box(GlanceModifier.background(Violet).cornerRadius(20.dp).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("${today.count { it.completed }}/${today.size} done", style = TextStyle(color = FixedColor(Color.White), fontSize = 12.sp, fontWeight = FontWeight.Medium))
                    }
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            when {
                !signedIn -> Text("Open the app to sign in", style = TextStyle(color = FixedColor(Muted)), modifier = GlanceModifier.clickable(open))
                today.isEmpty() && overdue.isEmpty() -> Text("Nothing due today 🎉", style = TextStyle(color = FixedColor(Muted)))
                else -> LazyColumn {
                    items(overdue, itemId = { ("o" + it.key).hashCode().toLong() }) { Item(it, isOverdue = true) }
                    items(today, itemId = { it.key.hashCode().toLong() }) { Item(it, isOverdue = false) }
                }
            }
        }
    }

    @Composable
    private fun Item(s: Slot, isOverdue: Boolean) {
        val params = actionParametersOf(
            TickAction.Task to s.taskId, TickAction.Date to s.dueDate,
            TickAction.Profile to (s.profileIdForApi ?: ""), TickAction.Done to !s.completed,
        )
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(width = 4.dp, height = 22.dp).background(colourFor(s.categoryColour ?: s.ownerColour)).cornerRadius(2.dp)) {}
            Spacer(GlanceModifier.width(6.dp))
            CheckBox(
                checked = s.completed,
                onCheckedChange = actionRunCallback<TickAction>(params),
                text = buildString {
                    append(s.title)
                    s.dueTime?.let { append(" · ").append(it.take(5)) }
                    if (isOverdue) append(" · overdue")
                },
                style = TextStyle(
                    color = FixedColor(if (isOverdue) Overdue else Ink), fontSize = 14.sp,
                    textDecoration = if (s.completed) TextDecoration.LineThrough else TextDecoration.None,
                ),
                maxLines = 2,
            )
        }
    }
}

class TickAction : ActionCallback {
    companion object {
        val Task = ActionParameters.Key<String>("task")
        val Date = ActionParameters.Key<String>("date")
        val Profile = ActionParameters.Key<String>("profile")
        val Done = ActionParameters.Key<Boolean>("done")
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val e = entry(context)
        val task = parameters[Task] ?: return
        val date = parameters[Date] ?: return
        e.hub().setDone(task, date, parameters[Profile]?.ifBlank { null }, parameters[Done] ?: true)
        TodayWidget().update(context, glanceId)
        e.sync().flushOutbox()
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

@Singleton
class WidgetUpdater @Inject constructor(@ApplicationContext private val ctx: Context) {
    suspend fun updateAll() {
        runCatching {
            if (GlanceAppWidgetManager(ctx).getGlanceIds(TodayWidget::class.java).isNotEmpty()) TodayWidget().updateAll(ctx)
        }
    }
}

