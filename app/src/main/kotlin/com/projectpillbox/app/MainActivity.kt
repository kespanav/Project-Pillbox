package com.projectpillbox.app

import android.graphics.Color
import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.projectpillbox.app.feature.patient.notifications.DoseAlertTarget
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import com.projectpillbox.app.feature.auth.AuthPage
import com.projectpillbox.app.feature.admin.AdminGate
import com.projectpillbox.app.feature.patient.PatientRoute
import com.projectpillbox.app.feature.patient.notifications.PillboxReminders
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.projectpillbox.app.feature.auth.presentation.AuthScreen
import com.projectpillbox.app.feature.auth.AuthViewModel
import com.projectpillbox.app.feature.auth.data.SupabaseAuthRepository
import io.github.jan.supabase.auth.auth
import com.projectpillbox.app.core.preferences.BrandingRuntime
import com.projectpillbox.app.core.preferences.BrandingSettingsStore
import com.projectpillbox.app.core.preferences.SupabaseBrandingRepository

class MainActivity : ComponentActivity() {
    private var pendingDose by mutableStateOf<DoseAlertTarget?>(null)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDose = DoseAlertTarget.from(intent)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingDose = DoseAlertTarget.from(intent)
        val light = SystemBarStyle.light(Color.TRANSPARENT, Color.WHITE)
        enableEdgeToEdge(statusBarStyle = light, navigationBarStyle = light)
        val container = (application as PillboxApplication).container
        setContent {
            val brandingStore = remember { BrandingSettingsStore(applicationContext) }
            val model = viewModel {
                AuthViewModel(container.supabase?.let { supabase ->
                    SupabaseAuthRepository(supabase.auth, supabase, applicationContext) { PillboxReminders.clear(applicationContext) }
                })
            }
            val state by model.state.collectAsStateWithLifecycle()
            val client = container.supabase
            LaunchedEffect(brandingStore, client, state.userId) {
                BrandingRuntime.apply(brandingStore.load(state.userId))
                if (client != null) runCatching {
                    val remote = SupabaseBrandingRepository(client, state.userId)
                    val logo = remote.loadLogo()
                    val appName = remote.loadAppName()
                    brandingStore.cacheLogo(state.userId, logo)
                    brandingStore.setAppName(state.userId, appName)
                    brandingStore.load(state.userId)
                }.onSuccess { savedBranding -> BrandingRuntime.apply(savedBranding) }
            }
            val darkMode = BrandingRuntime.settings.darkMode
            LaunchedEffect(darkMode) {
                val bars = if (darkMode) SystemBarStyle.dark(Color.BLACK)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.WHITE)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            val authScreen: @Composable () -> Unit = {
                AuthScreen(
                    state = state,
                    onSwitch = model::switchPage,
                    onSubmit = model::submit,
                    onClearError = model::clearError,
                    onSignOut = model::signOut,
                )
            }
            if (state.page == AuthPage.SignedIn && client != null) {
                LaunchedEffect(state.userId) { PillboxReminders.clearOtherAccount(applicationContext, state.userId) }
                key(state.userId) {
                    AdminGate(client, state, model::signOut) {
                        PatientRoute(client, state, model::signOut, pendingDose) {
                            pendingDose = null
                            intent.removeExtra("dose_at")
                        }
                    }
                }
            } else {
                authScreen()
            }
        }
    }
}
