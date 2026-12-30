package com.projectpillbox.app.feature.patient

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.projectpillbox.app.feature.patient.data.PatientRepository
import com.projectpillbox.app.feature.patient.presentation.PatientScreen
import com.projectpillbox.app.feature.patient.presentation.PhoneTools
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.*

@RunWith(AndroidJUnit4::class)
class PatientScreenTest {
    @get:Rule val compose = createComposeRule()
    private val med = Medicine("m", "Producto de prueba")
    private val zone = ZoneId.of("UTC")
    private val slot = Schedule("s", med.id, "Según receta", LocalTime.NOON, allDays, zone,
        LocalDate.now(zone).minusDays(1))

    private fun start(empty: Boolean = false) {
        val fake = object : PatientRepository {
            var data = if (empty) Pillbox("Sofía", zone) else Pillbox("Sofía", zone, listOf(med), listOf(slot))
            override suspend fun load() = data
            override suspend fun record(dose: Dose, status: DoseStatus, takenAt: Instant?) {
                data = data.copy(logs = listOf(dose.copy(status = status, takenAt = takenAt, logId = "one")))
            }
            override suspend fun archive(medicine: Medicine) {
                data = data.copy(medicines = listOf(medicine.copy(archived = !medicine.archived)))
            }
            override suspend fun deleteArchived(ids: Set<String>) {
                check(data.medicines.filter { it.id in ids }.all { it.archived })
                data = data.copy(
                    medicines = data.medicines.filterNot { it.id in ids },
                    schedules = data.schedules.filterNot { it.medicineId in ids },
                )
            }
            override suspend fun save(plan: Plan, previous: Set<Int>) = error("Escritura inesperada")
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val model = remember { PatientController("sofia@example.com", fake, scope) }
            LaunchedEffect(model) { model.dispatch(PatientEvent.Reload) }
            val state by model.state.collectAsState()
            PatientScreen(state, PhoneTools(readout = "Etiqueta de prueba"), model::dispatch)
        }
        compose.waitForIdle()
    }

    @Test fun doseConfirmationCanBeCorrectedFromHistory() {
        start()
        compose.onNodeWithText("Pendiente").performScrollTo().performClick()
        compose.onNodeWithText("Tomada ahora").performScrollTo().performClick()
        compose.onNodeWithText("1 de 1 tomas").assertExists()
        compose.onNodeWithText("Historial").performClick()
        compose.onNodeWithText("Tomada").performScrollTo().performClick()
        compose.onNodeWithText("Volver a pendiente").performScrollTo().performClick()
        compose.onNodeWithText("Pendiente").assertExists()
    }

    @Test fun archiveRequiresConfirmationAndCanBeRestored() {
        start()
        compose.onNodeWithText("Botiquín").performClick()
        compose.onNodeWithText(med.name).performScrollTo().performClick()
        compose.onNodeWithText("Archivar medicamento").performScrollTo().performClick()
        compose.onNodeWithText("Archivar").performClick()
        compose.onNodeWithText("Archivados · 1").performScrollTo().performClick()
        compose.onNodeWithText(med.name).performScrollTo().performClick()
        compose.onNodeWithText("Restaurar medicamento").performScrollTo().performClick()
        compose.onNodeWithText("Restaurar").performClick()
        compose.onNodeWithText("Activos · 1").assertExists()
    }

    @Test fun newUserHasNoFixturesAndNeedsACompletePrescription() {
        start(empty = true)
        compose.onNodeWithText(med.name).assertDoesNotExist()
        compose.onNodeWithText("Añadir medicamento").performScrollTo().performClick()
        compose.onNodeWithText("Guardar medicamento").performScrollTo().performClick()
        compose.onNodeWithText("Escribe el nombre del medicamento.").assertExists()
    }

    @Test fun assistantAndScannerOpenWithoutRecordingDoses() {
        start()
        compose.onNodeWithText("Asistente").performClick()
        compose.onNodeWithText("¿Qué tengo pendiente hoy?").performScrollTo().performClick()
        compose.onNodeWithText(med.name, substring = true).assertExists()
        compose.onNodeWithContentDescription("Escanear envase").performClick()
        compose.onNodeWithText("Usar en nuevo medicamento").performScrollTo().performClick()
        compose.onNodeWithText("Nuevo medicamento").assertExists()
        compose.onNodeWithText("Etiqueta de prueba").assertExists()
    }
}
