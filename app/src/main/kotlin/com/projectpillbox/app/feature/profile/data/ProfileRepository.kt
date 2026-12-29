package com.projectpillbox.app.feature.profile.data

import com.projectpillbox.app.feature.profile.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal interface ProfileStore {
    val owner: String
    suspend fun load(): PersonalProfile
    suspend fun write(previous: PersonalProfile, info: PersonalInfo, path: String?): PersonalProfile
    suspend fun download(path: String): ByteArray
    suspend fun upload(path: String, bytes: ByteArray)
    suspend fun remove(path: String)
}

internal class ProfileRepository(private val store: ProfileStore) {
    suspend fun load() = store.load()
    suspend fun photo(path: String) = store.download(path)

    private suspend fun discard(path: String): Boolean = try {
        store.remove(path)
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    suspend fun save(previous: PersonalProfile, draft: PersonalInfo, change: PhotoChange): SaveResult {
        require(draft.problem(LocalDate.now(previous.zone)) == null)
        val info = draft.normalized()
        val target = when (change) {
            PhotoChange.Keep -> previous.avatarPath
            PhotoChange.Remove -> null
            is PhotoChange.Replace -> {
                require(change.jpeg.size in 1..5_000_000)
                val path = "${store.owner}/profile-${UUID.randomUUID()}.jpg"
                store.upload(path, change.jpeg)
                path
            }
        }
        // Nunca sobrescribimos la foto actual antes de confirmar la escritura del perfil.
        val saved = try {
            store.write(previous, info, target)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Una respuesta perdida no significa que el servidor canceló la escritura.
            val latest = try {
                store.load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw error
            }
            if (change is PhotoChange.Replace && target != null && latest.avatarPath != target &&
                (error is ProfileChanged || latest.version != previous.version)) discard(target)
            if (latest.version != previous.version && latest.info == info && latest.avatarPath == target) latest
            else if (latest.version != previous.version) throw ProfileChanged()
            else throw error
        }
        val old = previous.avatarPath
        val pending = old != null && old != saved.avatarPath && !discard(old)
        return SaveResult(saved, pending)
    }
}

private fun JsonObject.value(name: String): String? = this[name]?.jsonPrimitive?.contentOrNull

internal class SupabaseProfileStore(private val client: SupabaseClient, override val owner: String) : ProfileStore {
    private val fields = Columns.list("user_id", "display_name", "first_name", "last_name", "time_zone",
        "birth_date", "gender", "avatar_path", "profile_version")

    private fun current() = client.auth.currentUserOrNull().also {
        check(owner.isNotBlank() && it?.id == owner)
    }

    private fun profiles() = client.from("profiles").also { current() }
    private fun avatars(path: String) = client.storage.from("avatars").also {
        current()
        require(path.startsWith("$owner/") && path.substringAfter('/').matches(Regex("profile-[a-f0-9-]{36}[.]jpg")))
    }

    private fun decode(row: JsonObject?): PersonalProfile {
        check(row == null || row.value("user_id") == owner)
        val fallback = (current()?.userMetadata?.get("full_name") as? JsonPrimitive)?.contentOrNull.orEmpty()
        val display = row?.value("display_name")?.trim() ?: row?.value("first_name") ?: fallback
        // Un nombre anterior puede ser compuesto. Dejar que su titular separe los apellidos.
        val info = PersonalInfo(
            firstName = row?.value("first_name") ?: display,
            lastName = row?.value("last_name").orEmpty(),
            birthDate = row?.value("birth_date")?.let(LocalDate::parse),
            gender = Gender.entries.find { it.code == row?.value("gender") },
        )
        return PersonalProfile(info, row?.value("time_zone")?.let(ZoneId::of) ?: ZoneId.systemDefault(),
            row?.value("avatar_path"), row?.let { requireNotNull(it.value("profile_version")) },
            display.ifBlank { info.fullName })
    }

    override suspend fun load(): PersonalProfile {
        val row = profiles().select(fields) {
            filter { eq("user_id", owner) }
        }.decodeList<JsonObject>().singleOrNull()
        return decode(row)
    }

    override suspend fun write(previous: PersonalProfile, info: PersonalInfo, path: String?): PersonalProfile {
        val values = buildJsonObject {
            if (previous.version == null) {
                put("user_id", owner)
                put("time_zone", previous.zone.id)
            }
            if (previous.version == null || info.fullName != previous.info.fullName) {
                put("display_name", info.fullName)
            }
            put("first_name", info.firstName.ifBlank { null })
            put("last_name", info.lastName.ifBlank { null })
            put("birth_date", info.birthDate?.toString())
            put("gender", info.gender?.code)
            put("avatar_path", path)
        }
        val response = if (previous.version == null) {
            profiles().insert(values) { select(fields); noRetry() }
        } else {
            profiles().update(body = values) {
                filter { eq("user_id", owner); eq("profile_version", previous.version) }
                select(fields)
                noRetry()
            }
        }
        val row = response.decodeList<JsonObject>().singleOrNull() ?: throw ProfileChanged()
        return decode(row)
    }

    override suspend fun download(path: String) = avatars(path).downloadAuthenticated(path)
    override suspend fun upload(path: String, bytes: ByteArray) {
        avatars(path).upload(path, bytes) { contentType = ContentType.Image.JPEG }
    }
    override suspend fun remove(path: String) = avatars(path).delete(path)
}
