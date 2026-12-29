package com.projectpillbox.app.feature.patient

import com.projectpillbox.app.feature.patient.notifications.ScheduledAlert
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ScheduledAlertTest {
    private val day = LocalDate.of(2026, 12, 24)
    private val at = Instant.parse("2026-12-24T09:00:00Z").toEpochMilli()
    private val alarm = ScheduledAlert("slot:0:true", true, "09:00", (1..7).toSet(), "UTC",
        day.toString(), null, 0, emptySet())

    @Test fun aSecondWarningCanArriveAfterTheDoseHour() {
        val scheduled = alarm.reschedule(at - 60_000)
        assertEquals(at, scheduled.trigger)
        assertFalse(scheduled.canDeliver(at - 1))
        assertTrue(scheduled.canDeliver(at + 35 * 60_000))
        assertFalse(scheduled.canDeliver(at + 61 * 60_000))
        assertEquals(at + 86_400_000, scheduled.reschedule(at).trigger)
    }

    @Test fun advancesPastRecordedDosesAndExpiredAdvanceReminders() {
        val scheduled = alarm.copy(minutes = 30, sound = false, completedDays = setOf(day.toEpochDay()))
            .reschedule(at - 3_600_000)
        val nextDose = at + 86_400_000
        assertEquals(nextDose, scheduled.nextDose)
        assertEquals(nextDose - 1_800_000, scheduled.trigger)
        assertFalse(scheduled.canDeliver(nextDose + 1))
    }
}
