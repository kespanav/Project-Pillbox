package com.projectpillbox.app.feature.auth.data

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal sealed interface Session {
    data object Loading : Session
    data object SignedOut : Session
    data object RefreshFailed : Session
    data class Active(val email: String, val id: String = "") : Session
}

internal interface AuthRepository {
    val sessions: Flow<Session>
    suspend fun signIn(email: String, password: String)
    suspend fun registerAndCheckConfirmation(name: String, email: String, password: String): Boolean
    suspend fun signOut()
}

internal class SupabaseAuthRepository(
    private val auth: Auth,
    private val onSignedOut: () -> Unit = {},
) : AuthRepository {
    override val sessions: Flow<Session> = auth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Authenticated -> Session.Active(status.session.user?.email.orEmpty(), status.session.user?.id.orEmpty())
            is SessionStatus.NotAuthenticated -> Session.SignedOut.also { onSignedOut() }
            is SessionStatus.Initializing -> Session.Loading
            is SessionStatus.RefreshFailure -> Session.RefreshFailed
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
        auth.signOut(SignOutScope.LOCAL)
        onSignedOut()
    }
}
