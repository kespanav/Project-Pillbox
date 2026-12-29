package com.projectpillbox.app.feature.profile

import java.time.LocalDate
import java.time.ZoneId

internal enum class Gender(val code: String, val label: String) {
    Female("female", "Femenino"), Male("male", "Masculino"),
    NonBinary("non_binary", "No binario"), Other("other", "Otro"),
    Private("prefer_not_to_say", "Prefiero no decirlo"),
}

internal data class PersonalInfo(
    val firstName: String = "",
    val lastName: String = "",
    val birthDate: LocalDate? = null,
    val gender: Gender? = null,
) {
    val fullName get() = listOf(firstName.trim(), lastName.trim()).filter(String::isNotBlank).joinToString(" ")
    fun normalized() = copy(firstName = firstName.trim(), lastName = lastName.trim())

    fun problem(today: LocalDate): String? = when {
        firstName.isBlank() && lastName.isNotBlank() -> "Escribe tu nombre para guardar el apellido."
        firstName.trim().length > 100 || lastName.trim().length > 100 ->
            "El nombre y el apellido admiten hasta 100 caracteres cada uno."
        firstName.any(Char::isISOControl) || lastName.any(Char::isISOControl) ->
            "Revisa los caracteres del nombre y del apellido."
        birthDate != null && (birthDate.year < 1 || birthDate > today) ->
            "Elige una fecha de nacimiento válida que no sea futura."
        else -> null
    }
}

internal data class PersonalProfile(
    val info: PersonalInfo = PersonalInfo(),
    val zone: ZoneId = ZoneId.systemDefault(),
    val avatarPath: String? = null,
    val version: String? = null,
    val displayName: String = info.fullName,
)

internal sealed interface PhotoChange {
    data object Keep : PhotoChange
    data object Remove : PhotoChange
    class Replace(val jpeg: ByteArray) : PhotoChange
}

internal class ProfileChanged : Exception()
internal data class SaveResult(val profile: PersonalProfile, val cleanupPending: Boolean = false)
