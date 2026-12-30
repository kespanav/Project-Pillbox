package com.projectpillbox.app.feature.auth.data

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import android.content.Context
import com.projectpillbox.app.feature.auth.SessionAccess
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal sealed interface Session {
    data object Loading : Session
    data object SignedOut : Session
    data object RefreshFailed : Session
    data class Restricted(val reason: SessionAccess) : Session
    data class Active(val email: String, val id: String = "") : Session
}

internal interface AuthRepository {
    val sessions: Flow<Session>
    suspend fun signIn(email: String, password: String)
    suspend fun registerAndCheckConfirmation(name: String, email: String, password: String): Boolean
    suspend fun signOut()
    suspend fun sessionAccess(): SessionAccess = SessionAccess.Active
    suspend fun pendingNotice(): SessionAccess? = null
    suspend fun discardSession() = signOut()
}

internal class SupabaseAuthRepository(
    private val auth: Auth,
    private val client: SupabaseClient,
    context: Context,
    private val onSignedOut: () -> Unit = {},
) : AuthRepository {
    private val prefs = context.applicationContext.getSharedPreferences("pillbox_session_notice", Context.MODE_PRIVATE)
    private fun decode(value: String?) = when (value) {
        "active" -> SessionAccess.Active
        "closed" -> SessionAccess.Closed
        "blocked" -> SessionAccess.Blocked
        else -> SessionAccess.Invalid
    }

    override suspend fun sessionAccess(): SessionAccess {
        val token = auth.currentAccessTokenOrNull()
        val result = Json.parseToJsonElement(client.postgrest.rpc("pillbox_session_status").data).jsonObject
        val status = decode(result["status"]?.jsonPrimitive?.contentOrNull)
        if (status == SessionAccess.Active) {
            val ticket = result["ticket"]?.jsonPrimitive?.contentOrNull
            check(!ticket.isNullOrBlank())
            if (token != null && token == auth.currentAccessTokenOrNull())
                prefs.edit().putString("ticket", ticket).apply()
        }
        return status
    }

    private suspend fun notice(): SessionAccess? {
        val ticket = prefs.getString("ticket", null) ?: return null
        return try {
            val data = client.postgrest.rpc("pillbox_session_notice", buildJsonObject { put("p_ticket", ticket) }).data
            val status = decode(Json.parseToJsonElement(data).jsonPrimitive.contentOrNull)
            prefs.edit().remove("ticket").apply()
            status.takeIf { it == SessionAccess.Closed || it == SessionAccess.Blocked }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    override suspend fun pendingNotice(): SessionAccess? =
        if (auth.currentSessionOrNull() == null) notice() else null

    override val sessions: Flow<Session> = auth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Authenticated -> Session.Active(status.session.user?.email.orEmpty(), status.session.user?.id.orEmpty())
            is SessionStatus.NotAuthenticated -> {
                onSignedOut()
                notice()?.let { Session.Restricted(it) } ?: Session.SignedOut
            }
            is SessionStatus.Initializing -> Session.Loading
            is SessionStatus.RefreshFailure -> notice()?.let { Session.Restricted(it) } ?: Session.RefreshFailed
        }
    }

    override suspend fun signIn(email: String, password: String) {
        auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    override suspend fun registerAndCheckConfirmation(name: String, email: String, password: String): Boolean {
        val pending = auth.signUpWith(Email) {
            this.email = email
            this.password = password
            data = buildJsonObject { put("full_name", name) }
        }
        // Sin confirmación, Supabase inicia sesión y devuelve null.
        return pending != null
    }

    override suspend fun signOut() {
        prefs.edit().remove("ticket").apply()
        auth.signOut(SignOutScope.LOCAL)
        onSignedOut()
    }

    override suspend fun discardSession() {
        prefs.edit().remove("ticket").apply()
        try { auth.clearSession() } finally { onSignedOut() }
    }
}
