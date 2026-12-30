package com.projectpillbox.app.feature.admin

import com.projectpillbox.app.feature.admin.data.AdminProblem
import com.projectpillbox.app.feature.admin.data.AdminRepository
import com.projectpillbox.app.feature.admin.data.PAGE_SIZE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Pertenece a una única sesión. Su alcance se cancela al salir o cambiar de cuenta. */
internal class AdminController(
    private val repository: AdminRepository,
    private val scope: CoroutineScope,
    actorId: String,
    email: String,
) {
    private val initial = AdminState(actorId, email)
    private val mutable = MutableStateFlow(initial)
    val state = mutable.asStateFlow()
    private var current: AdminState
        get() = mutable.value
        set(value) { mutable.value = value }

    fun open() {
        if (current.busy) return
        val tab = current.tab
        // Mantener los lanzadores de cámara y voz mientras se revalida el acceso.
        if (current.access != Access.User) current = initial
        request {
            val role = repository.access()
            if (role == Access.Admin) {
                val users = repository.users(1)
                current = initial.copy(access = role, users = users, tab = tab,
                    nextPage = if (users.size == PAGE_SIZE) 2 else null)
            } else {
                current = initial.copy(access = role)
            }
        }
    }

    fun dispatch(event: AdminEvent) {
        if (current.busy) return
        if (event == AdminEvent.Refresh) return open()
        if (current.access != Access.Admin) return
        val state = current
        when (event) {
            is AdminEvent.Navigate -> current = state.copy(
                tab = event.tab, settingsOpen = false, filter = event.filter, roleFilter = RoleFilter.All, query = "", action = null, selectedId = null,
                check = null, problem = null, notice = null,
            )
            AdminEvent.OpenSettings -> current = state.copy(settingsOpen = true, action = null, selectedId = null,
                problem = null, notice = null)
            is AdminEvent.Search -> current = state.copy(query = event.term)
            is AdminEvent.Filter -> current = state.copy(filter = event.filter)
            is AdminEvent.FilterRole -> {
                current = state.copy(roleFilter = event.role)
                if (event.role != RoleFilter.All && state.nextPage != null) request {
                    while (current.nextPage != null) {
                        val page = requireNotNull(current.nextPage)
                        val rows = repository.users(page)
                        current = current.copy(users = (current.users + rows).distinctBy { it.id },
                            nextPage = if (rows.size == PAGE_SIZE) page + 1 else null)
                    }
                }
            }
            is AdminEvent.Select -> if (state.users.any { it.id == event.id }) {
                current = state.copy(selectedId = event.id, action = null, check = null, problem = null, notice = null)
            }
            AdminEvent.LoadMore -> {
                val page = state.nextPage ?: return
                request {
                    val rows = repository.users(page)
                    current = current.copy(
                        users = (state.users + rows).distinctBy { it.id },
                        nextPage = if (rows.size == PAGE_SIZE) page + 1 else null,
                    )
                }
            }
            is AdminEvent.Begin -> {
                if (state.action != null || !allowed(event.action, state.selected, state.actorId)) return
                request {
                    val check = repository.preview(event.action, state.selected)
                    current = current.copy(action = event.action, check = check)
                }
            }
            is AdminEvent.Submit -> {
                if (state.action != event.action || !allowed(event.action, state.selected, state.actorId)) return
                val reason = event.invalidReason(state.selected, state.check)
                if (reason != null) {
                    current = current.copy(problem = reason)
                    return
                }
                request {
                    val notice = repository.submit(event)
                    val next = current.copy(action = null, check = null, notice = notice)
                    current = when (event.action) {
                        Action.Create -> next.copy(tab = Tab.Users, selectedId = null, query = "", filter = UserFilter.All,
                            roleFilter = RoleFilter.All)
                        Action.Delete -> next.copy(
                            selectedId = null, users = next.users.filterNot { it.id == event.targetId },
                        )
                        Action.Block, Action.Unblock -> next.copy(users = next.users.map {
                            if (it.id == event.targetId) it.copy(blocked = event.action == Action.Block) else it
                        })
                        else -> next
                    }
                    // Releer solo el listado. Nunca repetir el alta o la eliminación si falla esta consulta.
                    if (event.action == Action.Create || event.action == Action.Delete) {
                        val rows = repository.users(1)
                        current = current.copy(users = rows, nextPage = if (rows.size == PAGE_SIZE) 2 else null)
                    }
                }
            }
            AdminEvent.Back -> current = when {
                state.settingsOpen -> state.copy(settingsOpen = false, problem = null, notice = null)
                state.action != null -> state.copy(action = null, check = null, problem = null)
                state.selectedId != null -> state.copy(selectedId = null, problem = null, notice = null)
                else -> state.copy(tab = Tab.Home, problem = null, notice = null)
            }
            AdminEvent.Dismiss -> current = state.copy(problem = null, notice = null)
            AdminEvent.Refresh, AdminEvent.SignOut -> Unit
        }
    }

    private fun request(block: suspend () -> Unit) {
        current = current.copy(busy = true, problem = null, notice = null)
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val problem = (error as? AdminProblem)
                val message = problem?.reason ?: "No se pudo verificar el resultado. Revisa la conexión y actualiza la lista."
                current = when {
                    problem?.denied == true -> initial.copy(access = Access.Denied)
                    current.access == Access.Checking || current.access == Access.User -> initial.copy(access = Access.Error, problem = message)
                    current.notice != null -> current.copy(problem = "La lista no se actualizó. Vuelve a consultarla.")
                    else -> current.copy(problem = message)
                }
            } finally {
                current = current.copy(busy = false)
            }
        }
    }
}
