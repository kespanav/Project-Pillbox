package com.projectpillbox.app.feature.patient.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.feature.profile.presentation.MyProfileLink
import com.projectpillbox.app.feature.admin.presentation.Coral
import com.projectpillbox.app.feature.admin.presentation.DividerTint
import com.projectpillbox.app.feature.admin.presentation.Glyph
import com.projectpillbox.app.feature.admin.presentation.IconDisc
import com.projectpillbox.app.feature.admin.presentation.Mint
import com.projectpillbox.app.feature.admin.presentation.Panel
import com.projectpillbox.app.feature.admin.presentation.PaletteOptions
import com.projectpillbox.app.feature.admin.presentation.ScreenTitle
import com.projectpillbox.app.feature.admin.presentation.SectionTitle
import com.projectpillbox.app.feature.admin.presentation.SoftWhite
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.*
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.profile.presentation.LocalAccountProfile
import com.projectpillbox.app.feature.profile.presentation.ProfileAvatar
import com.projectpillbox.app.core.preferences.BrandingRuntime
import java.time.*

@Composable
internal fun Cabinet(s: PatientState, send: Send) {
    var archive by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selected by remember(archive) { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var batchAction by remember { mutableStateOf("archive") }
    val items = s.box.medicines.filter { it.archived == archive && it.title.contains(query.trim(), true) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ScreenTitle("Mi botiquín", Modifier.weight(1f))
        IconButton(onClick = { send(PatientEvent.Edit()) }, modifier = Modifier.background(Teal, CircleShape)) {
            Glyph(R.drawable.ic_plus, OnAccent, 24, "Añadir medicamento")
        }
    }
    OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(),
        leadingIcon = { Glyph(R.drawable.ic_search, Slate) }, placeholder = { Text("Buscar medicamento", color = Slate) },
        singleLine = true, shape = RoundedCornerShape(19.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = SoftWhite, focusedContainerColor = AppSurfaceRaised,
            unfocusedBorderColor = if (IsDark) Color(0xFF343A42) else Color.White))
    Row(Modifier.fillMaxWidth().background(SoftWhite, CircleShape).padding(4.dp)) {
        listOf(false, true).forEach { archived ->
            val active = archive == archived
            val total = s.box.medicines.count { it.archived == archived }
            Text((if (archived) "Archivados" else "Activos") + " · $total",
                Modifier.weight(1f).clip(CircleShape).background(if (active) Teal else Color.Transparent)
                    .clickable { archive = archived; selected = emptySet() }.padding(vertical = 12.dp),
                color = if (active) OnAccent else Slate, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, fontSize = 14.sp)
        }
    }
    if (selected.isNotEmpty()) {
        Panel {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${selected.size} seleccionados", Modifier.weight(1f), color = Ink, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { selected = emptySet() }) { Text("Cancelar") }
                if (archive) {
                    TextButton(onClick = { batchAction = "restore"; confirmDelete = true }) { Text("Restaurar") }
                    TextButton(onClick = { batchAction = "delete"; confirmDelete = true }) {
                        Glyph(R.drawable.ic_trash, Coral, 18)
                        Text("Eliminar", color = Coral)
                    }
                } else TextButton(onClick = { batchAction = "archive"; confirmDelete = true }) {
                    Glyph(R.drawable.ic_archive, Coral, 18)
                    Text("Archivar", color = Coral)
                }
            }
        }
    } else if (items.isNotEmpty()) {
        Text("Mantén presionado un medicamento para seleccionar varios.", color = Slate, fontSize = 13.sp)
    }
    if (items.isEmpty()) {
        when {
            query.isNotBlank() -> EmptyBox("Sin resultados", "Prueba con otro nombre.")
            archive -> EmptyBox("Sin archivados", "Aquí podrás restaurar medicamentos que hayas archivado.")
            else -> EmptyBox("Tu botiquín está vacío", "Guarda tu primer medicamento y configura sus horarios.") {
                send(PatientEvent.Edit())
            }
        }
    } else {
        items.forEach { med ->
            val slots = s.box.slots(med.id)
            val isSelected = med.id in selected
            Panel(Modifier.combinedClickable(
                onClick = { if (selected.isNotEmpty()) selected = if (isSelected) selected - med.id else selected + med.id
                    else send(PatientEvent.Detail(med.id)) },
                onLongClick = { selected = selected + med.id },
            ).then(if (isSelected) Modifier.background(Mint, RoundedCornerShape(24.dp)) else Modifier)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selected.isNotEmpty()) {
                        Checkbox(checked = isSelected, onCheckedChange = { checked ->
                            selected = if (checked) selected + med.id else selected - med.id
                        })
                    }
                    Capsule(s.box.medicines.indexOf(med))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(med.title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        if (med.form.isNotBlank()) Text(med.form, color = Slate, fontSize = 14.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Glyph(R.drawable.ic_clock, Teal, 16)
                            Text(slots.joinToString("  ·  ") { it.time.clock() }.ifEmpty { "Sin horarios" },
                                Modifier.padding(start = 6.dp), color = Teal, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        }
                    }
                    Glyph(R.drawable.ic_next, Slate, 17)
                }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
            containerColor = AppSurface,
        title = { SectionTitle(when (batchAction) { "delete" -> "¿Eliminar permanentemente?"; "restore" -> "¿Restaurar seleccionados?"; else -> "¿Archivar seleccionados?" }) },
        text = { Text(when (batchAction) { "delete" -> "Se eliminarán ${selected.size} medicamentos y sus horarios. Esta acción no se puede deshacer."; "restore" -> "Se restaurarán ${selected.size} medicamentos y sus horarios guardados."; else -> "Se archivarán ${selected.size} medicamentos. Podrás restaurarlos desde Archivados; sus avisos se pausarán." }) },
        confirmButton = { TextButton(onClick = {
            val ids = selected
            confirmDelete = false
            selected = emptySet()
            send(if (batchAction == "delete") PatientEvent.DeleteArchivedMedicines(ids)
                else PatientEvent.ArchiveMedicines(ids))
        }) { Text(when (batchAction) { "delete" -> "Eliminar"; "restore" -> "Restaurar"; else -> "Archivar" }, color = if (batchAction == "restore") Teal else Coral) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
    OutlinedButton(onClick = { send(PatientEvent.Scan) }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Glyph(R.drawable.ic_scan)
        Text("Escanear envase", Modifier.padding(start = 9.dp))
    }
}

internal fun alertLabel(minutes: Int) = when (minutes) {
    0 -> "A la hora"
    60 -> "1 h antes"
    120 -> "2 h antes"
    else -> "$minutes min antes"
}

@Composable
internal fun MedicineDetail(s: PatientState, send: Send) {
    val med = s.selected ?: return
    var confirm by remember { mutableStateOf(false) }
    val slots = s.box.slots(med.id)
    Panel {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Capsule(s.box.medicines.indexOf(med))
            Column(Modifier.padding(start = 14.dp)) {
                SectionTitle(med.title)
                Text(if (med.archived) "Archivado" else med.form.ifBlank { "En mi botiquín" }, color = Slate)
            }
        }
    }
    if (med.archived) SectionTitle("Horarios guardados")
    else LabelRow("Horarios", "+ Añadir horario") { send(PatientEvent.Edit()) }
    slots.forEach { slot ->
        Panel {
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconDisc(R.drawable.ic_clock)
                    Text(slot.time.clock(), Modifier.weight(1f).padding(start = 10.dp), fontSize = 23.sp,
                        fontWeight = FontWeight.Bold, color = Ink)
                    if (!med.archived) TextButton(onClick = { send(PatientEvent.Edit(slot)) }) { Text("Editar") }
                }
                Text(slot.dose, color = Ink, fontWeight = FontWeight.Medium)
                Text(slot.days.weekLabel(), color = Teal)
                Text("Desde ${slot.start.label()}" + (slot.end?.let { " hasta ${it.label()}" } ?: "") +
                    " · ${slot.zone.id}", color = Slate, fontSize = 14.sp)
                HorizontalDivider(color = DividerTint)
                if (slot.soundAlarm && !med.archived) Text("Alarma con sonido a las ${slot.time.clock()}", color = Teal)
                Text(if (med.archived) "Avisos en pausa" else slot.reminders.sorted().joinToString(" · ", transform = ::alertLabel)
                    .ifEmpty { "Sin avisos" }, color = Slate, fontSize = 14.sp)
            }
        }
    }
    val action = if (med.archived) "Restaurar" else "Archivar"
    OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Glyph(R.drawable.ic_archive)
        Text("$action medicamento", Modifier.padding(start = 8.dp))
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { SectionTitle("$action ${med.title}") },
        text = { Text(if (med.archived) "Vuelven a activarse sus horarios y avisos guardados."
            else "Se ocultarán sus tomas pendientes y se pausarán los avisos. Conservarás los registros del historial.") },
            containerColor = AppSurface,
        confirmButton = { TextButton(onClick = { confirm = false; send(PatientEvent.Archive) }) { Text(action) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } })
}

@Composable
internal fun PatientAccount(s: PatientState, phone: PhoneTools, onPaletteChange: (String) -> Unit, send: Send) {
    val profile = LocalAccountProfile.current
    val name = profile.name ?: s.box.displayName
    var confirm by remember { mutableStateOf(false) }
    Panel {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileAvatar(name.ifBlank { s.email }, profile.photo, 72)
            if (name.isNotBlank()) SectionTitle(name)
            Text(s.email, color = Slate, fontSize = 14.sp)
            Text("Paciente", color = Teal, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
    MyProfileLink(enabled = !s.busy)
    Panel {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            SectionTitle("Colores de la aplicación")
            Text("Elige el color de botones, íconos y selecciones.", color = Slate, fontSize = 14.sp)
            PaletteOptions(BrandingRuntime.settings.paletteId, onPaletteChange)
        }
    }
    Panel {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionTitle("Recordatorios")
            Text("Zona horaria · ${s.box.zone.id}", color = Ink)
            Text(if (phone.notifications) "Notificaciones permitidas. Elige tus avisos en cada horario."
                else "Activa las notificaciones en este teléfono para recibir los avisos programados.", color = Slate)
            TextButton(onClick = phone.enable) {
                Glyph(R.drawable.ic_bell)
                Text(if (phone.notifications) "Ajustes de notificaciones" else "Activar notificaciones",
                    Modifier.padding(start = 8.dp))
            }
            if (!phone.exactAlarms) TextButton(onClick = phone.enableExactAlarms) {
                Text("Permitir alarmas exactas")
            }
        }
    }
    TextButton(onClick = { send(PatientEvent.Reload) }, modifier = Modifier.fillMaxWidth()) {
        Text("Actualizar mi pastillero")
    }
    TextButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
        Glyph(R.drawable.ic_logout, Coral)
        Text("Cerrar sesión", Modifier.padding(start = 8.dp), color = Coral)
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = AppSurface,
        title = { SectionTitle("¿Cerrar sesión?") },
        text = { Text("Los recordatorios se pausarán en este teléfono hasta que vuelvas a entrar.") },
        confirmButton = { TextButton(onClick = { confirm = false; send(PatientEvent.Exit) }) { Text("Cerrar sesión") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } })
}
