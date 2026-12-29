package com.projectpillbox.app.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.projectpillbox.app.feature.auth.presentation.AuthScreen
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class AuthScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun openForm() {
        // El test nunca envía datos al servidor, incluso si hay credenciales locales.
        val model = AuthViewModel(null)
        compose.setContent {
            val state by model.state.collectAsState()
            AuthScreen(state, model::switchPage, model::submit, model::clearError, model::signOut)
        }
    }

    @Test
    fun emptyFormShowsEmailError() {
        compose.onNodeWithText("Iniciar sesión").performScrollTo().performClick()
        compose.onNodeWithText("Escribe un correo electrónico válido.").assertExists()
    }

    @Test
    fun registerValidatesPasswordAndPreservesOnlyEmailOnReturn() {
        compose.onNodeWithContentDescription("Correo electrónico").performTextInput("alex@example.com")
        compose.onNodeWithText("Regístrate", substring = true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Nombre completo").performTextInput("Alex")
        compose.onNodeWithContentDescription("Contraseña").performTextInput("password1")
        compose.onNodeWithContentDescription("Confirmar contraseña").performTextInput("password2")
        compose.onNodeWithText("Crear cuenta").performScrollTo().performClick()
        compose.onNodeWithText("Las contraseñas no coinciden.").assertExists()
        compose.onNodeWithText("Inicia sesión", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("alex@example.com").assertExists()
        compose.onNodeWithText("Ingresa tu contraseña").assertExists()
    }
}
