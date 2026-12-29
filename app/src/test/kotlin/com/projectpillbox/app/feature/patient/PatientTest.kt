package com.projectpillbox.app.feature.patient

import com.projectpillbox.app.feature.patient.data.PatientRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class PatientTest {
    private val zone = ZoneId.of("America/Guayaquil")
    private val day = LocalDate.of(2026, 12, 23)
    private val med = Medicine("m", "Ácido fólico", "X", "Tableta")
    private val slot = Schedule("s", "m", "Según receta", LocalTime.of(10, 30), allDays, zone, day)
    private val box = Pillbox("Alex Lima", zone, listOf(med), listOf(slot))
    private val dose = box.day(day).single()
    private val plan = Plan(name = "Otro", dose = "Dosis de prueba", times = listOf(slot.time), start = day, zone = zone)

    @Test fun historyPreservesSnapshotsAndNeverDuplicatesAfterAnEdit() {
        val marked = dose.copy(status = DoseStatus.Taken, takenAt = dose.at)
        val edited = box.copy(
            medicines = listOf(med.copy(name = "Otro")),
            schedules = listOf(slot.copy(time = LocalTime.NOON)), logs = listOf(marked),
        )
        assertEquals(listOf(marked), edited.day(day))
        assertEquals("Otro X", edited.day(day.plusDays(1)).single().title)
        val archived = edited.copy(medicines = listOf(med.copy(archived = true)))
        assertEquals(listOf(marked), archived.day(day))
        assertTrue(archived.copy(logs = listOf(dose)).day(day).isEmpty())
        assertTrue(archived.day(day.plusDays(1)).isEmpty())
    }

    @Test fun editingAcrossMidnightInProfileZoneDoesNotDuplicateAnExistingLog() {
        val utc = ZoneId.of("UTC")
        val marked = dose.copy(status = DoseStatus.Taken, takenAt = dose.at)
        val updated = box.copy(zone = utc, schedules = listOf(slot.copy(time = LocalTime.of(23, 30))),
            logs = listOf(marked))
        assertEquals(listOf(marked), updated.day(day))
        assertTrue(updated.day(day.plusDays(1)).isEmpty())
        assertEquals(1, updated.day(day.plusDays(2)).size)
    }

    @Test fun dateRangeWeekdaysAndTimeZonesAreRespected() {
        val first = slot.copy(time = LocalTime.of(23, 30), days = setOf(3), end = day.plusDays(6))
        val paris = box.copy(zone = ZoneId.of("Europe/Paris"), schedules = listOf(first))
        assertTrue(paris.day(day).isEmpty())
        assertEquals(first.instant(day), paris.day(day.plusDays(1)).single().at)
        assertTrue(paris.day(day.plusDays(8)).isEmpty())
        assertTrue(box.day(day.minusDays(1)).isEmpty())
    }

    @Test fun avoidDuplicatePlansAndEmptyRecurrences() {
        assertNull(plan.validate(box))
        assertNotNull(plan.copy(times = emptyList()).validate(box))
        assertNotNull(plan.copy(days = emptySet()).validate(box))
        assertNotNull(plan.copy(dose = " ").validate(box))
        assertNotNull(plan.copy(end = day.minusDays(1)).validate(box))
        assertNotNull(plan.copy(end = day, days = setOf(2)).validate(box))
        assertNotNull(plan.copy(times = listOf(slot.time, slot.time)).validate(box))
        assertNotNull(plan.copy(medicineId = med.id).validate(box))
        assertNull(plan.copy(medicineId = med.id, scheduleId = slot.id).validate(box))
        assertNotNull(plan.copy(name = med.name.lowercase(), form = med.form, strength = med.strength).validate(box))
    }

    @Test fun earlierAlertCanFallOnPreviousCalendarDay() {
        val early = ReminderTime(LocalTime.of(0, 15), setOf(3), zone, day, day, 120)
        val due = day.atTime(0, 15).atZone(zone).toInstant()
        assertEquals(due, early.next(due.minusSeconds(7201)))
        assertNull(early.next(due.minusSeconds(7200)))
        assertNull(early.next(due.minusSeconds(9000), setOf(day)))
        assertEquals(due.plusSeconds(7 * 86400L), early.copy(end = null).next(due))
    }

    @Test fun daylightSavingGapSchedulesAtMostOneAlert() {
        val ny = ZoneId.of("America/New_York")
        val date = LocalDate.of(2026, 3, 8)
        val alert = ReminderTime(LocalTime.of(2, 30), allDays, ny, date, null, 0)
        val now = date.atStartOfDay(ny).toInstant()
        val first = alert.next(now)!!
        assertEquals(3, first.atZone(ny).hour)
        assertEquals(date.plusDays(1), alert.next(first)!!.atZone(ny).toLocalDate())
    }

    @Test fun assistantRespondsOnlyWithScheduleInformation() {
        val state = PatientState("test@example.com", box, dose.at.minusSeconds(300))
        assertTrue(state.answer("¿Cuál es mi próxima toma?").contains(med.title))
        assertTrue(state.answer("¿Qué tengo pendiente hoy?").contains("10:30"))
        assertTrue(state.answer("¿Qué tomé hoy?").contains("No hay"))
        assertFalse(state.answer("¿Puedo duplicar la próxima dosis?").contains(med.title))
        assertTrue(state.answer("¿Para qué sirve?").contains("médico"))
    }

    @Test fun ocrMatchesWholeNamesAndSkipsArchivedMedicines() {
        assertEquals(listOf(med), box.matches("ACIDO\nFOLICO (caja)"))
        assertTrue(box.matches("Acido folicos").isEmpty())
        assertTrue(box.copy(medicines = listOf(med.copy(archived = true))).matches(med.name).isEmpty())
    }

    private inner class MemoryStore : PatientRepository {
        var data = box
        var writes = 0
        var fail = false
        var lastPlan: Plan? = null
        override suspend fun load(): Pillbox { check(!fail); return data }
        override suspend fun record(dose: Dose, status: DoseStatus, takenAt: Instant?) {
            writes++
            data = data.copy(logs = listOf(dose.copy(status = status, takenAt = takenAt, logId = "one")))
        }
        override suspend fun save(plan: Plan, previous: Set<Int>) { writes++; lastPlan = plan }
        override suspend fun archive(medicine: Medicine) = error("Unexpected archive")
        override suspend fun deleteArchived(ids: Set<String>) = error("Unexpected permanent deletion")
    }

    @Test fun doubleTapCreatesOneWriteAndResyncsAlerts() = runTest {
        val repo = MemoryStore()
        var updates = 0
        val model = PatientController("a@example.com", repo, this) { updates++ }
        model.dispatch(PatientEvent.Reload)
        testScheduler.runCurrent()
        model.dispatch(PatientEvent.Edit())
        val save = PatientEvent.Save(plan.copy(reminders = setOf(0, 120)))
        model.dispatch(save)
        model.dispatch(save)
        testScheduler.runCurrent()
        assertEquals(1, repo.writes)
        assertEquals(2, updates)
        assertEquals(save.plan, repo.lastPlan)
        assertEquals(Page.Main, model.state.value.page)
    }

    @Test fun rejectFutureDayAndWrongDateThenAllowOmissionAndCorrection() = runTest {
        val repo = MemoryStore()
        val model = PatientController("a@example.com", repo, this)
        model.dispatch(PatientEvent.Reload)
        testScheduler.runCurrent()
        val today = model.state.value.today
        val item = dose.copy(at = slot.instant(today))
        model.dispatch(PatientEvent.Focus(dose.copy(at = slot.instant(today.plusDays(1)))))
        model.dispatch(PatientEvent.Record(DoseStatus.Skipped))
        model.dispatch(PatientEvent.Focus(item))
        model.dispatch(PatientEvent.Record(DoseStatus.Taken, slot.instant(today.minusDays(1))))
        testScheduler.runCurrent()
        assertEquals(0, repo.writes)
        assertNotNull(model.state.value.error)
        model.dispatch(PatientEvent.Record(DoseStatus.Skipped))
        testScheduler.runCurrent()
        assertEquals(DoseStatus.Skipped, repo.data.logs.single().status)
        model.dispatch(PatientEvent.Focus(repo.data.logs.single()))
        model.dispatch(PatientEvent.Record(DoseStatus.Pending))
        testScheduler.runCurrent()
        assertEquals(DoseStatus.Pending, repo.data.logs.single().status)
        assertNull(repo.data.logs.single().takenAt)
    }

    @Test fun retryAfterFailedReadNeverReplaysSavedWrite() = runTest {
        val repo = MemoryStore()
        val model = PatientController("a@example.com", repo, this)
        model.dispatch(PatientEvent.Reload)
        testScheduler.runCurrent()
        repo.fail = true
        model.dispatch(PatientEvent.Edit())
        model.dispatch(PatientEvent.Save(plan))
        testScheduler.runCurrent()
        assertFalse(model.state.value.ready)
        assertNotNull(model.state.value.error)
        repo.fail = false
        model.dispatch(PatientEvent.Reload)
        testScheduler.runCurrent()
        assertTrue(model.state.value.ready)
        assertEquals(1, repo.writes)
    }
}
