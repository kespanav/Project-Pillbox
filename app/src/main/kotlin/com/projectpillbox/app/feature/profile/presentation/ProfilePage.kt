package com.projectpillbox.app.feature.profile.presentation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.admin.presentation.*
import com.projectpillbox.app.feature.auth.presentation.GlassBackdrop
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import com.projectpillbox.app.feature.auth.presentation.IsDark
import com.projectpillbox.app.feature.auth.presentation.AppBackground
import com.projectpillbox.app.feature.auth.presentation.AppSurface
import com.projectpillbox.app.feature.auth.presentation.OnAccent
import com.projectpillbox.app.feature.auth.presentation.pillboxColorScheme
import com.projectpillbox.app.feature.profile.*
import android.app.DatePickerDialog
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ProfileEditorState(
    val saved: PersonalProfile? = null,
    val draft: PersonalInfo = saved?.info ?: PersonalInfo(),
    val avatar: ImageBitmap? = null,
    val change: PhotoChange = PhotoChange.Keep,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val conflict: Boolean = false,
) {
    val dirty get() = saved != null && (change != PhotoChange.Keep || saved.info != draft.normalized())
    val hasPhoto get() = change is PhotoChange.Replace || (saved?.avatarPath != null && change != PhotoChange.Remove)
}

internal sealed interface ProfileAction {
    data class Edit(val value: PersonalInfo) : ProfileAction
    data object Gallery : ProfileAction
    data object Camera : ProfileAction
    data object Remove : ProfileAction
    data object Save : ProfileAction
    data object Close : ProfileAction
    data object Reload : ProfileAction
    data object Dismiss : ProfileAction
}

@Composable
internal fun ProfilePage(
    state: ProfileEditorState,
    email: String,
    send: (ProfileAction) -> Unit,
) {
    val focus = LocalFocusManager.current
    val ctx = LocalContext.current
    var source by remember { mutableStateOf(false) }
    var genders by remember { mutableStateOf(false) }
    val draft = state.draft
    val enabled = !state.busy
    fun edit(value: PersonalInfo) = send(ProfileAction.Edit(value))
    MaterialTheme(colorScheme = pillboxColorScheme(Coral)) {
        Box(Modifier.fillMaxSize().background(AppBackground), contentAlignment = Alignment.TopCenter) {
            GlassBackdrop(Modifier.matchParentSize())
            Column(Modifier.widthIn(max = 590.dp).fillMaxSize().safeDrawingPadding().imePadding()
                .padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { send(ProfileAction.Close) }, enabled = enabled,
                        modifier = Modifier.background(SoftWhite, CircleShape)) {
                        Glyph(R.drawable.ic_back, Ink, 22, "Volver a mi cuenta")
                    }
                    Spacer(Modifier.width(14.dp))
                    ScreenTitle("Mi perfil")
                }
                Box(Modifier.height(3.dp)) {
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                val scroll = rememberScrollState()
                LaunchedEffect(state.error, state.message) {
                    if (state.error != null || state.message != null) scroll.scrollTo(0)
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)
                    .padding(top = 9.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    state.message?.let { Message(it, false) { send(ProfileAction.Dismiss) } }
                    state.error?.let { Message(it, true) { send(ProfileAction.Dismiss) } }
                    if (state.saved == null || state.conflict) {
                        if (enabled) ActionButton("Volver a cargar") { send(ProfileAction.Reload) }
                        else Text("Cargando tu perfil…", color = Slate)
                    }
                    if (state.saved != null) {
                        PhotoCard(state, email) { focus.clearFocus(); source = true }
                        Panel {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                                SectionTitle("Datos personales")
                                AdminField("Nombre", draft.firstName, { edit(draft.copy(firstName = it)) },
                                    "Tus nombres", enabled = enabled)
                                AdminField("Apellido", draft.lastName, { edit(draft.copy(lastName = it)) },
                                    "Tus apellidos", enabled = enabled)
                                ProfileChoice(R.drawable.ic_calendar, "Fecha de nacimiento",
                                    draft.birthDate?.format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy",
                                        Locale.forLanguageTag("es"))), "Elegir fecha", enabled,
                                    clear = { edit(draft.copy(birthDate = null)) }) {
                                    focus.clearFocus()
                                    val today = LocalDate.now(state.saved.zone)
                                    val initial = draft.birthDate ?: today.minusYears(25)
                                    DatePickerDialog(ctx, { _, y, m, d ->
                                        edit(draft.copy(birthDate = LocalDate.of(y, m + 1, d)))
                                    }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
                                        datePicker.maxDate = today.plusDays(1).atStartOfDay(ZoneId.systemDefault())
                                            .toInstant().toEpochMilli() - 1
                                    }.show()
                                }
                                HorizontalDivider(color = DividerTint)
                                ProfileChoice(R.drawable.ic_user, "Género", draft.gender?.label, "Elegir opción",
                                    enabled, clear = { edit(draft.copy(gender = null)) }) {
                                    focus.clearFocus()
                                    genders = true
                                }
                            }
                        }
                        ActionButton("Guardar cambios", enabled = enabled && state.dirty && !state.conflict) {
                            focus.clearFocus()
                            send(ProfileAction.Save)
                        }
                    }
                }
            }
        }
        if (source) AlertDialog(
            onDismissRequest = { source = false }, containerColor = AppSurface, title = { SectionTitle("Foto de perfil") },
            text = {
                Column {
                    SourceRow(R.drawable.ic_camera, "Tomar una foto") { source = false; send(ProfileAction.Camera) }
                    SourceRow(R.drawable.ic_user, "Elegir de la galería") { source = false; send(ProfileAction.Gallery) }
                    if (state.hasPhoto) SourceRow(R.drawable.ic_trash, "Quitar foto", Coral) {
                        source = false
                        send(ProfileAction.Remove)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { source = false }) { Text("Cancelar") } },
        )
        if (genders) AlertDialog(
            onDismissRequest = { genders = false }, containerColor = AppSurface, title = { SectionTitle("Género") },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    Gender.entries.forEach { option ->
                        val active = draft.gender == option
                        Row(Modifier.fillMaxWidth().selectable(selected = active, role = Role.RadioButton) {
                            genders = false
                            edit(draft.copy(gender = option))
                        }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = active, onClick = null)
                            Text(option.label, Modifier.padding(start = 14.dp), color = Ink)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { genders = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SourceRow(icon: Int, text: String, color: Color = Teal, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, color)
        Text(text, Modifier.padding(start = 14.dp), color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PhotoCard(s: ProfileEditorState, email: String, open: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(
        com.projectpillbox.app.core.preferences.BrandingRuntime.settings.glassGradient))
        .border(1.dp, if (IsDark) Color(0xFF29323A) else Color.White, shape)) {
        Canvas(Modifier.matchParentSize()) {
            val center = androidx.compose.ui.geometry.Offset(size.width * .5f, 64.dp.toPx())
            for (radius in listOf(67f, 95f, 132f)) drawCircle(Color.White.copy(.42f),
                radius.dp.toPx(), center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val label = if (s.hasPhoto) "Cambiar foto" else "Añadir foto"
            Box(Modifier.clickable(enabled = !s.busy, onClick = open)) {
                ProfileAvatar(s.draft.fullName.ifBlank { email }, s.avatar, 92)
                Box(Modifier.align(Alignment.BottomEnd).size(31.dp)
                    .background(Teal, CircleShape).border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_camera, OnAccent, 17) }
            }
            TextButton(onClick = open, enabled = !s.busy) { Text(label, color = Teal, fontWeight = FontWeight.Bold) }
            Text(email, color = Ink, textAlign = TextAlign.Center, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ProfileChoice(
    icon: Int, label: String, value: String?, hint: String, enabled: Boolean, clear: () -> Unit, choose: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(enabled = enabled, onClick = choose).heightIn(min = 54.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            IconDisc(icon, size = 38)
            Column(Modifier.weight(1f)) {
                Text(label, color = Slate, fontSize = 13.sp)
                Text(value ?: hint, color = if (value == null) Teal else Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            Glyph(R.drawable.ic_next, Teal, 16)
        }
        if (value != null) IconButton(onClick = clear, enabled = enabled) {
            Glyph(R.drawable.ic_close, Slate, 17, "Quitar ${label.lowercase()}")
        }
    }
}
