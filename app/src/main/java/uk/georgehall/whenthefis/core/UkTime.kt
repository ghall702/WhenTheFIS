package uk.georgehall.whenthefis.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** All task dates are UK local (Europe/London), never UTC or the device zone. */
object UkTime {
    val ZONE: ZoneId = ZoneId.of("Europe/London")
    private val UK = Locale.UK

    fun now(): ZonedDateTime = ZonedDateTime.now(ZONE)
    fun today(): LocalDate = LocalDate.now(ZONE)
    fun todayIso(): String = today().toString()
    fun nowMinutes(): Int = now().let { it.hour * 60 + it.minute }

    fun parse(iso: String): LocalDate = LocalDate.parse(iso.take(10))

    /** "Saturday 6 December" */
    fun longDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", UK))
    fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE d MMM", UK))
    fun dayName(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE", UK))
    fun monthYear(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("MMMM yyyy", UK))

    fun relative(d: LocalDate, today: LocalDate = today()): String = when (d) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> shortDate(d)
    }

    /** "18:30:00" or "18:30" → "18:30" */
    fun hhmm(t: String?): String? = t?.take(5)

    fun parseTime(t: String?): LocalTime? = t?.let { runCatching { LocalTime.parse(it.take(5)) }.getOrNull() }

    fun startOfWeek(d: LocalDate): LocalDate = d.with(DayOfWeek.MONDAY).let { if (it.isAfter(d)) it.minusWeeks(1) else it }

    fun greeting(): String = when (now().hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
}
