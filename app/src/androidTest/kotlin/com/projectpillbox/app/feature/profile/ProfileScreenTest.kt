package com.projectpillbox.app.feature.profile

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.*
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import java.io.File
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.projectpillbox.app.feature.admin.*
import com.projectpillbox.app.feature.admin.presentation.AdminScreen
import com.projectpillbox.app.feature.patient.Page
import com.projectpillbox.app.feature.patient.PatientState
import com.projectpillbox.app.feature.patient.presentation.PatientScreen
import com.projectpillbox.app.feature.profile.presentation.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ProfileScreenTest {
    @get:Rule val compose = createComposeRule()
    private val email = "demo@example.com"

    private fun account(admin: Boolean) {
        compose.setContent {
            var open by remember { mutableStateOf(false) }
            CompositionLocalProvider(LocalAccountProfile provides AccountProfile("Ana Gómez", open = { open = true })) {
                if (open) ProfilePage(ProfileEditorState(saved = PersonalProfile()), email) {}
                else if (admin) AdminScreen(AdminState("me", email, access = Access.Admin, tab = Tab.Account)) {}
                else PatientScreen(PatientState(email, ready = true, page = Page.Profile)) {}
            }
        }
        compose.onNodeWithText("Ana Gómez").assertExists()
        compose.onNodeWithText("Mi perfil").performScrollTo().performClick()
        compose.onNodeWithText("Fecha de nacimiento").assertExists()
        compose.onNodeWithText("Género").assertExists()
        compose.onNodeWithText("Guardar cambios").assertIsNotEnabled()
    }

    @Test fun patientCanOpenProfile() = account(false)
    @Test fun administratorCanOpenOwnProfile() = account(true)

    @Test fun editFieldsAndClearDate() {
        var result: PersonalInfo? = null
        compose.setContent {
            var editor by remember {
                mutableStateOf(ProfileEditorState(saved = PersonalProfile(
                    PersonalInfo(birthDate = LocalDate.of(1990, 1, 1)))))
            }
            ProfilePage(editor, email) { event ->
                when (event) {
                    is ProfileAction.Edit -> editor = editor.copy(draft = event.value)
                    ProfileAction.Save -> result = editor.draft
                    else -> error("Operación no esperada")
                }
            }
        }
        compose.onNodeWithText("Nombre").performScrollTo().performTextInput("Ana")
        compose.onNodeWithText("Apellido").performScrollTo().performTextInput("Gómez")
        compose.onNodeWithContentDescription("Quitar fecha de nacimiento").performScrollTo().performClick()
        compose.onNodeWithText("Elegir opción").performScrollTo().performClick()
        compose.onNodeWithText("Prefiero no decirlo").performScrollTo().performClick()
        compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
        assertEquals(PersonalInfo("Ana", "Gómez", null, Gender.Private), result)
    }

    @Test fun photoSelectionOffersGalleryCameraAndRemove() {
        val actions = mutableListOf<ProfileAction>()
        compose.setContent {
            ProfilePage(ProfileEditorState(saved = PersonalProfile(avatarPath = "demo/photo.jpg")),
                email, actions::add)
        }
        for (label in listOf("Elegir de la galería", "Tomar una foto", "Quitar foto")) {
            compose.onNodeWithText("Cambiar foto").performScrollTo().performClick()
            compose.onNodeWithText(label).performClick()
        }
        assertEquals(listOf(ProfileAction.Gallery, ProfileAction.Camera, ProfileAction.Remove), actions)
    }

    @Test fun selectedPhotoDoesNotExposeCameraMetadata() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val source = File.createTempFile("profile-meta-", ".jpg", ctx.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(220, 180, Bitmap.Config.ARGB_8888)
            source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            ExifInterface(source).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setAttribute(ExifInterface.TAG_MODEL, "Dispositivo ficticio")
                setLatLong(12.0, 23.0)
                saveAttributes()
            }
            assertNotNull(ExifInterface(source).latLong)
            val bytes = AvatarImage.encode { source.inputStream() }
            val saved = ExifInterface(bytes.inputStream())
            assertNull(saved.latLong)
            assertNull(saved.getAttribute(ExifInterface.TAG_MODEL))
            // AndroidX devuelve ORIENTATION_UNDEFINED si no había orientación en el archivo.
            assertEquals(ExifInterface.ORIENTATION_UNDEFINED,
                saved.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED))
            assertEquals(180, AvatarImage.decode(bytes).width)
        } finally {
            source.delete()
        }
    }

    @Test fun photoIsResizedAndConvertedToJpeg() {
        val original = Bitmap.createBitmap(1000, 800, Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.BLUE)
        val image = ByteArrayOutputStream()
        original.compress(Bitmap.CompressFormat.PNG, 100, image)
        val bytes = AvatarImage.encode { image.toByteArray().inputStream() }
        assertTrue(bytes.size < 5_000_000)
        assertEquals(0xff, bytes[0].toInt() and 0xff)
        assertEquals(0xd8, bytes[1].toInt() and 0xff)
        val decoded = AvatarImage.decode(bytes)
        assertEquals(512, decoded.width)
        assertEquals(512, decoded.height)
        assertTrue(runCatching { AvatarImage.encode { byteArrayOf(0, 1).inputStream() } }.isFailure)
    }
}
