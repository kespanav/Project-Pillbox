package com.projectpillbox.app.feature.auth

import androidx.annotation.StringRes
import com.projectpillbox.app.R

internal enum class AuthPage { Loading, Login, Register, Confirm, SignedIn }
internal enum class SessionAccess { Active, Closed, Blocked, Invalid }

internal data class AuthState(
    val page: AuthPage = AuthPage.Loading,
    val email: String = "",
    val busy: Boolean = false,
    @param:StringRes val error: Int? = null,
    val userId: String = "",
    val accessNotice: SessionAccess? = null,
)

internal enum class Field { Name, Email, Password, Repeat }

internal data class InvalidField(val field: Field, @param:StringRes val message: Int)

private val emailPattern = Regex("""[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+""")

internal fun validate(
    register: Boolean,
    name: String,
    email: String,
    password: String,
    repeat: String,
): InvalidField? = when {
    register && name.isBlank() -> InvalidField(Field.Name, R.string.invalid_name)
    !emailPattern.matches(email.trim()) -> InvalidField(Field.Email, R.string.invalid_email)
    password.isEmpty() -> InvalidField(Field.Password, R.string.empty_password)
    register && password.length < 8 -> InvalidField(Field.Password, R.string.short_password)
    register && password != repeat -> InvalidField(Field.Repeat, R.string.different_passwords)
    else -> null
}
