package com.projectpillbox.app.feature.admin

import com.projectpillbox.app.feature.admin.data.*
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AdminControllerTest {
    private val remote = FakeRemote()
    private val repository = AdminRepository(remote)
    private val target = "u1"
    private val email = "alex@example.com"

    private fun TestScope.start(): AdminController {
        val model = AdminController(repository, this, "self", "admin@example.com")
        model.open()
        testScheduler.runCurrent()
        return model
    }

    private fun TestScope.begin(action: Action): AdminController {
        val model = start()
        model.dispatch(AdminEvent.Select(target))
        model.dispatch(AdminEvent.Begin(action))
        testScheduler.runCurrent()
        return model
    }

    @Test
    fun onlyServerVerifiedAdminCanLoadOrMutate() = runTest {
        for (role in listOf("user", null, "unknown")) {
            remote.role = role
            val model = start()
            assertEquals(if (role == "user") Access.User else Access.Denied, model.state.value.access)
            model.dispatch(AdminEvent.Begin(Action.Create))
            model.dispatch(AdminEvent.Submit(Action.Create, null, email = email, role = NewAccountRole.Admin,
                password = "prueba-segura", confirmation = "prueba-segura"))
            assertTrue(model.state.value.users.isEmpty())
        }
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun roleLossRemovesListAndAccountDetails() = runTest {
        val model = begin(Action.Edit)
        remote.deny = true
        model.dispatch(AdminEvent.Submit(Action.Edit, target, name = "Alex"))
        testScheduler.runCurrent()
        assertEquals(Access.Denied, model.state.value.access)
        assertTrue(model.state.value.users.isEmpty())
        assertNull(model.state.value.selected)
    }

    @Test
    fun protectedAccountsCannotBeModified() = runTest {
        val model = start()
        for (id in listOf("self", "admin2", "missing-role")) {
            model.dispatch(AdminEvent.Select(id))
            Action.entries.forEach { model.dispatch(AdminEvent.Begin(it)) }
            testScheduler.runCurrent()
            assertNull(model.state.value.action)
        }
        assertEquals(listOf("admin-list-users"), remote.calls.map { it.first })
    }

    @Test
    fun patientCreationSendsOnlyRequiredFieldsOnce() = runTest {
        val model = start()
        model.dispatch(AdminEvent.Begin(Action.Create))
        testScheduler.runCurrent()
        val secret = "  Prueba-1234  "
        val request = AdminEvent.Submit(Action.Create, null, email = " $email ", password = secret, confirmation = secret)
        repeat(2) { model.dispatch(request) }
        testScheduler.runCurrent()
        val body = remote.calls.single { it.first == "admin-create-user" }.second
        assertEquals(buildJsonObject { put("email", email); put("role", "user"); put("password", secret) }, body)
        assertTrue(model.state.value.notice!!.contains("Paciente creado"))
        assertFalse(request.toString().contains(secret))
        assertFalse(model.state.value.toString().contains(secret))
    }

    @Test fun adminCreationUsesAppRoleAndOnlyRefreshesDirectory() = runTest {
        val model = start()
        model.dispatch(AdminEvent.Begin(Action.Create))
        testScheduler.runCurrent()
        val secret = "Ejemplo-123"
        model.dispatch(AdminEvent.Submit(Action.Create, null, email, password = secret,
            confirmation = secret, role = NewAccountRole.Admin))
        testScheduler.runCurrent()
        assertEquals(listOf("admin-list-users", "admin-create-user", "admin-list-users"), remote.calls.map { it.first })
        assertEquals("admin", remote.calls[1].second.getValue("role").jsonPrimitive.content)
        assertTrue(model.state.value.notice!!.contains("Administrador creado"))
        assertEquals(Tab.Users, model.state.value.tab)
    }

    @Test fun rejectShortBlankLongAndDifferentPasswords() = runTest {
        val model = start()
        model.dispatch(AdminEvent.Begin(Action.Create))
        testScheduler.runCurrent()
        for ((secret, repeat) in listOf("" to "", "a".repeat(7) to "a".repeat(7), " ".repeat(10) to " ".repeat(10),
            "ñ".repeat(37) to "ñ".repeat(37), "Prueba-123" to "Prueba-124")) {
            model.dispatch(AdminEvent.Submit(Action.Create, null, email, password = secret, confirmation = repeat))
            testScheduler.runCurrent()
            assertNotNull(model.state.value.problem)
        }
        assertEquals(listOf("admin-list-users"), remote.calls.map { it.first })
    }

    @Test fun unexpectedRoleNeverAnnouncesAdminAccess() = runTest {
        remote.wrongRole = true
        val model = start()
        model.dispatch(AdminEvent.Begin(Action.Create))
        testScheduler.runCurrent()
        model.dispatch(AdminEvent.Submit(Action.Create, null, email, role = NewAccountRole.Admin,
            password = "Ejemplo123", confirmation = "Ejemplo123"))
        testScheduler.runCurrent()
        assertTrue(model.state.value.notice!!.contains("Verifica su rol"))
        assertEquals(1, remote.calls.count { it.first == "admin-create-user" })
    }

    @Test
    fun editOmitsUnchangedFields() = runTest {
        val model = begin(Action.Edit)
        model.dispatch(AdminEvent.Submit(Action.Edit, target))
        assertNotNull(model.state.value.problem)
        model.dispatch(AdminEvent.Submit(Action.Edit, target, name = "  Alex  "))
        testScheduler.runCurrent()
        assertEquals(buildJsonObject { put("user_id", target); put("display_name", "Alex") }, remote.calls.last().second)
        assertEquals("Perfil guardado.", model.state.value.notice)
    }

    @Test
    fun blockUpdatesFiltersAndDisablesPasswordReset() = runTest {
        val model = begin(Action.Block)
        assertEquals("status", remote.calls.last().second.getValue("action").jsonPrimitive.content)
        model.dispatch(AdminEvent.Submit(Action.Block, target))
        testScheduler.runCurrent()
        model.dispatch(AdminEvent.Begin(Action.Reset))
        assertNull(model.state.value.action)
        model.dispatch(AdminEvent.Navigate(Tab.Users, UserFilter.Blocked))
        model.dispatch(AdminEvent.Search("ALEX"))
        assertEquals(target, model.state.value.filtered.single().id)
    }

    @Test
    fun resetRequiresServerCheckAndAnExplicitSecondStep() = runTest {
        val model = begin(Action.Reset)
        assertEquals("check", remote.calls.last().second.getValue("action").jsonPrimitive.content)
        model.dispatch(AdminEvent.Submit(Action.Reset, target))
        testScheduler.runCurrent()
        assertEquals("check", remote.calls.last().second.getValue("action").jsonPrimitive.content)
        assertNotNull(model.state.value.problem)
        model.dispatch(AdminEvent.Submit(Action.Reset, target, password = "Ejemplo123", confirmation = "Otra12345"))
        testScheduler.runCurrent()
        assertEquals("check", remote.calls.last().second.getValue("action").jsonPrimitive.content)
        model.dispatch(AdminEvent.Submit(Action.Reset, target, password = "Ejemplo123", confirmation = "Ejemplo123"))
        testScheduler.runCurrent()
        assertEquals(buildJsonObject { put("user_id", target); put("action", "update"); put("password", "Ejemplo123") },
            remote.calls.last().second)
        assertEquals("Contraseña actualizada correctamente.", model.state.value.notice)
    }

    @Test
    fun logoutChecksSessionCountAndConfirmation() = runTest {
        val model = begin(Action.Logout)
        assertEquals(2, model.state.value.check?.sessions)
        model.dispatch(AdminEvent.Submit(Action.Logout, target, confirmation = "cerrar"))
        testScheduler.runCurrent()
        assertEquals(2, remote.calls.size)
        model.dispatch(AdminEvent.Submit(Action.Logout, target, confirmation = "CERRAR"))
        testScheduler.runCurrent()
        assertEquals("logout", remote.calls.last().second.getValue("action").jsonPrimitive.content)
        assertEquals("Sesiones cerradas: 2.", model.state.value.notice)
    }

    @Test
    fun filesPreventDeleteEvenWithConfirmation() = runTest {
        remote.files = true
        val model = begin(Action.Delete)
        model.dispatch(AdminEvent.Submit(Action.Delete, target, email, confirmation = "ELIMINAR"))
        testScheduler.runCurrent()
        assertEquals("preview", remote.calls.last().second.getValue("mode").jsonPrimitive.content)
        assertNotNull(model.state.value.problem)
    }

    @Test
    fun deleteRequiresMatchingTargetEmailAndExactWord() = runTest {
        val model = begin(Action.Delete)
        model.dispatch(AdminEvent.Submit(Action.Delete, "admin2", email, confirmation = "ELIMINAR"))
        model.dispatch(AdminEvent.Submit(Action.Delete, target, "other@example.com", confirmation = "ELIMINAR"))
        model.dispatch(AdminEvent.Submit(Action.Delete, target, email, confirmation = "borrar"))
        testScheduler.runCurrent()
        assertEquals(2, remote.calls.size)
        model.dispatch(AdminEvent.Submit(Action.Delete, target, email, confirmation = "ELIMINAR"))
        testScheduler.runCurrent()
        val payload = remote.calls.single { it.second["mode"]?.jsonPrimitive?.content == "delete" }.second
        assertEquals(email, payload.getValue("confirm_email").jsonPrimitive.content)
        assertNull(model.state.value.selected)
    }

    @Test
    fun canLoadAnotherPageWithoutDuplicatingUsers() = runTest {
        remote.paged = true
        val model = start()
        assertEquals(2, model.state.value.nextPage)
        model.dispatch(AdminEvent.LoadMore)
        testScheduler.runCurrent()
        assertNull(model.state.value.nextPage)
        assertEquals(PAGE_SIZE + 1, model.state.value.users.size)
        assertEquals("2", remote.calls.last().second.getValue("page").jsonPrimitive.content)
    }

    @Test
    fun filtersByRoleWithoutChangingStatusFilter() = runTest {
        val model = start()
        model.dispatch(AdminEvent.Navigate(Tab.Users, UserFilter.Enabled))
        model.dispatch(AdminEvent.FilterRole(RoleFilter.Admin))
        assertTrue(model.state.value.filtered.isNotEmpty())
        assertTrue(model.state.value.filtered.all { it.role == "admin" && it.blocked == false })
        model.dispatch(AdminEvent.FilterRole(RoleFilter.Patient))
        assertEquals(listOf(target), model.state.value.filtered.map { it.id })
        model.dispatch(AdminEvent.FilterRole(RoleFilter.All))
        assertEquals(UserFilter.Enabled, model.state.value.filter)
    }

    private inner class FakeRemote : AdminRemote {
        var role: String? = "admin"
        var deny = false
        var files = false
        var wrongRole = false
        var paged = false
        val calls = mutableListOf<Pair<String, JsonObject>>()
        override suspend fun role() = role
        override suspend fun post(function: String, body: JsonObject): JsonObject {
            calls += function to body
            if (deny) throw serverProblem(403, "forbidden")
            val action = body["action"]?.jsonPrimitive?.content
            return buildJsonObject {
                if ("user_id" in body) put("user_id", target)
                when (function) {
                    "admin-list-users" -> {
                        val page = body.getValue("page").jsonPrimitive.int
                        put("page", page)
                        putJsonArray("users") {
                            fun user(id: String, role: String?) = addJsonObject {
                                put("id", id)
                                put("email", if (id == target) email else "$id@example.com")
                                put("role", role)
                                put("blocked_in_pillbox", false)
                                put("last_sign_in_at", JsonNull)
                            }
                            user(target, "user")
                            if (paged && page == 2) user("extra", "user")
                            else {
                                user("self", "admin")
                                user("admin2", "admin")
                                user("missing-role", null)
                                if (paged) repeat(PAGE_SIZE - 4) { user("test$it", "user") }
                            }
                        }
                    }
                    "admin-create-user" -> {
                        put("created", true); put("review_required", false); put("id", "new-id")
                        put("email_confirmed", true)
                        put("role", if (wrongRole) "user" else body.getValue("role").jsonPrimitive.content)
                    }
                    "admin-update-user" -> put("result", "updated")
                    "admin-reset-password" -> {
                        put("action", action); put("email", email); put("blocked", false)
                        put("eligible", true); put("updated", action == "update")
                    }
                    "admin-block-user" -> {
                        put("email", email); put("action", action); put("blocked", action == "block")
                    }
                    "admin-force-logout" -> {
                        put("action", action); put("blocked", false); put("email", email)
                        if (action == "preview") put("session_count", 2) else put("closed", 2)
                    }
                    "admin-delete-user" -> {
                        val delete = body.getValue("mode").jsonPrimitive.content == "delete"
                        put("result", if (delete) "deleted" else "preview")
                        put("deleted", delete); put("storage_blocked", files); put("email", email)
                    }
                    else -> error("Función inesperada")
                }
            }
        }
    }
}
