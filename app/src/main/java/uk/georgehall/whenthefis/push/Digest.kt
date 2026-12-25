package uk.georgehall.whenthefis.push

/**
 * The to-do digest that's on screen: one per person (same tag every time, so a new one replaces the old).
 * Lines come off live as their jobs are ticked; lines without a task (headings, notes) always stay.
 */
data class DigestState(
    val tag: String,
    val title: String,
    val body: String,
    val items: List<DigestItem>,
    /** Jobs the server left out past its line cap ("+N more"). Fixed for the life of this digest. */
    val more: Int,
    val expiresAt: Long,
    val allDone: Boolean = false,
) {
    /** Inbox lines: the body first, then one per job. */
    val lines: List<String> get() = if (allDone) emptyList() else listOfNotNull(body.takeIf { it.isNotBlank() }) + items.map { it.text }

    companion object {
        const val ALL_DONE_TITLE = "🎉 All done for today! 🎉"
        const val ALL_DONE_BODY = "Everything's ticked off. Enjoy your evening ✨"
        const val ALL_DONE_MS = 10 * 60_000L

        fun from(p: PushPayload, now: Long = System.currentTimeMillis()): DigestState {
            val items = p.items.ifEmpty { p.lines.map { DigestItem(null, null, it) } }
            return DigestState(
                tag = p.tag ?: "digest:${p.profileId.orEmpty()}",
                title = p.title, body = p.body, items = items,
                more = ((p.total ?: items.size) - items.size).coerceAtLeast(0),
                expiresAt = now + (p.expiresIn ?: 3 * 3600L) * 1000,
                allDone = p.allDone,
            ).let { if (it.allDone) it.toAllDone(now) else it }
        }
    }

    fun toAllDone(now: Long = System.currentTimeMillis()) =
        copy(title = ALL_DONE_TITLE, body = ALL_DONE_BODY, items = emptyList(), more = 0, allDone = true, expiresAt = now + ALL_DONE_MS)

    /**
     * Without the jobs in [doneKeys] ("taskId:dueDate"). Null when nothing changed. When the last job goes
     * (and nothing was left out past the cap, and no task-less lines remain) it turns into "All done".
     */
    fun without(doneKeys: Set<String>, openKeys: Set<String>? = null, today: String? = null, now: Long = System.currentTimeMillis()): DigestState? {
        if (allDone) return null
        fun gone(i: DigestItem): Boolean {
            if (i.taskId == null || i.dueDate == null) return false
            val key = "${i.taskId}:${i.dueDate}"
            if (key in doneKeys) return true
            // Today's and missed jobs are always on the board while open; one that isn't has been dealt with.
            return openKeys != null && today != null && i.dueDate <= today && key !in openKeys
        }
        val kept = items.filterNot(::gone)
        if (kept.size == items.size) return null
        return if (kept.isEmpty() && more == 0) toAllDone(now) else copy(items = kept)
    }
}
