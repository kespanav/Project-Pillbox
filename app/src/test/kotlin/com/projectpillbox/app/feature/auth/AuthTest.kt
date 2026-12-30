package com.projectpillbox.app.feature.auth

import androidx.lifecycle.viewModelScope
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.auth.data.AuthRepository
import com.projectpillbox.app.feature.auth.data.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AuthTest {
    private val dispatcher = StandardTestDispatcher()
    private val account = "alex@example.com"
    private val api = FakeRepository()
    private lateinit var model: AuthViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        model = AuthViewModel(api)
        dispatcher.scheduler.runCurrent()
    }

    @After
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun validatesRegistrationBeforeSubmission() {
        assertEquals(Field.Name, validate(true, " ", account, "12345678", "12345678")?.field)
        assertEquals(Field.Email, validate(true, "Alex", "a@.com", "12345678", "12345678")?.field)
        assertEquals(Field.Password, validate(true, "Alex", account, "1234567", "1234567")?.field)
        assertEquals(Field.Repeat, validate(true, "Alex", account, "12345678", "different")?.field)
        assertNull(validate(true, "Alex", "  $account ", "12345678", "12345678"))
    }

    @Test
    fun loginDoesNotApplyNewPasswordRulesToExistingAccounts() {
        assertNull(validate(false, "", account, "123456", ""))
        assertEquals(Field.Password, validate(false, "", account, "", "")?.field)
    }

    @Test
    fun registrationWithConfirmationEnabledReturnsToLoginWithoutConfirmationPage() {
        model.switchPage(account)
        assertEquals(AuthPage.Register, model.state.value.page)
        model.submit("Alex", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthState(AuthPage.Login, account), model.state.value)
    }

    @Test
    fun registrationWithImmediateSessionOpensAccount() {
        api.needsConfirmation = false
        model.switchPage(account)
        model.submit("Alex", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthState(AuthPage.SignedIn, account), model.state.value)
    }

    @Test
    fun doubleTapStartsOneLoginAndUserCanSignOut() {
        model.submit("", account, "password")
        assertTrue(model.state.value.busy)
        model.submit("", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(1, api.attempts)
        assertEquals(AuthPage.SignedIn, model.state.value.page)
        model.signOut()
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthState(AuthPage.Login), model.state.value)
    }

    @Test
    fun offlineFailureRestoresForm() {
        api.offline = true
        model.submit("", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthState(AuthPage.Login, error = R.string.no_connection), model.state.value)
        model.clearError()
        assertNull(model.state.value.error)
    }

    @Test
    fun followsRestoredAndExpiredSessions() {
        api.sessions.value = Session.Active(account)
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthPage.SignedIn, model.state.value.page)
        api.sessions.value = Session.SignedOut
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthPage.Login, model.state.value.page)
    }

    @Test
    fun administratorLogoutShowsNoticeAndAllowsNewSession() {
        model.submit("", account, "password")
        dispatcher.scheduler.runCurrent()
        api.access = SessionAccess.Closed
        dispatcher.scheduler.advanceTimeBy(5_000)
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthPage.Login, model.state.value.page)
        assertEquals(SessionAccess.Closed, model.state.value.accessNotice)
        model.clearError()
        api.access = SessionAccess.Active
        model.submit("", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthPage.SignedIn, model.state.value.page)
    }

    @Test
    fun blockedPatientCannotEnterUntilUnblocked() {
        api.access = SessionAccess.Blocked
        model.submit("", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthPage.Login, model.state.value.page)
        assertEquals(SessionAccess.Blocked, model.state.value.accessNotice)
        model.clearError()
        model.submit("", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(SessionAccess.Blocked, model.state.value.accessNotice)
        model.clearError()
        api.access = SessionAccess.Active
        model.submit("", account, "password")
        dispatcher.scheduler.runCurrent()
        assertEquals(AuthPage.SignedIn, model.state.value.page)
    }

    @Test
    fun missingConfigurationNeverSimulatesSuccess() {
        val missing = AuthViewModel(null)
        missing.submit("", account, "password")
        assertEquals(AuthState(AuthPage.Login, error = R.string.no_configuration), missing.state.value)
    }

    private class FakeRepository : AuthRepository {
        override val sessions = MutableStateFlow<Session>(Session.SignedOut)
        var attempts = 0
        var needsConfirmation = true
        var offline = false
        var access = SessionAccess.Active
        override suspend fun sessionAccess() = access
        override suspend fun signIn(email: String, password: String) {
            attempts++
            if (offline) throw IOException()
            sessions.value = Session.Active(email)
        }

        override suspend fun registerAndCheckConfirmation(name: String, email: String, password: String): Boolean {
            if (!needsConfirmation) sessions.value = Session.Active(email)
            return needsConfirmation
        }

        override suspend fun signOut() {
            sessions.value = Session.SignedOut
        }
    }
}
