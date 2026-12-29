package com.projectpillbox.app.feature.patient

import com.projectpillbox.app.feature.patient.data.PatientRepository
import com.projectpillbox.app.feature.patient.data.SoundAlarmSetupRequired
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

internal class PatientController(
    email: String,
    private val repository: PatientRepository,
    private val scope: CoroutineScope,
    private val updateAlarms: (Pillbox) -> Unit = {},
) {
    private val mutable = MutableStateFlow(PatientState(email))
    val state = mutable.asStateFlow()
    private var current: PatientState
        get() = mutable.value
        set(value) { mutable.value = value }

    fun tick(now: Instant = Instant.now()) {
        val old = current
        val date = if (old.date == old.today && old.section == Section.Today && old.focused == null)
            now.atZone(old.box.zone).toLocalDate() else old.date
        current = old.copy(now = now, date = date)
    }

    fun dispatch(event: PatientEvent) {
        if (current.busy) return
        val s = current.copy(error = null, message = null)
        if (!s.ready && event != PatientEvent.Reload && event != PatientEvent.Dismiss) return
        when (event) {
            PatientEvent.Reload -> reload()
            PatientEvent.Dismiss -> current = s
            is PatientEvent.Go -> current = s.copy(section = event.section, page = Page.Main, selectedId = null,
                date = s.today, focused = null, plan = null)
            is PatientEvent.Date -> current = s.copy(date = event.value)
            PatientEvent.Account -> current = s.copy(page = Page.Profile)
            PatientEvent.Scan -> current = s.copy(page = Page.Scanner, selectedId = null)
            PatientEvent.Diary -> current = s.copy(page = Page.Diary, focused = null)
            PatientEvent.Caregiver -> current = s.copy(page = Page.Caregiver, focused = null)
            PatientEvent.DismissSymptom -> current = s.copy(symptomPrompt = null)
            is PatientEvent.Detail -> if (s.box.medicines.any { it.id == event.id }) {
                current = s.copy(page = Page.Detail, selectedId = event.id, focused = null)
            }
            PatientEvent.Back -> current = when {
                s.focused != null -> s.copy(focused = null)
                s.page == Page.Form && s.selected != null -> s.copy(page = Page.Detail, plan = null)
                s.page != Page.Main -> s.copy(page = Page.Main, plan = null, selectedId = null)
                else -> s.copy(section = Section.Today, date = s.today)
            }
            is PatientEvent.Edit -> {
                val med = s.selected
                if (med?.archived == true) return
                val rule = event.schedule
                val draft = Plan(
                    med?.id, rule?.id, med?.name ?: event.scanned, med?.strength.orEmpty(), med?.form.orEmpty(),
                    rule?.dose.orEmpty(), listOfNotNull(rule?.time), rule?.days ?: allDays,
                    rule?.start ?: s.today, rule?.end, rule?.zone ?: s.box.zone, rule?.reminders.orEmpty(),
                    soundAlarm = true.takeIf { rule?.soundAlarm == true },
                )
                current = s.copy(page = Page.Form, plan = draft)
            }
            is PatientEvent.Save -> {
                if (s.page != Page.Form || s.plan?.medicineId != event.plan.medicineId ||
                    s.plan?.scheduleId != event.plan.scheduleId) return
                val error = event.plan.validate(s.box)
                if (error != null) { current = s.copy(error = error); return }
                change("Horario guardado.") {
                    repository.save(event.plan, s.plan?.reminders.orEmpty())
                }
            }
            PatientEvent.Archive -> {
                val med = s.selected ?: return
                change(if (med.archived) "Medicamento restaurado." else "Medicamento archivado.") {
                    repository.archive(med)
                }
            }
            is PatientEvent.ArchiveMedicines -> {
                val ids = event.ids.intersect(s.box.medicines.map { it.id }.toSet())
                if (ids.isEmpty()) return
                change(if (ids.size == 1) "Medicamento archivado." else "Medicamentos archivados.") {
                    ids.forEach { id ->
                        repository.archive(s.box.medicines.first { it.id == id })
                    }
                }
            }
            is PatientEvent.DeleteArchivedMedicines -> {
                val ids = event.ids.intersect(s.box.medicines.filter { it.archived }.map { it.id }.toSet())
                if (ids.isEmpty()) return
                change(if (ids.size == 1) "Medicamento eliminado permanentemente." else "Medicamentos eliminados permanentemente.") {
                    repository.deleteArchived(ids)
                }
            }
            is PatientEvent.Focus -> current = s.copy(focused = event.dose)
            is PatientEvent.Record -> {
                val dose = s.focused ?: return
                val date = dose.at.atZone(s.box.zone).toLocalDate()
                if (date > s.today || dose.status == event.status) return
                if (event.status == DoseStatus.Taken && (event.takenAt == null ||
                        event.takenAt > Instant.now() || event.takenAt.atZone(s.box.zone).toLocalDate() != date)) {
                    current = s.copy(error = "Revisa la fecha y la hora de la toma.")
                    return
                }
                change(if (event.status == DoseStatus.Pending) "Registro corregido." else "Toma registrada.",
                    dose.copy(status = event.status, takenAt = event.takenAt).takeIf { event.status == DoseStatus.Taken }) {
                    repository.record(dose, event.status, event.takenAt)
                }
            }
            PatientEvent.Exit -> Unit
        }
    }

    private fun reload() = runRequest(null) {}

    private fun change(message: String, prompt: Dose? = null, write: suspend () -> Unit) = runRequest(message, prompt, write)

    private fun runRequest(message: String?, prompt: Dose? = null, write: suspend () -> Unit) {
        val before = current
        current = before.copy(busy = true, error = null, message = null)
        scope.launch {
            var saved = false
            try {
                write()
                saved = message != null
                val box = repository.load()
                val now = Instant.now()
                val day = if (before.ready) before.date else now.atZone(box.zone).toLocalDate()
                val warning = runCatching { updateAlarms(box) }.exceptionOrNull()
                current = before.copy(
                    ready = true, box = box, now = now, date = day, busy = false, message = message,
                    page = Page.Main, selectedId = null, plan = null, focused = null, symptomPrompt = prompt,
                    error = if (warning == null) null else "Revisa los avisos del dispositivo. No se pudieron programar.",
                )
            } catch (_: SoundAlarmSetupRequired) {
                current = before.copy(busy = false, error = "Ejecuta la migración de alarmas en Supabase para guardar este horario.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // No repetir escrituras a ciegas si se corta la conexión entre dos tablas.
                current = before.copy(ready = false, busy = false, focused = null, error = when {
                    saved -> "Se guardó el cambio. Vuelve a cargar tu pastillero para verlo."
                    message != null -> "No pudimos confirmar todos los cambios. Recarga y revisa tu pastillero antes de repetirlos."
                    else -> "No pudimos cargar tu pastillero. Revisa tu conexión e inténtalo de nuevo."
                })
            }
        }
    }
}
