package com.projectpillbox.app.feature.patient.presentation

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.feature.admin.presentation.*
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.*
import com.projectpillbox.app.core.preferences.BrandingRuntime
import com.projectpillbox.app.feature.profile.presentation.LocalAccountProfile
import kotlinx.coroutines.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal fun Instant.reportDate(zone: ZoneId): String =
    atZone(zone).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))

@Composable
internal fun SymptomDialog(session: FollowUpSession, dose: Dose?, close: () -> Unit) {
    val id = remember { UUID.randomUUID().toString() }
    var choices by remember { mutableStateOf(setOf<String>()) }
    var severity by remember { mutableIntStateOf(3) }
    var notes by remember { mutableStateOf("") }
    val none = noSymptoms in choices
    val symptomScroll = rememberScrollState()
    val scrollbarColor = Teal
    AlertDialog(onDismissRequest = { if (!session.diaryBusy) close() }, containerColor = AppSurface,
        title = { SectionTitle("¿Cómo te has sentido?") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                dose?.let { Text("Toma registrada: ${it.title}", color = Slate) }
                Text("Selecciona lo que has experimentado. No significa que el medicamento sea la causa.", color = Ink)
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 184.dp)
                        .drawWithContent {
                            drawContent()
                            val max = symptomScroll.maxValue
                            if (max in 1 until Int.MAX_VALUE) {
                                val width = 4.dp.toPx()
                                val thumb = (size.height * size.height / (size.height + max))
                                    .coerceIn(minOf(24.dp.toPx(), size.height), size.height)
                                val x = size.width - width
                                drawRoundRect(scrollbarColor.copy(alpha = .15f),
                                    topLeft = Offset(x, 0f), size = Size(width, size.height),
                                    cornerRadius = CornerRadius(width / 2))
                                drawRoundRect(scrollbarColor.copy(alpha = .75f),
                                    topLeft = Offset(x, (size.height - thumb) * symptomScroll.value / max),
                                    size = Size(width, thumb), cornerRadius = CornerRadius(width / 2))
                            }
                        }
                        .verticalScroll(symptomScroll)
                        .padding(end = 10.dp)
                ) {
                    symptomChoices.forEach { choice ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = choice in choices, onCheckedChange = { checked ->
                                choices = when {
                                    !checked -> choices - choice
                                    choice == noSymptoms -> setOf(choice)
                                    else -> choices - noSymptoms + choice
                                }
                            }, enabled = !session.diaryBusy)
                            Text(choice, color = Ink)
                        }
                    }
                }
                if (choices.isNotEmpty() && !none) {
                    Text("Intensidad: $severity de 10", color = Ink)
                    Slider(value = severity.toFloat(), onValueChange = { severity = it.toInt() },
                        valueRange = 1f..10f, steps = 8, enabled = !session.diaryBusy)
                }
                if (choices.any { it in emergencySymptoms } || (!none && severity >= 8 && choices.isNotEmpty())) {
                    Text("Si tienes dificultad para respirar, hinchazón de labios o lengua u otros síntomas graves, busca atención de emergencia de inmediato. No esperes una respuesta de la aplicación.",
                        color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(notes, { notes = it.take(1000) }, label = { Text("Observaciones (opcional)") },
                    modifier = Modifier.fillMaxWidth(), enabled = !session.diaryBusy, minLines = 1, maxLines = 3)
                session.diaryError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = choices.isNotEmpty() && !session.diaryBusy, onClick = {
                session.save(id, dose, choices, if (none) 0 else severity, notes, close)
            }) { Text(if (session.diaryBusy) "Guardando…" else "Guardar") }
        },
        dismissButton = { TextButton(onClick = close, enabled = !session.diaryBusy) { Text("Ahora no") } })
}

@Composable
internal fun DiaryScreen(s: PatientState, session: FollowUpSession?) {
    if (session == null) return
    val ctx = LocalContext.current
    val generatedBy = LocalAccountProfile.current.name?.takeIf { it.isNotBlank() }
        ?: s.box.displayName.ifBlank { s.email }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<SymptomEntry?>(null) }
    var days by remember { mutableIntStateOf(7) }
    var exporting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(session) { session.loadDiary() }
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Mi bienestar")
            Text("Registra cómo te sientes y comparte un resumen con quien tú decidas.", color = Slate)
            ActionButton("Registrar síntomas", enabled = !session.diaryBusy) { editing = true }
            Text("Periodo del reporte", color = Ink, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 30).forEach { n -> FilterChip(days == n, { days = n }, { Text("$n días") }) }
            }
            Text("El PDF contiene información privada de salud. Compártelo solo con personas de confianza.", color = Slate, fontSize = 12.sp)
            ActionButton(if (exporting) "Generando PDF…" else "Generar PDF y compartir",
                enabled = session.loaded && !session.diaryBusy && !exporting) {
                exporting = true; error = null
                scope.launch {
                    try {
                        val entries = session.entries
                        val period = days
                        val branding = BrandingRuntime.settings
                        val uri = withContext(Dispatchers.IO) {
                            createFollowUpPdf(ctx, s, entries, period, branding, generatedBy)
                        }
                        val intent = Intent(Intent.ACTION_SEND).setType("application/pdf")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .apply { clipData = ClipData.newRawUri("Reporte de salud", uri) }
                        ctx.startActivity(Intent.createChooser(intent, "Compartir reporte PDF"))
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "No se pudo generar o compartir el PDF." }
                    finally { exporting = false }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    LabelRow("Registros de síntomas", "Actualizar") { session.loadDiary() }
    session.diaryError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (session.diaryBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (session.loaded && session.entries.isEmpty()) Text("Aún no hay registros.", color = Slate)
    session.entries.forEach { entry ->
        Panel {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.at.reportDate(s.box.zone), color = Teal, fontWeight = FontWeight.SemiBold)
                Text(entry.symptoms.joinToString(" · "), color = Ink, fontWeight = FontWeight.Bold)
                entry.medicine.takeIf { it.isNotBlank() }?.let { Text("Toma asociada: $it", color = Slate) }
                if (entry.intensity > 0) Text("Intensidad: ${entry.intensity}/10", color = Slate)
                if (entry.notes.isNotBlank()) Text(entry.notes, color = Ink)
                TextButton(onClick = { remove = entry }, enabled = !session.diaryBusy) { Text("Eliminar registro") }
            }
        }
    }
    if (editing) SymptomDialog(session, null) { editing = false }
    remove?.let { entry ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("¿Eliminar registro?") },
            text = { Text("Este registro de síntomas se eliminará de tu diario.") },
            confirmButton = { TextButton(onClick = { session.delete(entry.id); remove = null }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Cancelar") } })
    }
}

@Composable
internal fun CaregiverScreen(s: PatientState, session: FollowUpSession?) {
    if (session == null) return
    val ctx = LocalContext.current
    var code by remember { mutableStateOf("") }
    var unlink by remember { mutableStateOf<CareLink?>(null) }
    LaunchedEffect(session) {
        while (isActive) { session.refreshCare(); delay(30_000) }
    }
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Vincular a mi cuidador")
            Text("Invita a otra cuenta de paciente. Podrá recibir avisos de tomas sin confirmar después de 30 minutos. No verá tus medicamentos ni síntomas.", color = Slate)
            ActionButton("Generar invitación", enabled = !session.careBusy) { session.createInvite() }
            session.invite?.let { invitation ->
                Text(invitation, color = Ink)
                Text("Código privado de un solo uso, válido 30 minutos.", color = Slate, fontSize = 12.sp)
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, invitation), "Compartir código privado"))
                }, modifier = Modifier.fillMaxWidth()) { Text("Compartir código") }
            }
            HorizontalDivider()
            SectionTitle("Soy cuidador")
            OutlinedTextField(code, { code = it.take(36) }, label = { Text("Código de invitación") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            ActionButton("Aceptar invitación", enabled = !session.careBusy && code.trim().length == 36) { session.accept(code) }
            Text("Los avisos dependen de Internet, permisos y sincronización de Android. No es un servicio de emergencias.", color = Slate, fontSize = 12.sp)
        }
    }
    LabelRow("Cuentas vinculadas", "Actualizar") { session.refreshCare() }
    session.careError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (session.careBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (session.links.isEmpty()) Text("Sin cuentas vinculadas.", color = Slate)
    session.links.forEach { link ->
        Panel {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(link.name, color = Ink, fontWeight = FontWeight.Bold)
                    Text(if (link.direction == "outgoing") "Mi cuidador" else "Paciente que acompaño", color = Slate)
                }
                TextButton(onClick = { unlink = link }) { Text("Desvincular") }
            }
        }
    }
    SectionTitle("Avisos de las últimas 24 horas")
    if (session.alerts.isEmpty()) Text("Sin avisos pendientes.", color = Slate)
    session.alerts.forEach { alert ->
        Panel {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(alert.name, color = Ink, fontWeight = FontWeight.Bold)
                Text(alert.at.reportDate(s.box.zone), color = Slate)
                Text(if (alert.state == "skipped") "Toma declarada omitida" else "Toma sin confirmar",
                    color = MaterialTheme.colorScheme.error)
            }
        }
    }
    unlink?.let { link ->
        AlertDialog(onDismissRequest = { unlink = null }, title = { Text("¿Desvincular cuenta?") },
            text = { Text("Se dejarán de compartir los avisos de esta vinculación.") },
            confirmButton = { TextButton(onClick = { session.revoke(link.id); unlink = null }) { Text("Desvincular") } },
            dismissButton = { TextButton(onClick = { unlink = null }) { Text("Cancelar") } })
    }
}
