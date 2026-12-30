package com.projectpillbox.app.feature.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.auth.data.AuthRepository
import com.projectpillbox.app.feature.auth.data.Session
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.exceptions.HttpRequestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

internal class AuthViewModel(private val repository: AuthRepository?) : ViewModel() {
    private val mutableState = MutableStateFlow(AuthState())
    val state = mutableState.asStateFlow()

    init {
        if (repository == null) {
            mutableState.value = AuthState(AuthPage.Login)
        } else {
            viewModelScope.launch {
                repository.sessions.collect { session ->
                    when (session) {
                        Session.Loading -> Unit
                        Session.SignedOut -> {
                            if (state.value.page != AuthPage.Login || state.value.accessNotice == null && state.value.error == null)
                                mutableState.value = AuthState(AuthPage.Login)
                        }
                        Session.RefreshFailed -> mutableState.value =
                            AuthState(AuthPage.Login, error = R.string.no_connection)
                        is Session.Restricted -> restrict(session.reason)
                        is Session.Active -> {
                            if (state.value.page == AuthPage.SignedIn && state.value.userId == session.id) {
                                // Una renovación del token no debe descartar la pantalla actual.
                                continueSession(session, initial = false)
                            } else {
                                continueSession(session, initial = true)
                            }
                        }
                    }
                }
            }
            viewModelScope.launch {
                while (isActive) {
                    delay(5_000)
                    val current = state.value
                    if (current.page == AuthPage.SignedIn && !current.busy) {
                        continueSession(Session.Active(current.email, current.userId), initial = false)
                    } else if (current.page == AuthPage.Login && !current.busy && current.accessNotice == null) {
                        repository.pendingNotice()?.let { reason ->
                            if (state.value.page == AuthPage.Login && !state.value.busy) restrict(reason)
                        }
                    }
                }
            }
        }
    }

    private suspend fun continueSession(session: Session.Active, initial: Boolean) {
        val api = repository ?: return
        if (initial) mutableState.value = AuthState(AuthPage.Loading, session.email, busy = true)
        val result = try { api.sessionAccess() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            if (initial) {
                mutableState.value = AuthState(AuthPage.Login, session.email, error = R.string.session_check_failed)
                api.discardSession()
            }
            return
        }
        if (!initial && (state.value.page != AuthPage.SignedIn || state.value.userId != session.id)) return
        when (result) {
            SessionAccess.Active -> if (initial) {
                mutableState.value = AuthState(AuthPage.SignedIn, session.email, userId = session.id)
            }
            SessionAccess.Closed, SessionAccess.Blocked -> restrict(result)
            SessionAccess.Invalid -> {
                mutableState.value = AuthState(AuthPage.Login, session.email, error = R.string.no_access)
                api.discardSession()
            }
        }
    }

    private suspend fun restrict(reason: SessionAccess) {
        mutableState.value = AuthState(AuthPage.Login, state.value.email, accessNotice = reason)
        repository?.discardSession()
    }

    fun switchPage(email: String) {
        val current = state.value
        if (current.busy) return
        val page = when (current.page) {
            AuthPage.Login -> AuthPage.Register
            AuthPage.Register, AuthPage.Confirm -> AuthPage.Login
            else -> return
        }
        mutableState.value = AuthState(page, email)
    }

    fun clearError() {
        if (state.value.error != null || state.value.accessNotice != null)
            mutableState.update { it.copy(error = null, accessNotice = null) }
    }

    fun submit(name: String, email: String, password: String) {
        val page = state.value.page
        if (page != AuthPage.Login && page != AuthPage.Register) return
        request { api ->
            if (page == AuthPage.Login) {
                api.signIn(email, password)
            } else if (api.registerAndCheckConfirmation(name, email, password)) {
                // Supabase Auth email confirmation should be disabled for direct registration.
                mutableState.value = AuthState(AuthPage.Login, email)
            }
        }
    }

    fun signOut() {
        if (state.value.page == AuthPage.SignedIn) request { it.signOut() }
    }

    private fun request(operation: suspend (AuthRepository) -> Unit) {
        if (state.value.busy) return
        if (repository == null) {
            mutableState.update { it.copy(error = R.string.no_configuration) }
            return
        }
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                operation(repository)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is AuthRestException && error.errorCode == AuthErrorCode.UserBanned) {
                    restrict(SessionAccess.Blocked)
                } else mutableState.update { it.copy(error = authMessage(error)) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}

@StringRes
private fun authMessage(error: Exception): Int = when (error) {
    is AuthRestException -> when (error.errorCode) {
        AuthErrorCode.InvalidCredentials -> R.string.invalid_credentials
        AuthErrorCode.EmailNotConfirmed -> R.string.unconfirmed
        AuthErrorCode.UserBanned -> R.string.no_access
        AuthErrorCode.SignupDisabled, AuthErrorCode.EmailProviderDisabled,
        AuthErrorCode.EmailAddressNotAuthorized -> R.string.unavailable
        AuthErrorCode.EmailAddressInvalid -> R.string.invalid_email
        AuthErrorCode.WeakPassword -> R.string.weak_password
        AuthErrorCode.OverEmailSendRateLimit, AuthErrorCode.OverRequestRateLimit -> R.string.rate_limited
        AuthErrorCode.UserAlreadyExists, AuthErrorCode.EmailExists -> R.string.invalid_signup
        else -> if (error.statusCode == 429) R.string.rate_limited else R.string.auth_failed
    }
    is IOException, is HttpRequestException -> R.string.no_connection
    else -> R.string.auth_failed
}
