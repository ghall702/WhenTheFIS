package uk.georgehall.whenthefis.data.repo

import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.sync.SyncScheduler
import uk.georgehall.whenthefis.widget.WidgetUpdater
import javax.inject.Inject
import javax.inject.Singleton

/** Tick / undo / snooze / hand-over used by every screen: local first, then the outbox. */
@Singleton
class SlotActions @Inject constructor(
    private val hub: HubRepository,
    private val sync: SyncScheduler,
    private val widgets: WidgetUpdater,
    private val chime: uk.georgehall.whenthefis.core.Chime,
    private val notifier: uk.georgehall.whenthefis.push.Notifier,
) {
    /** [doneBy]: the household person who actually did it (kitchen display); null = the signed-in account. */
    suspend fun toggle(slot: Slot, doneBy: Person? = null) {
        if (slot.isGoodStuff) return // plans are never ticked
        val done = !slot.completed
        if (done) {
            chime.play() // on tick only, never on untick
            notifier.cancelFor(slot.taskId, slot.dueDate, slot.profileIdForApi) // and the reminder / Now Bar item goes
        }
        hub.setDone(slot.taskId, slot.dueDate, slot.profileIdForApi, done, completedBy = doneBy?.id?.takeIf { done }, completedByName = doneBy?.name?.takeIf { done && it.isNotBlank() })
        widgets.updateAll()
        // Try straight away; if that fails (offline), WorkManager retries when the network is back.
        if (!hub.flushOutbox()) sync.flushOutbox()
    }

    suspend fun snooze(slot: Slot, minutes: Int = 15): Boolean {
        hub.enqueueSnooze(slot.taskId, slot.dueDate, slot.profileIdForApi, minutes)
        val ok = hub.flushOutbox()
        if (!ok) sync.flushOutbox()
        return ok
    }

    suspend fun handOver(taskId: String, toId: String, fromDate: String?, untilDate: String?, permanent: Boolean, refreshDate: String): Result<Unit> =
        hub.transfer(taskId, toId, fromDate, untilDate, permanent).onSuccess {
            hub.bootstrap(refreshDate)
            widgets.updateAll()
        }
}
