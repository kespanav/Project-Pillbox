package com.projectpillbox.app.feature.admin

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.projectpillbox.app.feature.admin.data.AdminRemote
import com.projectpillbox.app.feature.admin.data.AdminRepository
import com.projectpillbox.app.feature.admin.presentation.AdminScreen
import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdminScreenTest {
    @get:Rule val compose = createComposeRule()
    private val alex = "alex@example.com"

    private val created = mutableListOf<JsonObject>()

    private fun openPanel() {
        // Solo respuestas locales. Fallar si una prueba intenta realizar una operación inesperada.
        val fake = object : AdminRemote {
            override suspend fun role() = "admin"
            override suspend fun post(function: String, body: JsonObject): JsonObject {
                if (function == "admin-create-user") {
                    created += body
                    return buildJsonObject {
                        put("created", true); put("role", body.getValue("role"))
                        put("email_confirmed", true); put("review_required", false); put("id", "new-id")
                    }
                }
                check(function == "admin-list-users")
                return buildJsonObject {
                    put("page", 1)
                    putJsonArray("users") {
                        listOf("admin@example.com", alex, "luz@example.com").forEachIndexed { i, email ->
                            addJsonObject {
                                put("id", "demo-$i")
                                put("email", email)
                                put("role", if (i == 0) "admin" else "user")
                                put("blocked_in_pillbox", i == 2)
                            }
                        }
                    }
                }
            }
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                AdminController(AdminRepository(fake), scope, "demo-0", "admin@example.com")
            }
            LaunchedEffect(Unit) { controller.open() }
            val state by controller.state.collectAsState()
            AdminScreen(state, controller::dispatch)
        }
    }

    @Test
    fun directoryFiltersAndOpensAccount() {
        openPanel()
        compose.onNodeWithText("Usuarios").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("alex")
        compose.onNodeWithText("1 cuenta").assertExists()
        compose.onNodeWithText(alex).performScrollTo().performClick()
        compose.onNodeWithText("Detalle de usuario").assertExists()
        compose.onNodeWithText("Editar perfil").performScrollTo().performClick()
        compose.onNodeWithText("Guardar cambios").assertExists()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Detalle de usuario").assertExists()
    }

    @Test
    fun myAccountCannotBeDeleted() {
        openPanel()
        compose.onNodeWithText("Usuarios").performClick()
        compose.onNodeWithText("admin@example.com").performScrollTo().performClick()
        compose.onNodeWithText("Eliminar cuenta").assertDoesNotExist()
        compose.onNodeWithText("Mi cuenta").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Cerrar sesión").performScrollTo().performClick()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Acceso de administrador").assertExists()
    }

    @Test
    fun invalidCreationNeverCallsBackend() {
        openPanel()
        compose.onNodeWithText("Crear usuario").performScrollTo().performClick()
        compose.onNodeWithText("Paciente").assertIsSelected()
        compose.onNodeWithText("Correo electrónico").performScrollTo().performTextInput("incorrecto")
        compose.onNodeWithText("Crear paciente").performScrollTo().performClick()
        compose.onNodeWithText("Escribe un correo electrónico válido.").assertExists()
        check(created.isEmpty())
    }

    @Test fun createPatientRequiresMatchingPasswords() {
        openPanel()
        compose.onNodeWithText("Crear usuario").performScrollTo().performClick()
        compose.onNodeWithText("Correo electrónico").performScrollTo().performTextInput("test@example.com")
        compose.onNodeWithText("Contraseña inicial").performScrollTo().performTextInput("Ejemplo-123")
        compose.onNodeWithText("Confirmar contraseña").performScrollTo().performTextInput("Ejemplo-12")
        compose.onNodeWithText("Crear paciente").performScrollTo().performClick()
        compose.onNodeWithText("Las contraseñas no coinciden.").assertExists()
        check(created.isEmpty())
        compose.onNodeWithText("Confirmar contraseña").performScrollTo().performTextReplacement("Ejemplo-123")
        compose.onNodeWithText("Crear paciente").performScrollTo().performClick()
        compose.onNodeWithText("Paciente creado. Ya puede iniciar sesión.").assertExists()
        check(created.single().getValue("role").jsonPrimitive.content == "user")
    }

    @Test fun createAdminRequiresExplicitConfirmation() {
        openPanel()
        compose.onNodeWithText("Crear usuario").performScrollTo().performClick()
        compose.onNodeWithText("Administrador").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Correo electrónico").performScrollTo().performTextInput("test@example.com")
        compose.onNodeWithText("Contraseña inicial").performScrollTo().performTextInput("Ejemplo-123")
        compose.onNodeWithText("Confirmar contraseña").performScrollTo().performTextInput("Ejemplo-123")
        compose.onNodeWithText("Crear administrador").performScrollTo().performClick()
        compose.onNodeWithText("Volver").performClick()
        check(created.isEmpty())
        compose.onNodeWithText("Crear administrador").performScrollTo().performClick()
        compose.onNodeWithText("Confirmar alta").performClick()
        compose.onNodeWithText("Administrador creado. Ya puede iniciar sesión.").assertExists()
        check(created.single().getValue("role").jsonPrimitive.content == "admin")
    }
}
