package com.projectpillbox.app.feature.patient

import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val spanish = Locale.forLanguageTag("es")
internal val allDays = (1..7).toSet()
internal val dayLetters = listOf("L", "M", "X", "J", "V", "S", "D")
internal fun LocalTime.clock(): String = format(DateTimeFormatter.ofPattern("HH:mm"))
internal fun LocalDate.label(): String = format(DateTimeFormatter.ofPattern("d MMM yyyy", spanish))
internal fun Set<Int>.weekLabel() = when (this) {
    allDays -> "Todos los días"
    (1..5).toSet() -> "Lunes a viernes"
    setOf(6, 7) -> "Fin de semana"
    else -> sorted().joinToString(" · ") { dayLetters[it - 1] }
}

internal data class Medicine(
    val id: String,
    val name: String,
    val strength: String = "",
    val form: String = "",
    val archived: Boolean = false,
) {
    val title get() = listOf(name, strength).filter { it.isNotBlank() }.joinToString(" ")
}

internal data class Schedule(
    val id: String,
    val medicineId: String,
    val dose: String,
    val time: LocalTime,
    val days: Set<Int>,
    val zone: ZoneId,
    val start: LocalDate,
    val end: LocalDate? = null,
    val reminders: Set<Int> = emptySet(),
    val soundAlarm: Boolean = false,
) {
    fun occurs(day: LocalDate) = day >= start && (end == null || day <= end) && day.dayOfWeek.value in days
    fun instant(day: LocalDate): Instant = day.atTime(time).atZone(zone).toInstant()
}

internal enum class DoseStatus(val value: String, val label: String) {
    Pending("pending", "Pendiente"), Taken("taken", "Tomada"), Skipped("skipped", "Omitida")
}

internal data class Dose(
    val scheduleId: String,
    val at: Instant,
    val title: String,
    val dose: String,
    val status: DoseStatus = DoseStatus.Pending,
    val takenAt: Instant? = null,
    val logId: String? = null,
)

internal data class Pillbox(
    val displayName: String = "",
    val zone: ZoneId = ZoneId.systemDefault(),
    val medicines: List<Medicine> = emptyList(),
    val schedules: List<Schedule> = emptyList(),
    val logs: List<Dose> = emptyList(),
) {
    val active get() = medicines.filterNot { it.archived }
    fun slots(id: String) = schedules.filter { it.medicineId == id }.sortedBy { it.time }

    // Los registros guardados conservan nombre, dosis y fecha aunque se edite o archive la pauta.
    fun day(date: LocalDate): List<Dose> {
        val names = active.associateBy { it.id }
        val slots = schedules.associateBy { it.id }
        val saved = logs.filter { log ->
            if (log.at.atZone(zone).toLocalDate() != date) return@filter false
            if (log.status != DoseStatus.Pending) return@filter true
            val slot = slots[log.scheduleId] ?: return@filter false
            slot.medicineId in names && slot.occurs(log.at.atZone(slot.zone).toLocalDate())
        }
        val recorded = logs.mapNotNull { log ->
            val slot = slots[log.scheduleId] ?: return@mapNotNull null
            log.scheduleId to log.at.atZone(slot.zone).toLocalDate()
        }.toSet()
        val planned = schedules.flatMap { slot ->
            val medicine = names[slot.medicineId] ?: return@flatMap emptyList()
            val local = date.atStartOfDay(zone).withZoneSameInstant(slot.zone).toLocalDate()
            (0L..2L).mapNotNull { offset ->
                val day = local.plusDays(offset)
                val at = slot.instant(day)
                if (!slot.occurs(day) || at.atZone(zone).toLocalDate() != date) return@mapNotNull null
                // Un cambio de hora no duplica una toma aunque cruce medianoche en la zona del perfil.
                if ((slot.id to day) in recorded) return@mapNotNull null
                Dose(slot.id, at, medicine.title, slot.dose)
            }
        }
        return (saved + planned).sortedBy { it.at }
    }
}

internal data class Plan(
    val medicineId: String? = null,
    val scheduleId: String? = null,
    val name: String = "",
    val strength: String = "",
    val form: String = "",
    val dose: String = "",
    val times: List<LocalTime> = emptyList(),
    val days: Set<Int> = allDays,
    val start: LocalDate,
    val end: LocalDate? = null,
    val zone: ZoneId,
    val reminders: Set<Int> = emptySet(),
    val soundAlarm: Boolean? = null,
) {
    fun validate(box: Pillbox): String? = when {
        name.isBlank() -> "Escribe el nombre del medicamento."
        dose.isBlank() -> "Escribe la dosis indicada en tu receta."
        times.isEmpty() -> "Selecciona una hora para la toma."
        days.isEmpty() -> "Selecciona al menos un día de la semana."
        end != null && end < start -> "La fecha final debe ser igual o posterior al inicio."
        (0L..6L).none { n -> start.plusDays(n).let { (end == null || it <= end) && it.dayOfWeek.value in days } } ->
            "Los días elegidos no están dentro de las fechas de la pauta."
        times.distinct().size != times.size -> "Hay una hora repetida."
        scheduleId != null && times.size != 1 -> "Edita una hora por vez."
        box.active.any {
            it.id != medicineId && it.name.equals(name.trim(), true) && it.strength.equals(strength.trim(), true) && it.form.equals(form.trim(), true)
        } -> "Ya está en tu botiquín. Abre su ficha para añadir otro horario."
        box.schedules.any { other ->
            other.id != scheduleId && other.medicineId == medicineId && other.time in times &&
                days.any { it in other.days } && (other.end == null || start <= other.end) &&
                (end == null || other.start <= end)
        } -> "Este medicamento ya tiene un horario que coincide."
        else -> null
    }
}

internal enum class Section { Today, Cabinet, History, Assistant, Memory }
internal enum class Page { Main, Detail, Form, Profile, Scanner, Diary, Caregiver }

internal fun Dose.confirmationLabel(now: Instant): String = when (status) {
    DoseStatus.Taken -> "Confirmada"
    DoseStatus.Skipped -> "Omitida"
    DoseStatus.Pending -> if (at.plusSeconds(1800) <= now) "Sin confirmar" else "Pendiente"
}

internal data class PatientState(
    val email: String,
    val box: Pillbox = Pillbox(),
    val now: Instant = Instant.now(),
    val section: Section = Section.Today,
    val page: Page = Page.Main,
    val date: LocalDate = now.atZone(box.zone).toLocalDate(),
    val selectedId: String? = null,
    val plan: Plan? = null,
    val focused: Dose? = null,
    val symptomPrompt: Dose? = null,
    val ready: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
) {
    val today get() = now.atZone(box.zone).toLocalDate()
    val selected get() = box.medicines.find { it.id == selectedId }
    val name get() = box.displayName.trim().substringBefore(' ').ifEmpty { email.substringBefore('@').replaceFirstChar { it.uppercase() } }
}

internal sealed interface PatientEvent {
    data class Go(val section: Section) : PatientEvent
    data class Date(val value: LocalDate) : PatientEvent
    data class Detail(val id: String) : PatientEvent
    data class Edit(val schedule: Schedule? = null, val scanned: String = "") : PatientEvent
    data class Save(val plan: Plan) : PatientEvent
    data class Focus(val dose: Dose?) : PatientEvent
    data class Record(val status: DoseStatus, val takenAt: Instant? = null) : PatientEvent
    data object Account : PatientEvent
    data object Archive : PatientEvent
    data class ArchiveMedicines(val ids: Set<String>) : PatientEvent
    data class DeleteArchivedMedicines(val ids: Set<String>) : PatientEvent
    data object Scan : PatientEvent
    data object Diary : PatientEvent
    data object Caregiver : PatientEvent
    data object DismissSymptom : PatientEvent
    data object Back : PatientEvent
    data object Reload : PatientEvent
    data object Dismiss : PatientEvent
    data object Exit : PatientEvent
}

internal typealias Send = (PatientEvent) -> Unit
