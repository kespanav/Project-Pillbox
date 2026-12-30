package com.projectpillbox.app.feature.admin

import java.time.Instant

internal enum class Access { Checking, Admin, User, Denied, Error }
internal enum class NewAccountRole(val code: String, val label: String) {
    Patient("user", "Paciente"),
    Admin("admin", "Administrador"),
}

internal fun roleLabel(code: String?) = NewAccountRole.entries.find { it.code == code }?.label ?: "Sin rol"

internal enum class Tab { Home, Users, Account }
internal enum class UserFilter { All, Enabled, Blocked }
internal enum class RoleFilter(val label: String, val code: String?) {
    All("Todos los roles", null), Admin("Administradores", "admin"), Patient("Pacientes", "user")
}
internal enum class Action { Create, Edit, Reset, Logout, Block, Unblock, Delete }

internal data class Account(
    val id: String,
    val email: String?,
    val role: String?,
    val blocked: Boolean?,
    val lastLogin: Instant?,
    val avatarUrl: String? = null,
) {
    val label: String get() = email ?: "Sin correo"
    val initials: String get() = email?.substringBefore('@')?.split('.', '-', '_')
        ?.mapNotNull { it.firstOrNull()?.uppercaseChar() }?.take(2)?.joinToString("")
        ?.ifEmpty { null } ?: "?"
    fun manageableBy(actor: String) = actor.isNotBlank() && actor != id && role == "user" && blocked != null
}

internal data class Check(val sessions: Int? = null, val hasFiles: Boolean = false)

internal data class AdminState(
    val actorId: String,
    val email: String,
    val access: Access = Access.Checking,
    val tab: Tab = Tab.Home,
    val settingsOpen: Boolean = false,
    val users: List<Account> = emptyList(),
    val nextPage: Int? = null,
    val filter: UserFilter = UserFilter.All,
    val roleFilter: RoleFilter = RoleFilter.All,
    val query: String = "",
    val selectedId: String? = null,
    val action: Action? = null,
    val check: Check? = null,
    val busy: Boolean = false,
    val problem: String? = null,
    val notice: String? = null,
) {
    val selected get() = users.find { it.id == selectedId }
    val self get() = users.find { it.id == actorId }
    val filtered get() = users.filter {
        val term = query.trim()
        (roleFilter.code == null || it.role == roleFilter.code) &&
            (term.isEmpty() || it.label.contains(term, ignoreCase = true) || it.id.equals(term, ignoreCase = true)) &&
            when (filter) {
                UserFilter.All -> true
                UserFilter.Enabled -> it.blocked == false
                UserFilter.Blocked -> it.blocked == true
            }
    }
}

internal sealed interface AdminEvent {
    data object OpenSettings : AdminEvent
    data class Navigate(val tab: Tab, val filter: UserFilter = UserFilter.All) : AdminEvent
    data class Search(val term: String) : AdminEvent
    data class Filter(val filter: UserFilter) : AdminEvent
    data class FilterRole(val role: RoleFilter) : AdminEvent
    data class Select(val id: String) : AdminEvent
    data class Begin(val action: Action) : AdminEvent
    data class Submit(
        val action: Action,
        val targetId: String?,
        val email: String = "",
        val name: String = "",
        val zone: String = "",
        val confirmation: String = "",
        val role: NewAccountRole = NewAccountRole.Patient,
        val password: String = "",
    ) : AdminEvent {
        // Evitar que una traza de eventos muestre credenciales o datos de la cuenta.
        override fun toString() = "Submit(action=$action)"
    }
    data object LoadMore : AdminEvent
    data object Refresh : AdminEvent
    data object Back : AdminEvent
    data object Dismiss : AdminEvent
    data object SignOut : AdminEvent
}

internal typealias Dispatch = (AdminEvent) -> Unit

internal fun allowed(action: Action, target: Account?, actor: String): Boolean {
    if (action == Action.Create) return target == null
    if (target == null || !target.manageableBy(actor)) return false
    return when (action) {
        Action.Block -> target.blocked == false
        Action.Unblock -> target.blocked == true
        Action.Reset -> target.blocked == false && target.email != null
        Action.Delete -> target.email != null
        else -> true
    }
}

// Validación común para los formularios y el envío. El servidor vuelve a comprobar cada operación.
internal fun AdminEvent.Submit.invalidReason(target: Account?, check: Check?): String? {
    if (check == null) return "Falta comprobar el estado de la cuenta."
    if (targetId != target?.id) return "La cuenta seleccionada cambió."
    return when (action) {
        Action.Create -> when {
            email.trim().length > 254 || !Regex("""[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+""").matches(email.trim()) ->
                "Escribe un correo electrónico válido."
            else -> passwordProblem(password, confirmation)
        }
        Action.Reset -> passwordProblem(password, confirmation)
        Action.Edit -> when {
            name.isBlank() && zone.isBlank() -> "Escribe un nombre o una zona horaria."
            listOf(name, zone).any { text -> text.trim().length > 100 || text.any { it.isISOControl() } } ->
                "Cada campo admite hasta 100 caracteres sin saltos de línea."
            else -> null
        }
        Action.Delete -> when {
            check.hasFiles -> "La cuenta tiene archivos en Storage y no se puede eliminar."
            target?.email == null || email.trim() != target.email -> "Escribe el correo exacto de la cuenta."
            confirmation != "ELIMINAR" -> "Escribe ELIMINAR para confirmar."
            else -> null
        }
        Action.Logout -> when {
            (check.sessions ?: 0) <= 0 -> "No hay sesiones que cerrar."
            confirmation != "CERRAR" -> "Escribe CERRAR para confirmar."
            else -> null
        }
        else -> null
    }
}

private fun passwordProblem(password: String, confirmation: String): String? = when {
    password.isBlank() || password.codePointCount(0, password.length) < 8 -> "Usa al menos 8 caracteres."
    password.any { it.isISOControl() } || password.toByteArray().size > 72 ->
        "Usa una contraseña de hasta 72 bytes sin caracteres de control."
    password != confirmation -> "Las contraseñas no coinciden."
    else -> null
}
