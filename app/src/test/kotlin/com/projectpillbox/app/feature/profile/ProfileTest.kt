package com.projectpillbox.app.feature.profile

import com.projectpillbox.app.feature.profile.data.ProfileRepository
import com.projectpillbox.app.feature.profile.data.ProfileStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ProfileTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val info = PersonalInfo("María José", "Pérez Ruiz", LocalDate.of(1994, 4, 1), Gender.Female)
    private val prior = PersonalProfile(info, avatarPath = "owner/old.jpg", version = "one")

    @Test fun namesAndOptionalFields() {
        assertEquals("María José Pérez Ruiz", info.fullName)
        assertEquals("María José", info.copy(firstName = " María José ").normalized().firstName)
        assertNull(PersonalInfo().problem(today))
        assertNull(info.copy(gender = null, birthDate = null).problem(today))
        assertNotNull(info.copy(firstName = "   ").problem(today))
        assertNotNull(info.copy(firstName = "a".repeat(101)).problem(today))
        assertNotNull(info.copy(lastName = "al\tgo").problem(today))
    }

    @Test fun rejectsFutureBirthDates() {
        assertNull(info.copy(birthDate = today).problem(today))
        assertNotNull(info.copy(birthDate = today.plusDays(1)).problem(today))
    }

    private inner class Store : ProfileStore {
        override val owner = "owner"
        val calls = mutableListOf<String>()
        var current = prior
        var offline = false
        var failUpload = false
        var failDelete = false
        override suspend fun load() = current
        override suspend fun download(path: String) = byteArrayOf(2)
        override suspend fun upload(path: String, bytes: ByteArray) {
            calls += "upload:$path"
            check(!failUpload)
        }
        override suspend fun remove(path: String) {
            calls += "remove:$path"
            check(!failDelete)
        }
        override suspend fun write(previous: PersonalProfile, info: PersonalInfo, path: String?): PersonalProfile {
            calls += "write"
            if (current.version != previous.version) throw ProfileChanged()
            current = previous.copy(info = info, avatarPath = path, version = "two")
            check(!offline)
            return current
        }
    }

    @Test fun replacingPhotoOnlyDeletesOldFileAfterSave() = runTest {
        val store = Store()
        val result = ProfileRepository(store).save(prior, info, PhotoChange.Replace(byteArrayOf(1, 2)))
        val path = result.profile.avatarPath!!
        assertTrue(path.matches(Regex("owner/profile-[0-9a-f-]{36}[.]jpg")))
        assertEquals(listOf("upload:$path", "write", "remove:owner/old.jpg"), store.calls)
        assertFalse(result.cleanupPending)
    }

    @Test fun editingPersonalFieldsKeepsThePrivatePhoto() = runTest {
        val store = Store()
        val result = ProfileRepository(store).save(prior, info.copy(gender = Gender.Private), PhotoChange.Keep)
        assertEquals(prior.avatarPath, result.profile.avatarPath)
        assertEquals(listOf("write"), store.calls)
    }

    @Test fun removePhotoKeepsOtherFields() = runTest {
        val store = Store()
        val result = ProfileRepository(store).save(prior, info, PhotoChange.Remove)
        assertNull(result.profile.avatarPath)
        assertEquals(info, result.profile.info)
        assertEquals(listOf("write", "remove:owner/old.jpg"), store.calls)
    }

    @Test fun failedUploadDoesNotReplaceSavedAvatar() = runTest {
        val store = Store().apply { failUpload = true }
        val result = runCatching { ProfileRepository(store).save(prior, info, PhotoChange.Replace(byteArrayOf(1))) }
        assertTrue(result.isFailure)
        assertEquals(prior, store.current)
        assertEquals(1, store.calls.size)
    }

    @Test fun concurrentEditDiscardsOnlyOurNewUpload() = runTest {
        val store = Store().apply { current = prior.copy(version = "another", avatarPath = "another.jpg") }
        val result = runCatching { ProfileRepository(store).save(prior, info, PhotoChange.Replace(byteArrayOf(1))) }
        assertTrue(result.exceptionOrNull() is ProfileChanged)
        assertEquals("remove:" + store.calls.first().substringAfter(':'), store.calls.last())
        assertEquals("another.jpg", store.current.avatarPath)
    }

    @Test fun lostWriteResponseDoesNotDeleteNewPhotoOrRepeatWrite() = runTest {
        val store = Store().apply { offline = true }
        val result = ProfileRepository(store).save(prior, info, PhotoChange.Replace(byteArrayOf(4)))
        assertEquals(store.current, result.profile)
        assertEquals(1, store.calls.count { it == "write" })
        assertEquals("remove:owner/old.jpg", store.calls.last())
    }

    @Test fun failedCleanupStillConfirmsProfileChange() = runTest {
        val store = Store().apply { failDelete = true }
        val result = ProfileRepository(store).save(prior, info, PhotoChange.Remove)
        assertTrue(result.cleanupPending)
        assertNull(store.current.avatarPath)
    }
}
