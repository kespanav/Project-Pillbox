package com.projectpillbox.app.feature.admin.data

import com.projectpillbox.app.feature.admin.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.*
import java.time.Instant

internal const val PAGE_SIZE = 50

internal class AdminProblem(val reason: String, val denied: Boolean = false) : Exception(reason)

internal interface AdminRemote {
    suspend fun role(): String?
    suspend fun post(function: String, body: JsonObject): JsonObject
}

internal class SupabaseAdminRemote(
    private val client: SupabaseClient,
    private val actor: String,
) : AdminRemote {
    private suspend fun <T> authenticated(call: suspend () -> T): T {
        if (actor.isBlank() || client.auth.currentUserOrNull()?.id != actor) {
            throw AdminProblem("La sesión cambió.", denied = true)
        }
        return try {
            call()
        } catch (e: RestException) {
            val code = runCatching { Json.parseToJsonElement(e.error).jsonObject.text("error") }.getOrNull()
            throw serverProblem(e.statusCode, code)
        }
    }

    override suspend fun role() = authenticated {
        val result = client.postgrest.rpc("pillbox_my_role").data
        if (result.isBlank()) null else Json.parseToJsonElement(result).jsonPrimitive.contentOrNull
    }

    override suspend fun post(function: String, body: JsonObject) = authenticated {
        if (function == "admin-force-logout" || function == "admin-block-user") {
            val result = client.postgrest.rpc("pillbox_admin_session_action", buildJsonObject {
                put("p_user_id", body.getValue("user_id").jsonPrimitive.content)
                put("p_action", body.getValue("action").jsonPrimitive.content)
                body.text("confirmation")?.let { put("p_confirmation", it) }
            })
            val response = Json.parseToJsonElement(result.data).jsonObject
            response.text("error")?.let { throw serverProblem(400, it) }
            return@authenticated response
        }
        // El SDK adjunta el token de la sesión actual. Nunca se envían roles ni claves administrativas.
        val response = client.functions.invoke(function) {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        Json.parseToJsonElement(response.bodyAsText()).jsonObject
    }
}

internal fun serverProblem(status: Int, code: String?): AdminProblem {
    if (code == "protected") return AdminProblem("Esta cuenta está protegida.")
    if (status == 401 || status == 403) return AdminProblem("El servidor denegó el acceso.", denied = true)
    return AdminProblem(when (code) {
        "email_exists" -> "Ya existe una cuenta con ese correo. No se modificó su rol ni su contraseña."
        "invalid_password", "weak_password" -> "La contraseña no cumple los requisitos de Supabase. Prueba con otra más segura."
        "invalid_email" -> "Revisa el correo electrónico."
        "invalid_role" -> "Elige Paciente o Administrador."
        "Envía únicamente el campo email.", "invalid_fields" -> "Actualiza la función administrativa correspondiente en Supabase."
        "password_update_uncertain" -> "No se pudo confirmar el cambio de contraseña. Comprueba el acceso de la cuenta antes de reintentar."
        "creation_uncertain" -> "Comprueba el listado de usuarios y su rol antes de volver a intentar el alta."
        "storage_blocked", "dependent_records" -> "Hay archivos o registros vinculados que impiden eliminar la cuenta."
        "confirmation_mismatch" -> "El correo no coincide. Vuelve a consultar la cuenta."
        "time_zone_required" -> "Este perfil es nuevo. Indica también la zona horaria."
        "invalid_time_zone" -> "Zona horaria no válida. Prueba con America/Guayaquil."
        "invalid_name" -> "Revisa el nombre del perfil."
        "blocked", "account_ineligible" -> "La cuenta no admite la recuperación de contraseña."
        "smtp_recipient_restricted", "check_auth_email_configuration" -> "Supabase no pudo enviar el mensaje. Revisa la configuración SMTP."
        "target_not_found", "unavailable" -> "La cuenta ya no está disponible. Actualiza la lista."
        "check_sql_installation" -> "Falta configurar esta operación en Supabase."
        "check_inbox_before_retry" -> "No se pudo confirmar el envío. Comprueba el correo antes de reintentar."
        else -> when (status) {
            400 -> "Los datos no son válidos. Revisa los campos."
            404 -> "La función o la cuenta no está disponible en el servidor."
            409 -> if (code == "La cuenta ya existe.") "La cuenta ya existe." else "La cuenta cambió. Actualiza la lista."
            429 -> "Demasiadas solicitudes. Espera unos minutos."
            else -> "No se pudo confirmar el resultado. Revisa la cuenta antes de volver a intentarlo."
        }
    })
}

private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.flag(key: String) = this[key]?.jsonPrimitive?.booleanOrNull
private fun JsonObject.count(key: String) = this[key]?.jsonPrimitive?.intOrNull?.takeIf { it >= 0 }
    ?: throw AdminProblem("El servidor no confirmó el número de sesiones.")

internal class AdminRepository(private val remote: AdminRemote) {
    suspend fun access() = when (remote.role()) {
        "admin" -> Access.Admin
        "user" -> Access.User
        else -> Access.Denied
    }

    suspend fun users(page: Int): List<Account> {
        val data = remote.post("admin-list-users", buildJsonObject {
            put("page", page)
            put("perPage", PAGE_SIZE)
        })
        require(data["page"]?.jsonPrimitive?.intOrNull == page)
        return data.getValue("users").jsonArray.map { element ->
            val row = element.jsonObject
            Account(
                id = requireNotNull(row.text("id")?.takeIf(String::isNotBlank)),
                email = row.text("email"),
                role = row.text("role"),
                avatarUrl = row.text("avatar_url"),
                blocked = row.flag("blocked_in_pillbox"),
                lastLogin = row.text("last_sign_in_at")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            )
        }
    }

    private suspend fun call(
        action: Action,
        id: String?,
        body: JsonObjectBuilder.() -> Unit,
    ): JsonObject {
        val endpoint = when (action) {
            Action.Create -> "admin-create-user"
            Action.Edit -> "admin-update-user"
            Action.Reset -> "admin-reset-password"
            Action.Logout -> "admin-force-logout"
            Action.Block, Action.Unblock -> "admin-block-user"
            Action.Delete -> "admin-delete-user"
        }
        return remote.post(endpoint, buildJsonObject {
            if (id != null) put("user_id", id)
            body()
        })
    }

    suspend fun preview(action: Action, account: Account?): Check {
        if (action == Action.Create || action == Action.Edit) return Check()
        val user = requireNotNull(account)
        val result = call(action, user.id) {
            when (action) {
                Action.Block, Action.Unblock -> put("action", "status")
                Action.Logout -> put("action", "preview")
                Action.Delete -> put("mode", "preview")
                Action.Reset -> put("action", "check")
            }
        }
        if (action == Action.Reset && (result.text("action") != "check" || result.flag("updated") != false))
            throw AdminProblem("Actualiza la función admin-reset-password de Supabase.")
        if (result.text("user_id") != user.id ||
            (result.text("email") != user.email) ||
            ("blocked" in result && result.flag("blocked") != user.blocked)
        ) throw AdminProblem("Los datos cambiaron. Actualiza la lista antes de continuar.")
        return when (action) {
            Action.Logout -> {
                require(result.text("action") == "preview")
                Check(sessions = result.count("session_count"))
            }
            Action.Delete -> {
                require(result.text("result") == "preview" && result.flag("deleted") == false)
                Check(hasFiles = requireNotNull(result.flag("storage_blocked")))
            }
            Action.Reset -> {
                require(result.flag("eligible") == true && result.flag("blocked") == false)
                Check()
            }
            else -> {
                require(result.text("action") == "status" && result.flag("blocked") == user.blocked)
                Check()
            }
        }
    }

    suspend fun submit(input: AdminEvent.Submit): String {
        val result = call(input.action, input.targetId) {
            when (input.action) {
                Action.Create -> {
                    put("email", input.email.trim())
                    put("role", input.role.code)
                    put("password", input.password)
                }
                Action.Edit -> {
                    if (input.name.isNotBlank()) put("display_name", input.name.trim())
                    if (input.zone.isNotBlank()) put("time_zone", input.zone.trim())
                }
                Action.Reset -> {
                    put("action", "update")
                    put("password", input.password)
                }
                Action.Logout -> {
                    put("action", "logout")
                    put("confirmation", input.confirmation)
                }
                Action.Block -> put("action", "block")
                Action.Unblock -> put("action", "unblock")
                Action.Delete -> {
                    put("mode", "delete")
                    put("confirm_email", input.email.trim())
                    put("confirmation", input.confirmation)
                }
            }
        }
        if ("user_id" in result) require(result.text("user_id") == input.targetId)
        return when (input.action) {
            Action.Create -> {
                if (result.flag("created") != true || result.text("id").isNullOrBlank()) {
                    throw AdminProblem("No se pudo confirmar el alta. Comprueba el listado antes de repetirla.")
                }
                if (result.text("role") != input.role.code || result.flag("email_confirmed") != true ||
                    result.flag("review_required") != false
                ) "Cuenta creada. Verifica su rol y su acceso en Supabase antes de entregar las credenciales."
                else if (input.role == NewAccountRole.Admin) "Administrador creado. Ya puede iniciar sesión."
                else "Paciente creado. Ya puede iniciar sesión."
            }
            Action.Edit -> when (result.text("result")) {
                "updated", "profile_created" -> "Perfil guardado."
                "unchanged" -> "El perfil ya tenía esos datos."
                else -> error("Respuesta inesperada")
            }
            Action.Block, Action.Unblock -> {
                val block = input.action == Action.Block
                require(result.flag("blocked") == block)
                if (block) "Cuenta bloqueada." else "Cuenta desbloqueada."
            }
            Action.Reset -> {
                require(result.text("user_id") == input.targetId &&
                    result.text("action") == "update" && result.flag("updated") == true)
                "Contraseña actualizada correctamente."
            }
            Action.Logout -> {
                require(result.text("action") == "logout")
                "Sesiones cerradas: ${result.count("closed")}."
            }
            Action.Delete -> {
                require(result.flag("deleted") == true && result.text("result") == "deleted")
                "Cuenta eliminada."
            }
        }
    }
}
