package com.projectpillbox.app.feature.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.projectpillbox.app.feature.admin.Access
import com.projectpillbox.app.feature.admin.presentation.Coral
import com.projectpillbox.app.feature.admin.presentation.SectionTitle
import com.projectpillbox.app.feature.auth.AuthState
import com.projectpillbox.app.feature.auth.presentation.Teal
import com.projectpillbox.app.feature.auth.presentation.AppBackground
import com.projectpillbox.app.feature.auth.presentation.AppSurface
import com.projectpillbox.app.feature.profile.data.ProfileRepository
import com.projectpillbox.app.feature.profile.data.SupabaseProfileStore
import com.projectpillbox.app.feature.profile.presentation.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDate

@Composable
internal fun ProfileHost(client: SupabaseClient, auth: AuthState, access: Access, content: @Composable () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val repo = remember(client, auth.userId) { ProfileRepository(SupabaseProfileStore(client, auth.userId)) }
    var editor by remember { mutableStateOf(ProfileEditorState()) }
    var account by remember { mutableStateOf(AccountProfile()) }
    var show by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val allowed = access == Access.User || access == Access.Admin
    val denied = access == Access.Error || access == Access.Denied

    fun refresh() {
        if (editor.busy) return
        editor = ProfileEditorState(busy = true)
        scope.launch {
            try {
                val row = repo.load()
                val photo = row.avatarPath?.let { path ->
                    try {
                        val bytes = repo.photo(path)
                        withContext(Dispatchers.Default) { AvatarImage.decode(bytes).asImageBitmap() }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) { null }
                }
                account = AccountProfile(row.displayName, photo)
                editor = ProfileEditorState(saved = row, avatar = photo,
                    error = if (row.avatarPath != null && photo == null)
                        "No se pudo mostrar la foto. Puedes conservarla o elegir otra." else null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val missingColumns = error is RestException && (error.error.contains("42703") ||
                    error.error.contains("PGRST204") || error.error.contains("profile_version") ||
                    error.error.contains("first_name"))
                editor = ProfileEditorState(error = if (missingColumns) "Falta activar Mi perfil en Supabase."
                    else "No se pudo cargar tu perfil. Comprueba la conexión y vuelve a intentarlo.")
            }
        }
    }

    LaunchedEffect(allowed) {
        if (allowed && !show && editor.saved == null) refresh()
    }
    LaunchedEffect(denied) {
        if (denied) { show = false; discard = false; editor = ProfileEditorState(); account = AccountProfile() }
    }

    fun prepare(uri: Uri, file: File? = null) {
        editor = editor.copy(busy = true, error = null, message = null)
        scope.launch {
            try {
                val (bytes, image) = withContext(Dispatchers.IO) {
                    val bytes = AvatarImage.prepare(ctx.contentResolver, uri)
                    bytes to AvatarImage.decode(bytes).asImageBitmap()
                }
                editor = editor.copy(change = PhotoChange.Replace(bytes), avatar = image, busy = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                editor = editor.copy(busy = false, error = "No se pudo leer la foto. Elige otra imagen.")
            } finally {
                file?.delete()
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && show && !denied) prepare(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraFile
        cameraFile = null
        if (ok && file != null && show && !denied) prepare(Uri.fromFile(file), file) else file?.delete()
    }
    DisposableEffect(Unit) { onDispose { cameraFile?.delete() } }

    fun save() {
        val saved = editor.saved ?: return
        val problem = editor.draft.problem(LocalDate.now(saved.zone))
        if (problem != null) { editor = editor.copy(error = problem); return }
        val request = editor
        editor = editor.copy(busy = true, message = null, error = null)
        scope.launch {
            try {
                val result = repo.save(saved, request.draft, request.change)
                account = AccountProfile(result.profile.displayName, request.avatar)
                editor = ProfileEditorState(saved = result.profile, avatar = request.avatar,
                    message = "Perfil actualizado.",
                    error = if (result.cleanupPending) "La foto anterior sigue en tu carpeta privada. No se pudo eliminar." else null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ProfileChanged) {
                editor = editor.copy(busy = false, conflict = true,
                    error = "Tu perfil cambió en otra sesión. Vuelve a cargarlo antes de editar.")
            } catch (_: Exception) {
                editor = editor.copy(busy = false, error = "No se pudo confirmar el cambio. Revisa tu conexión y vuelve a intentarlo.")
            }
        }
    }

    fun close() {
        if (editor.busy) return
        if (editor.dirty) discard = true else show = false
    }
    fun send(event: ProfileAction) {
        if (!allowed || editor.busy) return
        when (event) {
            ProfileAction.Gallery -> try {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } catch (_: Exception) {
                editor = editor.copy(error = "No se pudo abrir la galería.")
            }
            ProfileAction.Camera -> try {
                val dir = File(ctx.cacheDir, "pillbox-profile").apply { mkdirs() }
                val file = File.createTempFile("profile-", ".jpg", dir)
                cameraFile = file
                camera.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.labels", file))
            } catch (_: Exception) {
                cameraFile?.delete()
                cameraFile = null
                editor = editor.copy(error = "No se pudo abrir la cámara. Prueba con la galería.")
            }
            ProfileAction.Remove -> editor = editor.copy(avatar = null, error = null, message = null,
                change = if (editor.saved?.avatarPath != null) PhotoChange.Remove else PhotoChange.Keep)
            is ProfileAction.Edit -> editor = editor.copy(draft = event.value, error = null, message = null)
            ProfileAction.Close -> close()
            ProfileAction.Dismiss -> editor = editor.copy(error = null, message = null)
            ProfileAction.Save -> save()
            ProfileAction.Reload -> refresh()
        }
    }

    CompositionLocalProvider(LocalAccountProfile provides account.copy(open = {
        show = true
        refresh()
    })) { content() }

    if (show && !denied) {
        Dialog(onDismissRequest = { close() },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            if (allowed) ProfilePage(editor, auth.email, ::send)
                else Box(Modifier.fillMaxSize().background(AppBackground), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
        }
        if (discard && allowed) AlertDialog(
            onDismissRequest = { discard = false }, containerColor = AppSurface,
            title = { SectionTitle("¿Descartar los cambios?") },
            text = { Text("Tu perfil seguirá como estaba antes de editarlo.") },
            confirmButton = {
                TextButton(onClick = {
                    editor = ProfileEditorState(saved = editor.saved, avatar = account.photo)
                    discard = false
                    show = false
                }) { Text("Descartar", color = Coral) }
            },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Seguir editando", color = Teal) } },
        )
    }
}
