package com.projectpillbox.app.feature.patient.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.feature.admin.presentation.ActionButton
import com.projectpillbox.app.feature.admin.presentation.Coral
import com.projectpillbox.app.feature.admin.presentation.Glyph
import com.projectpillbox.app.feature.admin.presentation.Message
import com.projectpillbox.app.feature.admin.presentation.Mint
import com.projectpillbox.app.feature.admin.presentation.Panel
import com.projectpillbox.app.feature.admin.presentation.SectionTitle
import com.projectpillbox.app.feature.admin.presentation.SoftWhite
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.*
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.profile.presentation.LocalAccountProfile
import com.projectpillbox.app.feature.profile.presentation.ProfileAvatar
import java.time.*

internal data class PhoneTools(
    val assistant: com.projectpillbox.app.feature.assistant.AssistantSession? = null,
    val memory: MemoryGameSession? = null,
    val followUp: FollowUpSession? = null,
    val notifications: Boolean = false,
    val enable: () -> Unit = {},
    val camera: () -> Unit = {},
    val gallery: () -> Unit = {},
    val readout: String = "",
    val scanning: Boolean = false,
    val scanError: String? = null,
    val listen: () -> Unit = {},
    val speech: String = "",
    val speechError: String? = null,
    val exactAlarms: Boolean = false,
    val soundAlarms: Boolean = false,
    val enableExactAlarms: () -> Unit = {},
    val soundSettings: () -> Unit = {},
    val onPaletteChange: (String) -> Unit = {},
    val toggleDarkMode: () -> Unit = {},
)

@Composable
internal fun PatientScreen(state: PatientState, phone: PhoneTools = PhoneTools(), send: Send) {
    MaterialTheme(colorScheme = pillboxColorScheme(Coral)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            GlassBackdrop(Modifier.matchParentSize())
            Column(Modifier.widthIn(max = 590.dp).fillMaxSize().safeDrawingPadding().imePadding()
                .padding(horizontal = 18.dp)) {
                if (!state.ready) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        PillIllustration(Modifier.size(188.dp, 138.dp))
                        if (state.busy || state.error == null) {
                            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                            Text("Abriendo tu pastillero…", Modifier.padding(16.dp), color = Slate)
                        } else {
                            Text(state.error, color = Ink, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(20.dp))
                            ActionButton("Volver a cargar") { send(PatientEvent.Reload) }
                            TextButton(onClick = { send(PatientEvent.Exit) }) { Text("Cerrar sesión") }
                        }
                    }
                } else {
                    PatientContent(state, phone, send)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PatientContent(s: PatientState, phone: PhoneTools, send: Send) {
    val main = s.page == Page.Main
    BackHandler(!main || s.section != Section.Today || s.focused != null) { send(PatientEvent.Back) }
    Row(Modifier.fillMaxWidth().heightIn(min = 61.dp), verticalAlignment = Alignment.CenterVertically) {
        if (main) {
            PillboxBrand(Modifier.weight(1f), textSize = 23)
            IconButton(onClick = { send(PatientEvent.Scan) }) {
                Glyph(R.drawable.ic_scan, Ink, 24, "Escanear envase")
            }
            IconButton(onClick = phone.toggleDarkMode, modifier = Modifier.semantics {
                contentDescription = if (IsDark) "Cambiar a modo claro" else "Cambiar a modo oscuro"
            }) {
                Glyph(if (IsDark) R.drawable.ic_sun else R.drawable.ic_moon, Teal, 21,
                    if (IsDark) "Modo claro" else "Modo oscuro")
            }
            IconButton(onClick = { send(PatientEvent.Account) }, modifier = Modifier.semantics {
                contentDescription = "Mi cuenta"
            }) {
                val account = LocalAccountProfile.current
                ProfileAvatar((account.name ?: s.box.displayName).ifBlank { s.email }, account.photo, 40)
            }
        } else {
            IconButton(onClick = { send(PatientEvent.Back) }, enabled = !s.busy,
                modifier = Modifier.background(SoftWhite, CircleShape)) {
                Glyph(R.drawable.ic_back, Ink, description = "Volver")
            }
            Spacer(Modifier.width(12.dp))
            SectionTitle(when (s.page) {
                Page.Form -> when {
                    s.plan?.scheduleId != null -> "Editar horario"
                    s.plan?.medicineId != null -> "Añadir horario"
                    else -> "Nuevo medicamento"
                }
                Page.Profile -> "Mi cuenta"
                Page.Scanner -> "Escanear envase"
                Page.Detail -> "Mi medicamento"
                Page.Diary -> "Diario de síntomas"
                Page.Caregiver -> "Cuidador"
                Page.Main -> ""
            })
        }
    }
    Box(Modifier.fillMaxWidth().height(3.dp)) {
        if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    key(s.page, s.section, s.selectedId) {
        val scroll = rememberScrollState()
        LaunchedEffect(phone.assistant?.lines?.size, phone.assistant?.busy) {
            if (s.section == Section.Assistant && s.page == Page.Main && (phone.assistant?.lines?.isNotEmpty() == true)) scroll.animateScrollTo(scroll.maxValue)
        }
        LaunchedEffect(s.message, s.error) {
            if (s.message != null || s.error != null) scroll.scrollTo(0)
        }
        LaunchedEffect(phone.memory?.phase) {
            if (s.page == Page.Main && s.section == Section.Memory &&
                (phone.memory?.phase == MemoryPhase.Preview || phone.memory?.phase == MemoryPhase.Finished)) {
                scroll.scrollTo(0)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            s.message?.let { Message(it, false) { send(PatientEvent.Dismiss) } }
            s.error?.let { Message(it, true) { send(PatientEvent.Dismiss) } }
            when (s.page) {
                Page.Main -> when (s.section) {
                    Section.Today -> Agenda(s, send)
                    Section.Cabinet -> Cabinet(s, send)
                    Section.History -> History(s, send)
                    Section.Assistant -> Assistant(s, phone, send)
                    Section.Memory -> MemoryGameScreen(phone.memory)
                }
                Page.Profile -> PatientAccount(s, phone, phone.onPaletteChange, send)
                Page.Scanner -> Scanner(s, phone, send)
                Page.Form -> PlanForm(s, phone, send)
                Page.Detail -> MedicineDetail(s, send)
                Page.Diary -> DiaryScreen(s, phone.followUp)
                Page.Caregiver -> CaregiverScreen(s, phone.followUp)
            }
        }
    }
    if (main) Nav(s.section, send)
    s.focused?.let { DoseDialog(s, it, send) }
    s.symptomPrompt?.let { dose ->
        phone.followUp?.let { session ->
            SymptomDialog(session, dose) { send(PatientEvent.DismissSymptom) }
        }
    }
}

@Composable
private fun Nav(section: Section, send: Send) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)
        .background(AppSurface.copy(if (IsDark) .96f else .92f), RoundedCornerShape(26.dp))
        .border(1.dp, if (IsDark) Color(0xFF2B3037) else Color.White, RoundedCornerShape(26.dp))
        .selectableGroup().padding(5.dp)) {
        Section.entries.forEach { tab ->
            val selected = tab == section
            val (icon, title) = when (tab) {
                Section.Today -> R.drawable.ic_home to "Hoy"
                Section.Cabinet -> R.drawable.ic_box to "Botiquín"
                Section.History -> R.drawable.ic_history to "Historial"
                Section.Assistant -> R.drawable.ic_spark to "Asistente"
                Section.Memory -> R.drawable.ic_memory to "Memoria"
            }
            val tint = if (selected) Teal else Slate
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                .background(if (selected) Mint else Color.Transparent)
                .selectable(selected, role = Role.Tab) { send(PatientEvent.Go(tab)) }
                .padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Glyph(icon, tint, 21)
                Spacer(Modifier.height(4.dp))
                Text(title, color = tint, fontSize = 11.sp, letterSpacing = (-.25).sp,
                    maxLines = 1,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun EmptyBox(title: String, info: String, onAdd: (() -> Unit)? = null) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PillIllustration(Modifier.fillMaxWidth().height(112.dp))
            SectionTitle(title)
            Text(info, Modifier.padding(vertical = 10.dp), color = Slate, fontSize = 14.sp,
                textAlign = TextAlign.Center, lineHeight = 20.sp)
            if (onAdd != null) ActionButton("Añadir medicamento", onClick = onAdd)
        }
    }
}

@Composable
internal fun LabelRow(title: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(title)
        TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(action, fontWeight = FontWeight.SemiBold)
        }
    }
}

