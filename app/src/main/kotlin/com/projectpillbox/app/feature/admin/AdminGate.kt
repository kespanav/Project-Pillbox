package com.projectpillbox.app.feature.admin

import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.projectpillbox.app.feature.patient.notifications.PillboxReminders
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.projectpillbox.app.feature.admin.data.AdminRepository
import com.projectpillbox.app.feature.admin.data.SupabaseAdminRemote
import com.projectpillbox.app.feature.admin.presentation.AdminScreen
import com.projectpillbox.app.feature.auth.AuthState
import com.projectpillbox.app.feature.profile.ProfileHost
import com.projectpillbox.app.core.preferences.BrandingSettingsStore
import com.projectpillbox.app.core.preferences.BrandingRuntime
import com.projectpillbox.app.core.preferences.SupabaseBrandingRepository
import com.projectpillbox.app.feature.auth.presentation.AppBackground
import android.net.Uri
import kotlinx.coroutines.launch
import io.github.jan.supabase.SupabaseClient

@Composable
internal fun AdminGate(
    client: SupabaseClient,
    auth: AuthState,
    signOut: () -> Unit,
    userScreen: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val controller = remember(client, auth.userId) {
        val remote = SupabaseAdminRemote(client, auth.userId)
        AdminController(AdminRepository(remote), scope, auth.userId, auth.email)
    }
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext
    val brandingStore = remember(context) { BrandingSettingsStore(context) }
    var branding by remember(auth.userId) { mutableStateOf(brandingStore.load(auth.userId)) }
    var brandingError by remember(auth.userId) { mutableStateOf<String?>(null) }
    val brandingScope = rememberCoroutineScope()
    val sharedBranding = remember(client, auth.userId) { SupabaseBrandingRepository(client, auth.userId) }
    LaunchedEffect(branding) { BrandingRuntime.apply(branding) }
    // Revalidar también al regresar a la app, por si la sesión o el rol han cambiado.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        controller.open()
        brandingScope.launch {
            runCatching {
                val logo = sharedBranding.loadLogo()
                val appName = sharedBranding.loadAppName()
                brandingStore.cacheLogo(auth.userId, logo)
                brandingStore.setAppName(auth.userId, appName)
                brandingStore.load(auth.userId)
            }
                .onSuccess { branding = it }
        }
    }
    LaunchedEffect(state.access) {
        if (state.access == Access.Admin || state.access == Access.Denied) PillboxReminders.clear(context)
    }
    ProfileHost(client, auth, state.access) {
        if (state.access == Access.User) {
            userScreen()
            if (state.busy) {
                Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Box(Modifier.fillMaxSize().background(AppBackground), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        } else {
            val problem = auth.error?.let { androidx.compose.ui.res.stringResource(it) } ?: state.problem
            AdminScreen(
                state = state.copy(busy = state.busy || auth.busy, problem = problem),
                branding = branding,
                onPaletteChange = { id -> branding = brandingStore.setPalette(auth.userId, id) },
                onDarkModeToggle = { branding = brandingStore.setDarkMode(auth.userId, !branding.darkMode) },
                onLogoSelected = { uri: Uri -> brandingScope.launch {
                    runCatching {
                        val image = brandingStore.encodeLogo(uri)
                        sharedBranding.saveLogo(image)
                        brandingStore.cacheLogo(auth.userId, image)
                    }.onSuccess { branding = it; brandingError = null }
                        .onFailure { error -> brandingError = brandingFailure(error, "guardar el logo") }
                } },
                onAppNameSave = { name -> brandingScope.launch {
                    runCatching { sharedBranding.saveAppName(name) }
                        .onSuccess {
                            branding = brandingStore.setAppName(auth.userId, name)
                            brandingError = null
                        }
                        .onFailure { error -> brandingError = error.message ?: "No se pudo guardar el nombre global." }
                } },
                brandingError = brandingError,
                onDismissBrandingError = { brandingError = null },
                send = { event ->
                if (event == AdminEvent.SignOut) signOut() else controller.dispatch(event)
                },
            )
        }
    }
}

private fun brandingFailure(error: Throwable, operation: String): String {
    val detail = error.message.orEmpty().take(180)
    val normalized = detail.lowercase()
    return when {
        normalized.contains("pgrst202") || normalized.contains("could not find the function") ||
            normalized.contains("pillbox_set_app_logo") && normalized.contains("not found") ->
            "Supabase no encuentra pillbox_set_app_logo. Ejecuta de nuevo 20261229000100_shared_app_logo.sql."
        normalized.contains("invalid_logo") -> "La imagen excede el formato o tamaño permitido por Supabase. Elige una imagen más liviana."
        normalized.contains("admin_required") || normalized.contains("42501") ->
            "Supabase no reconoce esta sesión como administrador; cierra sesión y vuelve a entrar con la cuenta admin."
        detail.isBlank() -> "No se pudo $operation. Comprueba la conexión con Supabase e inténtalo otra vez."
        else -> "No se pudo $operation. Detalle: $detail"
    }
}
