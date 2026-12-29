package com.projectpillbox.app.feature.patient.presentation

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.app.Activity
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.text.Normalizer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.core.preferences.BrandingRuntime
import com.projectpillbox.app.feature.admin.presentation.ActionButton
import com.projectpillbox.app.feature.admin.presentation.Coral
import com.projectpillbox.app.feature.admin.presentation.DividerTint
import com.projectpillbox.app.feature.admin.presentation.Glyph
import com.projectpillbox.app.feature.admin.presentation.Mint
import com.projectpillbox.app.feature.admin.presentation.Panel
import com.projectpillbox.app.feature.admin.presentation.ScreenTitle
import com.projectpillbox.app.feature.admin.presentation.SectionTitle
import com.projectpillbox.app.feature.admin.presentation.SoftWhite
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.*
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.profile.presentation.LocalAccountProfile
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal fun pickDate(ctx: Context, date: LocalDate, selected: (LocalDate) -> Unit) {
    DatePickerDialog(ctx, { _, y, m, d -> selected(LocalDate.of(y, m + 1, d)) },
        date.year, date.monthValue - 1, date.dayOfMonth).show()
}

internal fun pickTime(ctx: Context, time: LocalTime, selected: (LocalTime) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> selected(LocalTime.of(h, m)) }, time.hour, time.minute, true).show()
}

private fun LocalDate.longDate() = format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", spanish))
    .replaceFirstChar { it.uppercase(spanish) }

@Composable
internal fun Agenda(s: PatientState, send: Send) {
    val ctx = LocalContext.current
    val doses = s.box.day(s.date)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val name = LocalAccountProfile.current.name?.substringBefore(' ') ?: s.name
            ScreenTitle(if (name.isBlank()) "Mi agenda" else "Hola, $name")
            Text(s.date.longDate(), color = Slate, fontSize = 15.sp)
        }
        IconButton(onClick = { pickDate(ctx, s.date) { send(PatientEvent.Date(it)) } },
            modifier = Modifier.background(SoftWhite, CircleShape)) {
            Glyph(R.drawable.ic_calendar, Teal, 23, "Elegir fecha")
        }
    }
    Row(Modifier.fillMaxWidth().background(SoftWhite, RoundedCornerShape(22.dp))
        .border(1.dp, if (IsDark) Color(0xFF2B3037) else Color.White, RoundedCornerShape(22.dp)).padding(5.dp)) {
        val monday = s.date.minusDays(s.date.dayOfWeek.value - 1L)
        dayLetters.forEachIndexed { i, label ->
            val date = monday.plusDays(i.toLong())
            val selected = date == s.date
            Column(Modifier.weight(1f).clip(RoundedCornerShape(17.dp))
                .background(if (selected) Teal else Color.Transparent)
                .clickable { send(PatientEvent.Date(date)) }.semantics { contentDescription = date.longDate() }
                .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = if (selected) OnAccent else Slate, fontSize = 12.sp)
                Text("${date.dayOfMonth}", color = if (selected) OnAccent else Ink,
                    fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.size(4.dp).background(when {
                    s.today != date -> Color.Transparent
                    selected -> OnAccent
                    else -> Teal
                }, CircleShape))
            }
        }
    }
    if (doses.isEmpty() && s.box.active.isEmpty()) {
        EmptyBox("Tu primer medicamento", "Añade el nombre, la dosis prescrita y el horario para ver aquí tus tomas.") {
            send(PatientEvent.Edit())
        }
        return
    }
    ProgressCard(doses, s.date == s.today)
    LabelRow(if (s.date == s.today) "Tomas de hoy" else "Tomas del día", "+ Añadir") { send(PatientEvent.Edit()) }
    if (doses.isEmpty()) {
        Text("No hay tomas para este día.", color = Slate)
    } else DoseList(doses, s, send)
}

private val Ocean: Color get() = if (IsDark) Color(0xFF8BE4DA) else BrandingRuntime.settings.palette.primary

@Composable
private fun ProgressCard(items: List<Dose>, today: Boolean) {
    val count = items.count { it.status == DoseStatus.Taken }
    val pending = items.count { it.status == DoseStatus.Pending }
    val fraction = count.toFloat() / items.size.coerceAtLeast(1)
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(BrandingRuntime.settings.glassGradient))
        .border(1.dp, if (IsDark) Color(0xFF2B3737) else Color.White, shape)) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(.14f), size.height * .94f, Offset(size.width * .96f, size.height))
            drawCircle(Color.White.copy(.25f), size.height * .80f, Offset(size.width * .59f, -size.height * .43f))
            drawCircle(Color.White.copy(.30f), size.height * .13f, Offset(size.width * .58f, size.height * .78f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (today) "Progreso de hoy" else "Progreso del día", color = Ocean,
                    fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("$count de ${items.size} tomas", color = Ink, fontWeight = FontWeight.Bold,
                    letterSpacing = (-.9).sp, fontSize = 24.sp, lineHeight = 27.sp)
                Text(when (pending) {
                    0 -> "Sin pendientes"
                    1 -> "1 pendiente"
                    else -> "$pending pendientes"
                }, color = Ocean, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(if (IsDark) AppSurfaceRaised else Color.White.copy(.58f), CircleShape).padding(11.dp, 5.dp))
            }
            Box(Modifier.size(87.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                    val ring = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(Color.White.copy(.78f), style = ring)
                    drawArc(Teal, -90f, fraction * 360f, false, style = ring)
                }
                Text("${(fraction * 100).roundToInt()}%", color = Ocean, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun History(s: PatientState, send: Send) {
    val ctx = LocalContext.current
    ScreenTitle("Mi historial")
    Panel {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Diario de síntomas y reporte PDF") { send(PatientEvent.Diary) }
            OutlinedButton(onClick = { send(PatientEvent.Caregiver) }, modifier = Modifier.fillMaxWidth()) {
                Text("Seguimiento del cuidador")
            }
        }
    }
    val doses = s.box.day(s.date)
    Panel {
        Row(Modifier.fillMaxWidth().padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { send(PatientEvent.Date(s.date.minusDays(1))) }) {
                Glyph(R.drawable.ic_prev, Ink, description = "Día anterior")
            }
            TextButton(modifier = Modifier.weight(1f), onClick = {
                pickDate(ctx, s.date) { send(PatientEvent.Date(it)) }
            }) {
                Glyph(R.drawable.ic_calendar)
                Text(s.date.label(), Modifier.padding(start = 8.dp), color = Ink, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { send(PatientEvent.Date(s.date.plusDays(1))) }) {
                Glyph(R.drawable.ic_next, Ink, description = "Día siguiente")
            }
        }
        HorizontalDivider(color = DividerTint)
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            listOf(DoseStatus.Taken, DoseStatus.Pending, DoseStatus.Skipped).forEach { status ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${doses.count { it.status == status }}", color = status.tint,
                        fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text(if (status == DoseStatus.Taken) "Confirmadas" else "${status.label}s", color = Slate, fontSize = 13.sp)
                }
            }
        }
    }
    LabelRow("Registro diario", if (s.date == s.today) "Actualizar" else "Volver a hoy") {
        send(if (s.date == s.today) PatientEvent.Reload else PatientEvent.Date(s.today))
    }
    if (doses.isEmpty()) EmptyBox("Sin tomas", "Elige otro día para consultar tus registros.")
    else DoseList(doses, s, send)
}

private val DoseStatus.tint get() = when (this) {
    DoseStatus.Taken -> if (IsDark) Color(0xFF85DCA1) else Color(0xFF14763C)
    DoseStatus.Pending -> if (IsDark) Color(0xFFFFCF72) else Color(0xFF975A12)
    DoseStatus.Skipped -> if (IsDark) Color(0xFFFF9C9C) else Color(0xFFB32635)
}

@Composable
internal fun Capsule(index: Int) {
    val (base, color) = when (index.mod(3)) {
        0 -> Mint to Color(0xFF10B6A4)
        1 -> Color(0xFFEBE8FF) to Color(0xFF8976DF)
        else -> Color(0xFFFFEFDF) to Color(0xFFF19753)
    }
    Box(Modifier.size(47.dp).background(base, CircleShape), contentAlignment = Alignment.Center) {
        Row(Modifier.rotate(-48f).size(29.dp, 14.dp).clip(CircleShape)
        .background(Brush.verticalGradient(if (IsDark) listOf(AppSurface, AppSurface, color.copy(.12f))
            else listOf(Color.White, Color.White, color.copy(.25f))))
            .border(.8.dp, color.copy(.46f), CircleShape)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(.5f)
                .background(Brush.verticalGradient(listOf(color, color.copy(.62f), color))))
        }
    }
}

@Composable
private fun DoseList(doses: List<Dose>, s: PatientState, send: Send) {
    Panel {
        doses.forEachIndexed { index, d ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = DividerTint)
            Row(Modifier.fillMaxWidth().clickable { send(PatientEvent.Focus(d)) }
                .padding(horizontal = 14.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Capsule(s.box.medicines.indexOfFirst { it.id == s.box.schedules.find { it.id == d.scheduleId }?.medicineId })
                Column(Modifier.padding(horizontal = 11.dp).weight(1f)) {
                    Text(d.title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(d.dose, fontSize = 13.sp, color = Slate)
                    if (s.section == Section.History) d.takenAt?.let {
                        Text("Registrada a las ${it.atZone(s.box.zone).toLocalTime().clock()}", color = Teal, fontSize = 12.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(d.at.atZone(s.box.zone).toLocalTime().clock(), color = Ink,
                        fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    val tint = if (d.status == DoseStatus.Pending && d.at.plusSeconds(1800) <= s.now) DoseStatus.Skipped.tint else d.status.tint
                    Text(d.confirmationLabel(s.now), color = tint, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.background(tint.copy(.09f), CircleShape).padding(9.dp, 3.dp))
                }
            }
        }
    }
}

@Composable
internal fun DoseDialog(s: PatientState, dose: Dose, send: Send) {
    val ctx = LocalContext.current
    val due = dose.at.atZone(s.box.zone)
    val day = due.toLocalDate()
    val dismiss = { send(PatientEvent.Focus(null)) }
    var time by remember(dose) { mutableStateOf<LocalTime?>(null) }
    val actual = time?.let { day.atTime(it).atZone(s.box.zone).toInstant() }
    val future = day > s.today
    val pending = dose.status == DoseStatus.Pending
    var voice by remember(dose) { mutableStateOf<String?>(null) }
    var proposed by remember(dose) { mutableStateOf<DoseStatus?>(null) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            val normalized = Normalizer.normalize(heard.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}"), "").replace(Regex("[^a-z ]"), "").trim()
            proposed = null
            voice = when (normalized) {
                "si", "si la tome", "ya la tome", "si ya la tome", "si tome mi medicamento" -> {
                    proposed = DoseStatus.Taken
                    "Entendí que sí. Revisa y confirma tu respuesta."
                }
                "no la tome", "no tome mi medicamento", "omitir" -> {
                    proposed = DoseStatus.Skipped
                    "Entendí que no la tomaste. Confirma solo si deseas registrarla como omitida."
                }
                "no", "no he tomado", "no he tomado mi medicamento" -> "Entendí que no. Puedes dejarla pendiente o marcarla como omitida."
                else -> "No entendí la respuesta. Usa los botones para registrar la toma."
            }
        }
    }
    AlertDialog(onDismissRequest = dismiss, containerColor = AppSurface, title = { SectionTitle(dose.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(dose.dose, color = Ink, fontWeight = FontWeight.Bold)
                Text("${day.label()} · ${due.toLocalTime().clock()} · ${dose.status.label}", color = Slate)
                dose.takenAt?.let { Text("Hora de toma registrada · ${it.atZone(s.box.zone).toLocalTime().clock()}", color = Teal) }
                if (future) Text("Podrás registrarla el día programado.", color = Slate)
                else if (pending) {
                    SectionTitle("¿Ya tomaste tu medicamento?")
                    Text("Tu respuesta es una declaración personal, no una verificación de la ingesta.", color = Slate)
                    OutlinedButton(onClick = {
                        proposed = null
                        voice = null
                        runCatching {
                            speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es")
                                .putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Ya tomaste tu medicamento?"))
                        }.onFailure { voice = "El dictado no está disponible. Usa los botones." }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Responder por voz") }
                    voice?.let { Text(it, color = Ink) }
                    Text("Confirma solo si ya realizaste esta toma.", color = Ink)
                    OutlinedButton(onClick = { pickTime(ctx, time ?: due.toLocalTime()) { time = it } }) {
                        Text(time?.clock() ?: if (day == s.today) "Cambiar hora de toma" else "Elegir hora de toma")
                    }
                    proposed?.let { answer ->
                        OutlinedButton(
                            enabled = !s.busy && (answer != DoseStatus.Taken || actual != null || day == s.today),
                            onClick = { send(PatientEvent.Record(answer,
                                if (answer == DoseStatus.Taken) actual ?: Instant.now() else null)) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (answer == DoseStatus.Taken) "Confirmar respuesta: tomada" else "Confirmar respuesta: omitida") }
                    }
                    ActionButton(if (time == null && day == s.today) "Tomada ahora" else "Registrar como tomada",
                        enabled = !s.busy && (actual != null || day == s.today)) {
                        send(PatientEvent.Record(DoseStatus.Taken, actual ?: Instant.now()))
                    }
                    TextButton(onClick = { send(PatientEvent.Record(DoseStatus.Skipped)) },
                        enabled = !s.busy, modifier = Modifier.fillMaxWidth()) { Text("Marcar como omitida", color = Coral) }
                } else {
                    OutlinedButton(onClick = { send(PatientEvent.Record(DoseStatus.Pending)) }, enabled = !s.busy) {
                        Text("Volver a pendiente")
                    }
                }
                s.error?.let { Text(it, color = Coral) }
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("Cerrar") } })
}
