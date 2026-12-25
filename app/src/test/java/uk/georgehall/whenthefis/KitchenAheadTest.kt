package uk.georgehall.whenthefis

import org.junit.Assert.assertEquals
import org.junit.Test
import uk.georgehall.whenthefis.ui.kitchen.KitchenAhead
import java.time.LocalDate

class KitchenAheadTest {
    private val wed = LocalDate.parse("2026-12-23")

    @Test fun rangeEnds() {
        assertEquals(wed, KitchenAhead.Today.end(wed))
        assertEquals(LocalDate.parse("2026-12-27"), KitchenAhead.Week.end(wed)) // UK week ends Sunday
        assertEquals(LocalDate.parse("2026-12-31"), KitchenAhead.Month.end(wed))
        assertEquals(LocalDate.parse("2026-12-31"), KitchenAhead.Year.end(wed))
        assertEquals(LocalDate.parse("2027-02-28"), KitchenAhead.Month.end(LocalDate.parse("2027-02-03")))
        // On a Sunday "this week" is just today.
        assertEquals(LocalDate.parse("2026-12-27"), KitchenAhead.Week.end(LocalDate.parse("2026-12-27")))
    }
}
