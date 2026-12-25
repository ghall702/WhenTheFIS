package uk.georgehall.whenthefis.widget

import uk.georgehall.whenthefis.data.remote.CountsDto
import uk.georgehall.whenthefis.data.remote.TodaySummaryDto
import uk.georgehall.whenthefis.domain.PersonFilter

/**
 * The widget badge, from the server's counts (never worked out on the phone). Everyone is `all`, Household is
 * `shared`, a person is their row; "Me" is my row plus Household, as the "Me" list shows both.
 * Null when the server sent no summary (older server): the caller then counts the cached list.
 */
fun summaryCounts(summary: TodaySummaryDto?, filter: PersonFilter, me: String?): CountsDto? {
    summary ?: return null
    fun person(id: String?) = summary.people.firstOrNull { it.id == id }?.let { CountsDto(it.outstanding, it.overdue, it.done) } ?: CountsDto()
    return when (filter) {
        PersonFilter.Everyone -> summary.all
        PersonFilter.Shared -> summary.shared
        is PersonFilter.Of -> person(filter.id)
        PersonFilter.Me -> person(me).let { p -> CountsDto(p.outstanding + summary.shared.outstanding, p.overdue + summary.shared.overdue, p.done + summary.shared.done) }
    }
}
