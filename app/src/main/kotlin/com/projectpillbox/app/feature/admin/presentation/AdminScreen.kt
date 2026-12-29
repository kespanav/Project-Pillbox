package com.projectpillbox.app.feature.admin.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import com.projectpillbox.app.core.preferences.BrandingSettings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.profile.presentation.LocalAccountProfile
import com.projectpillbox.app.feature.profile.presentation.ProfileAvatar
import com.projectpillbox.app.feature.admin.*
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import com.projectpillbox.app.feature.auth.presentation.AppSurface
import com.projectpillbox.app.feature.auth.presentation.IsDark
import com.projectpillbox.app.feature.auth.presentation.pillboxColorScheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.projectpillbox.app.feature.auth.presentation.GlassBackdrop
import com.projectpillbox.app.feature.auth.presentation.PillboxMark
import com.projectpillbox.app.feature.auth.presentation.PillboxBrand

@Composable
internal fun AdminScreen(
    state: AdminState,
    branding: BrandingSettings = BrandingSettings(),
    onPaletteChange: (String) -> Unit = {},
    onDarkModeToggle: () -> Unit = {},
    onLogoSelected: (android.net.Uri) -> Unit = {},
    onAppNameSave: (String) -> Unit = {},
    brandingError: String? = null,
    onDismissBrandingError: () -> Unit = {},
    send: Dispatch,
) {
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onLogoSelected(uri)
    }
    MaterialTheme(colorScheme = pillboxColorScheme(Coral)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            GlassBackdrop(Modifier.matchParentSize())
            Column(
                Modifier.widthIn(max = 590.dp).fillMaxSize().safeDrawingPadding().imePadding()
                    .padding(horizontal = 18.dp),
            ) {
                if (state.access != Access.Admin) {
                    AccessPage(state, send)
                } else {
                    AdminContent(state, branding, onPaletteChange, onDarkModeToggle, onAppNameSave, brandingError, onDismissBrandingError,
                        { logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, send)
                }
            }
        }
    }
}

@Composable
internal fun AdminScreen(state: AdminState, send: Dispatch) = AdminScreen(
    state = state,
    branding = BrandingSettings(),
    onDarkModeToggle = {},
    onLogoSelected = {},
    brandingError = null,
    onDismissBrandingError = {},
    send = send,
)

@Composable
private fun AccessPage(state: AdminState, send: Dispatch) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        AdminShield(Modifier.size(140.dp))
        if (state.access == Access.Checking) {
            CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp)
            Text("Comprobando tu acceso", Modifier.padding(16.dp), color = Slate)
        } else {
            Panel {
                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    SectionTitle(if (state.access == Access.Denied) "Acceso restringido" else "No se pudo verificar tu acceso")
                    Text(state.problem ?: "Tu sesión ya no está activa o la cuenta está bloqueada.", color = Slate)
                    ActionButton("Volver a comprobar", !state.busy) { send(AdminEvent.Refresh) }
                    TextButton(onClick = { send(AdminEvent.SignOut) }, enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth()) { Text("Cerrar sesión") }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.AdminContent(
    state: AdminState,
    branding: BrandingSettings,
    onPaletteChange: (String) -> Unit,
    onDarkModeToggle: () -> Unit,
    onAppNameSave: (String) -> Unit,
    brandingError: String?,
    onDismissBrandingError: () -> Unit,
    onPickLogo: () -> Unit,
    send: Dispatch,
) {
    val nested = state.settingsOpen || state.action != null || state.selectedId != null
    BackHandler(enabled = nested || state.tab != Tab.Home) { send(AdminEvent.Back) }
    if (nested) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { send(AdminEvent.Back) }, enabled = !state.busy,
                modifier = Modifier.background(SoftWhite, CircleShape)) {
                Glyph(R.drawable.ic_back, Ink, 21, "Volver")
            }
            Spacer(Modifier.width(14.dp))
            SectionTitle(if (state.settingsOpen) "Configuración" else state.action?.title() ?: "Detalle de usuario")
        }
    } else {
        BrandBar(state, branding, onDarkModeToggle, send)
    }
    Box(Modifier.fillMaxWidth().height(3.dp)) {
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    key(state.tab, state.settingsOpen, state.action, state.selectedId) {
        val scroll = rememberLazyListState()
        LaunchedEffect(state.problem, state.notice) {
            if (state.problem != null || state.notice != null) scroll.scrollToItem(0)
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = scroll,
            contentPadding = PaddingValues(top = 10.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            state.notice?.let { item { Message(it, false) { send(AdminEvent.Dismiss) } } }
            state.problem?.let { item { Message(it, true) { send(AdminEvent.Dismiss) } } }
            when {
                state.settingsOpen -> item(key = "settings") {
                    AdminSettings(branding, onPaletteChange, onPickLogo, onAppNameSave, brandingError, onDismissBrandingError)
                }
                state.action != null -> item(key = "operation") { OperationForm(state, state.action, send) }
                state.selected != null -> item { AccountDetail(state, requireNotNull(state.selected), send) }
                state.tab == Tab.Home -> item { Overview(state, send) }
                state.tab == Tab.Users -> directory(state, send)
                else -> item { MyAccount(state, send) }
            }
        }
    }
    if (!nested) BottomBar(state.tab, send)
}

@Composable
private fun BrandBar(state: AdminState, branding: BrandingSettings, onDarkModeToggle: () -> Unit, send: Dispatch) {
    Row(Modifier.fillMaxWidth().heightIn(min = 74.dp), verticalAlignment = Alignment.CenterVertically) {
        PillboxBrand(Modifier.weight(1f), textSize = 23)
        IconButton(onClick = { send(AdminEvent.Refresh) }, enabled = !state.busy) {
            Glyph(R.drawable.ic_refresh, Slate, 20, "Actualizar")
        }
        IconButton(onClick = onDarkModeToggle,
            modifier = Modifier.semantics { contentDescription = if (branding.darkMode) "Cambiar a modo claro" else "Cambiar a modo oscuro" }) {
            Glyph(if (branding.darkMode) R.drawable.ic_sun else R.drawable.ic_moon, Teal, 21,
                if (branding.darkMode) "Modo claro" else "Modo oscuro")
        }
        IconButton(onClick = { send(AdminEvent.Navigate(Tab.Account)) },
            modifier = Modifier.size(44.dp).semantics { contentDescription = "Abrir mi cuenta" }) {
            val profile = LocalAccountProfile.current
            ProfileAvatar(profile.name.orEmpty().ifBlank { state.email }, profile.photo, 38)
        }
    }
}

@Composable
private fun AdminSettings(
    branding: BrandingSettings,
    onPaletteChange: (String) -> Unit,
    onPickLogo: () -> Unit,
    onAppNameSave: (String) -> Unit,
    error: String?,
    dismissError: () -> Unit,
) {
    var nameDraft by remember(branding.appName) { mutableStateOf(branding.appName) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("Identidad de la aplicación")
                Text("El nombre y el logo se comparten con todas las cuentas y se adaptan a cada pantalla.", color = Slate)
                AdminField(
                    label = "Nombre de la aplicación",
                    value = nameDraft,
                    onChange = { nameDraft = it.take(40) },
                    placeholder = "Ej. Pillbox",
                )
                Text("Este nombre aparecerá junto al logo para administradores y pacientes.", color = Slate, fontSize = 13.sp)
                ActionButton("Guardar nombre", enabled = nameDraft.trim().isNotEmpty() && nameDraft.trim() != branding.appName) {
                    onAppNameSave(nameDraft.trim())
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val logo = remember(branding.logoPath) {
                        branding.logoPath?.let { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() }
                    }
                    Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                        if (logo != null) Image(logo, "Logo actual", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        else PillboxMark(Modifier.size(38.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Logo actual", color = Ink,
                            fontWeight = FontWeight.SemiBold)
                        Text("Imagen PNG, JPG o WebP", color = Slate, fontSize = 13.sp)
                    }
                }
                ActionButton("Cambiar logo") { onPickLogo() }
                error?.let { Message(it, true, dismissError) }
            }
        }
        Panel {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                SectionTitle("Colores de la aplicación")
                Text("Personaliza los acentos de tu cuenta de administrador.", color = Slate, fontSize = 14.sp)
                PaletteOptions(branding.paletteId, onPaletteChange)
            }
        }
        Text("El logo se guarda en Supabase y se carga para todos los usuarios. Colores y modo oscuro son preferencias de cada cuenta en este dispositivo.",
            Modifier.fillMaxWidth().padding(horizontal = 8.dp), color = Slate, fontSize = 12.sp)
    }
}

internal fun AdminState.me() = self ?: Account(actorId, email, "admin", false, null)

@Composable
private fun BottomBar(selected: Tab, send: Dispatch) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 7.dp)
            .background(AppSurface.copy(if (IsDark) .96f else .92f), RoundedCornerShape(26.dp))
            .border(1.dp, if (IsDark) Color(0xFF2B3037) else Color.White, RoundedCornerShape(26.dp))
            .selectableGroup().padding(6.dp),
    ) {
        Tab.entries.forEach { tab ->
            val active = tab == selected
            val label = when (tab) { Tab.Home -> "Inicio"; Tab.Users -> "Usuarios"; Tab.Account -> "Mi cuenta" }
            val icon = when (tab) {
                Tab.Home -> R.drawable.ic_home
                Tab.Users -> R.drawable.ic_people
                Tab.Account -> R.drawable.ic_user
            }
            val tint = if (active) Teal else Slate
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(21.dp))
                    .background(if (active) Mint else Color.Transparent)
                    .selectable(active, role = Role.Tab) { send(AdminEvent.Navigate(tab)) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tab == Tab.Account) {
                    val profile = LocalAccountProfile.current
                    ProfileAvatar(profile.name.orEmpty(), profile.photo, 21)
                } else Glyph(icon, tint)
                Spacer(Modifier.height(3.dp))
                Text(label, color = tint, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}
