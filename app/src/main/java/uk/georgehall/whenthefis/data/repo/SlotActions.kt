package uk.georgehall.whenthefis.data.repo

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
) {
    suspend fun toggle(slot: Slot) {
        hub.setDone(slot.taskId, slot.dueDate, slot.profileIdForApi, !slot.completed)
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
