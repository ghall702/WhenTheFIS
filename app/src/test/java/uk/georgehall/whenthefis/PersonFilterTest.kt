package uk.georgehall.whenthefis

import org.junit.Assert.assertEquals
import org.junit.Test
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.domain.SlotStatus

/** Mirrors the server's person=me | shared | <id> filter. */
class PersonFilterTest {
    private fun slot(owner: String?, column: String) = Slot("k$owner$column", "t", "T", "2026-12-06", null, "task", null, column, owner, null, null,
        if (owner == null) "either" else "person", null, null, null, null, emptyList(), null, SlotStatus.Todo, false, null, false)

    private val mine = slot("me", "me")
    private val either = slot(null, "shared")
    private val jo = slot("jo", "jo")
    private val outsider = slot("ex", "shared")
    private val all = listOf(mine, either, jo, outsider)

    // "Me" (the My tasks widget and chip) always includes everything in the Shared column.
    @Test fun me() = assertEquals(listOf(mine, either, outsider), all.filter { PersonFilter.Me.matches(it, "me") })
    @Test fun shared() = assertEquals(listOf(either, outsider), all.filter { PersonFilter.Shared.matches(it, "me") })
    @Test fun person() = assertEquals(listOf(jo), all.filter { PersonFilter.Of("jo").matches(it, "me") })
    @Test fun keys() { listOf(PersonFilter.Me, PersonFilter.Shared, PersonFilter.Everyone, PersonFilter.Of("x")).forEach { assertEquals(it, PersonFilter.fromKey(it.key)) } }
}
