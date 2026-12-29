package com.projectpillbox.app.feature.patient

import java.time.*

internal data class ReminderTime(
    val time: LocalTime,
    val weekdays: Set<Int>,
    val zone: ZoneId,
    val start: LocalDate,
    val end: LocalDate?,
    val minutes: Int,
) {
    fun next(after: Instant, ignore: Set<LocalDate> = emptySet()): Instant? {
        val earliest = after.plusSeconds(minutes * 60L)
        var day = maxOf(start, earliest.atZone(zone).toLocalDate())
        if (weekdays.none { it in 1..7 }) return null
        while (end == null || day <= end) {
            val instant = day.atTime(time).atZone(zone).toInstant()
            if (day.dayOfWeek.value in weekdays && day !in ignore && instant > earliest) return instant
            day = day.plusDays(1)
        }
        return null
    }
}
