package com.projectpillbox.app.feature.patient.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.feature.admin.presentation.ActionButton
import com.projectpillbox.app.feature.admin.presentation.AdminField
import com.projectpillbox.app.feature.admin.presentation.Coral
import com.projectpillbox.app.feature.admin.presentation.DividerTint
import com.projectpillbox.app.feature.admin.presentation.Glyph
import com.projectpillbox.app.feature.admin.presentation.Mint
import com.projectpillbox.app.feature.admin.presentation.Panel
import com.projectpillbox.app.feature.admin.presentation.SectionTitle
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.*
import com.projectpillbox.app.R
import java.time.*
import java.time.format.TextStyle

@Composable
private fun Block(title: String, content: @Composable ColumnScope.() -> Unit) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            SectionTitle(title)
            content()
        }
    }
}

@Composable
internal fun PlanForm(s: PatientState, phone: PhoneTools, send: Send) {
    val ctx = LocalContext.current
    var draft by remember(s.plan) { mutableStateOf(requireNotNull(s.plan)) }
    var validate by remember { mutableStateOf(false) }
    Block("Medicamento") {
        if (draft.medicineId != null) Text("El nombre y la presentación se aplican a todos sus horarios.",
            color = Slate, fontSize = 14.sp)
        AdminField("Nombre", draft.name, { draft = draft.copy(name = it) }, "Como figura en el envase")
        AdminField("Concentración (opcional)", draft.strength, { draft = draft.copy(strength = it) })
        AdminField("Presentación (opcional)", draft.form, { draft = draft.copy(form = it) }, "Tableta, cápsula, solución…")
        AdminField("Dosis prescrita", draft.dose, { draft = draft.copy(dose = it) }, "Según tu receta")
    }
    Block("Horario de tomas") {
        Text("Zona horaria · ${draft.zone.id}", color = Slate, fontSize = 13.sp)
        draft.times.sorted().forEach { time ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    pickTime(ctx, time) { chosen ->
                        draft = draft.copy(times = draft.times.toMutableList().apply { set(indexOf(time), chosen) })
                    }
                }, modifier = Modifier.weight(1f)) {
                    Glyph(R.drawable.ic_clock)
                    Text(time.clock(), Modifier.padding(horizontal = 12.dp), color = Ink,
                        fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Glyph(R.drawable.ic_edit, size = 16)
                }
                if (draft.scheduleId == null) IconButton(onClick = {
                    draft = draft.copy(times = draft.times - time)
                }) { Glyph(R.drawable.ic_close, Slate, description = "Quitar ${time.clock()}") }
            }
        }
        if (draft.scheduleId == null) OutlinedButton(onClick = {
            pickTime(ctx, LocalTime.of(8, 0)) { draft = draft.copy(times = draft.times + it) }
        }, modifier = Modifier.fillMaxWidth()) { Text("+ Añadir hora") }
        LabelRow("Días", "Todos los días") { draft = draft.copy(days = allDays) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            dayLetters.forEachIndexed { index, letter ->
                val day = index + 1
                val active = day in draft.days
                Box(Modifier.weight(1f).height(45.dp).clip(CircleShape).background(if (active) Teal else Mint)
                    .toggleable(value = active, role = Role.Checkbox) { selected ->
                        draft = draft.copy(days = if (selected) draft.days + day else draft.days - day)
                    }.semantics { contentDescription = DayOfWeek.of(day).getDisplayName(TextStyle.FULL, spanish) },
                    contentAlignment = Alignment.Center) {
                    Text(letter, color = if (active) OnAccent else Ink, fontWeight = FontWeight.Bold)
                }
            }
        }
        HorizontalDivider(color = DividerTint)
        LabelRow("Desde", draft.start.label()) {
            pickDate(ctx, draft.start) { draft = draft.copy(start = it) }
        }
        LabelRow("Hasta", draft.end?.label() ?: "Sin fecha final") {
            pickDate(ctx, draft.end ?: draft.start) { draft = draft.copy(end = it) }
        }
        if (draft.end != null) TextButton(onClick = { draft = draft.copy(end = null) }) { Text("Quitar fecha final") }
    }
    Block("Recordatorios") {
        Text("Elige cuándo quieres recibir las notificaciones de este horario.",
            color = Slate, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (setOf(0, 15, 30, 60, 120) + draft.reminders).sorted().forEach { minutes ->
                val active = minutes in draft.reminders
                FilterChip(active, onClick = {
                    if (!active && !phone.notifications && draft.reminders.isEmpty()) phone.enable()
                    draft = draft.copy(reminders = if (active) draft.reminders - minutes else draft.reminders + minutes)
                }, label = { Text(alertLabel(minutes)) }, colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Mint, selectedLabelColor = Teal),
                    leadingIcon = if (active) ({ Glyph(R.drawable.ic_check, size = 15) }) else null)
            }
        }
        if (!phone.notifications && draft.reminders.isNotEmpty()) {
            Text("Los avisos están desactivados en este teléfono.", color = Coral)
            TextButton(onClick = phone.enable) { Text("Activar notificaciones") }
        }
    }
    Block("Alarma de toma") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Alarma con sonido", color = Ink, fontWeight = FontWeight.SemiBold)
                Text("Usa el tono de alarma del teléfono a la hora de la toma.", color = Slate, fontSize = 14.sp)
            }
            Switch(checked = draft.soundAlarm == true, onCheckedChange = { on ->
                draft = draft.copy(soundAlarm = if (on) true else s.plan?.soundAlarm?.let { false })
            })
        }
        if (draft.soundAlarm == true && !phone.soundAlarms) {
            Text("El sonido de alarmas está desactivado en este teléfono.", color = Coral)
            TextButton(onClick = if (phone.notifications) phone.soundSettings else phone.enable) {
                Text("Activar avisos de alarma")
            }
        }
    }
    if ((draft.soundAlarm == true || draft.reminders.isNotEmpty()) && !phone.exactAlarms) {
        Text("Activa las alarmas exactas de Android para que los avisos lleguen a la hora elegida.", color = Slate)
        TextButton(onClick = phone.enableExactAlarms) { Text("Permitir alarmas exactas") }
    }
    val error = draft.validate(s.box)
    if (validate && error != null) Text(error, color = Coral, fontWeight = FontWeight.SemiBold)
    ActionButton(if (draft.medicineId == null) "Guardar medicamento" else "Guardar horario", !s.busy) {
        validate = true
        if (error == null) send(PatientEvent.Save(draft))
    }
}
