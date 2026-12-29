package com.projectpillbox.app.feature.patient

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.projectpillbox.app.feature.patient.presentation.PatientScreen
import com.projectpillbox.app.feature.patient.presentation.PhoneTools
import java.time.*

// Datos ficticios exclusivos de las vistas previas de Android Studio.
private fun demo(): PatientState {
    val zone = ZoneId.of("America/Guayaquil")
    val day = LocalDate.of(2026, 12, 23)
    val meds = listOf(
        Medicine("1", "Vitamina D", form = "Cápsula"),
        Medicine("2", "Loratadina", form = "Tableta"),
        Medicine("3", "Magnesio", form = "Comprimido"),
    )
    val slots = meds.mapIndexed { i, med ->
        Schedule(med.id, med.id, listOf("1 cápsula", "1 tableta", "1 comprimido")[i],
            LocalTime.of(8 + i * 6, 0), allDays, zone, day.minusDays(3), reminders = setOf(0, 120))
    }
    val at = slots.first().instant(day)
    val logs = listOf(Dose("1", at, meds.first().title, slots.first().dose, DoseStatus.Taken, at.plusSeconds(120), "1"))
    val box = Pillbox("Sofía Herrera", zone, meds, slots, logs)
    return PatientState("sofia@example.com", box, day.atTime(11, 30).atZone(zone).toInstant(), ready = true)
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun AgendaPreview() {
    PatientScreen(demo(), PhoneTools(notifications = true)) {}
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun BotiquinPreview() {
    PatientScreen(demo().copy(section = Section.Cabinet), PhoneTools(notifications = true)) {}
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun HistorialPreview() {
    PatientScreen(demo().copy(section = Section.History), PhoneTools(notifications = true)) {}
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun AsistentePreview() {
    PatientScreen(demo().copy(section = Section.Assistant), PhoneTools(notifications = true)) {}
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun FormularioPreview() {
    PatientScreen(demo().run { copy(page = Page.Form, plan = Plan(start = today, zone = box.zone)) }, PhoneTools(notifications = true)) {}
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun MedicamentoPreview() {
    PatientScreen(demo().copy(page = Page.Detail, selectedId = "1"), PhoneTools(notifications = true)) {}
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun EscanerPreview() {
    PatientScreen(demo().copy(page = Page.Scanner), PhoneTools(notifications = true)) {}
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun PerfilPreview() {
    PatientScreen(demo().copy(page = Page.Profile), PhoneTools(notifications = true)) {}
}
