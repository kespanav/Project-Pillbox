package com.projectpillbox.app.feature.patient

import com.projectpillbox.app.feature.assistant.AssistantSession
import com.projectpillbox.app.feature.assistant.GeminiRepository
import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.projectpillbox.app.feature.auth.AuthState
import com.projectpillbox.app.core.preferences.BrandingRuntime
import com.projectpillbox.app.core.preferences.BrandingSettingsStore
import com.projectpillbox.app.feature.patient.data.SupabasePatientRepository
import com.projectpillbox.app.feature.patient.notifications.PillboxReminders
import com.projectpillbox.app.feature.patient.notifications.DoseAlertTarget
import com.projectpillbox.app.feature.patient.notifications.CareNotifications
import com.projectpillbox.app.feature.patient.presentation.PatientScreen
import com.projectpillbox.app.feature.patient.presentation.PhoneTools
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun PatientRoute(client: SupabaseClient, auth: AuthState, signOut: () -> Unit,
    pendingDose: DoseAlertTarget? = null, onDoseOpened: () -> Unit = {}) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val brandingStore = remember(ctx) { BrandingSettingsStore(ctx) }
    LaunchedEffect(auth.userId) { BrandingRuntime.apply(brandingStore.load(auth.userId)) }
    val controller = remember(client, auth.userId) {
        PatientController(auth.email, SupabasePatientRepository(client, auth.userId), scope) {
            PillboxReminders.sync(ctx, auth.userId, it)
        }
    }
    val state by controller.state.collectAsStateWithLifecycle()
    LaunchedEffect(pendingDose, state.ready, state.busy) {
        val target = pendingDose ?: return@LaunchedEffect
        if (target.owner != auth.userId) { onDoseOpened(); return@LaunchedEffect }
        if (!state.ready || state.busy) return@LaunchedEffect
        val day = target.at.atZone(state.box.zone).toLocalDate()
        val dose = state.box.day(day).find { it.scheduleId == target.scheduleId && it.at == target.at }
        if (dose != null) {
            controller.dispatch(PatientEvent.Go(Section.Today))
            controller.dispatch(PatientEvent.Date(day))
            controller.dispatch(PatientEvent.Focus(dose))
        }
        onDoseOpened()
    }
    LaunchedEffect(auth.userId) {
        CareNotifications.start(ctx, auth.userId)
        while (isActive) {
            CareNotifications.check(ctx, client, auth.userId)
            delay(30_000)
        }
    }
    LaunchedEffect(controller) {
        controller.dispatch(PatientEvent.Reload)
        while (isActive) {
            delay(30000)
            controller.tick()
        }
    }
    val assistant = remember(client, auth.userId) { AssistantSession(GeminiRepository(client, auth.userId)::ask) }
    val memory = remember(client, auth.userId, scope) {
        MemoryGameSession(MemoryGameRepository(client, auth.userId), scope)
    }
    val followUp = remember(client, auth.userId, scope) {
        FollowUpSession(FollowUpRepository(client, auth.userId), scope)
    }
    val phone = rememberPhoneTools(state) { PillboxReminders.sync(ctx, auth.userId, state.box) }.copy(
        assistant = assistant,
        memory = memory,
        followUp = followUp,
        onPaletteChange = { id -> BrandingRuntime.apply(brandingStore.setPalette(auth.userId, id)) },
        toggleDarkMode = {
            BrandingRuntime.apply(brandingStore.setDarkMode(auth.userId, !BrandingRuntime.settings.darkMode))
        },
    )
    val error = auth.error?.let { stringResource(it) } ?: state.error
    PatientScreen(state.copy(error = error, busy = state.busy || auth.busy), phone) {
        if (it == PatientEvent.Exit) signOut() else controller.dispatch(it)
    }
}

@Composable
private fun rememberPhoneTools(state: PatientState, reschedule: () -> Unit): PhoneTools {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(PillboxReminders.permitted(ctx)) }
    var exact by remember { mutableStateOf(PillboxReminders.exact(ctx)) }
    var sound by remember { mutableStateOf(PillboxReminders.soundEnabled(ctx)) }
    var requested by remember { mutableStateOf(false) }
    fun checkPermission() {
        val enabled = PillboxReminders.permitted(ctx)
        val exactNow = PillboxReminders.exact(ctx)
        val soundNow = PillboxReminders.soundEnabled(ctx)
        if (state.ready && (enabled != allowed || exactNow != exact || soundNow != sound)) reschedule()
        allowed = enabled
        exact = exactNow
        sound = soundNow
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checkPermission() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checkPermission() }
    val unavailable = "No se pudo abrir el dictado. Puedes escribir tu pregunta."
    var speech by remember(state.section) { mutableStateOf("") }
    var speechError by remember(state.section) { mutableStateOf<String?>(null) }
    val dictate = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            speech = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            speechError = if (speech.isBlank()) "No entendí la pregunta. Inténtalo otra vez." else null
        }
    }

    var file by remember { mutableStateOf<File?>(null) }
    var scanning by remember(state.page) { mutableStateOf(false) }
    var text by remember(state.page) { mutableStateOf("") }
    var problem by remember(state.page) { mutableStateOf<String?>(null) }
    val failed = "No pudimos leer la etiqueta. Prueba con otra foto o escribe el nombre en tu botiquín."
    fun scan(uri: Uri, temp: File? = null) {
        scanning = true
        problem = null
        text = ""
        scope.launch {
            try {
                val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(ctx.applicationContext, uri) }
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    recognizer.process(image).addOnCompleteListener { task ->
                        text = if (task.isSuccessful) task.result.text.trim().take(3000) else ""
                        if (text.isBlank()) problem = failed
                        scanning = false
                        recognizer.close()
                    }
                } catch (error: Exception) {
                    recognizer.close()
                    throw error
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                problem = failed
                scanning = false
            } finally {
                temp?.delete()
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scan(uri)
    }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val photo = file
        file = null
        if (ok && photo != null) scan(Uri.fromFile(photo), photo) else photo?.delete()
    }
    DisposableEffect(Unit) { onDispose { file?.delete() } }
    return PhoneTools(
        notifications = allowed,
        exactAlarms = exact,
        soundAlarms = sound,
        enableExactAlarms = {
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    "package:${ctx.packageName}".toUri())) }
            }
        },
        soundSettings = {
            val manager = ctx.getSystemService(NotificationManager::class.java)
            val channel = PillboxReminders.alarmChannel
            val intent = if (manager.getNotificationChannel(channel) != null) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, channel)
            } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            ctx.startActivity(intent.putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
        },
        enable = {
            if (Build.VERSION.SDK_INT >= 33 && !requested &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requested = true
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
        },
        camera = {
            try {
                val dir = File(ctx.cacheDir, "pillbox-label").apply { mkdirs() }
                val photo = File.createTempFile("envase-", ".jpg", dir)
                file = photo
                capture.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.labels", photo))
            } catch (_: Exception) {
                file?.delete()
                file = null
                problem = "La cámara no está disponible. Prueba a elegir una foto."
            }
        },
        gallery = {
            try {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } catch (_: Exception) {
                problem = "No se pudo abrir la galería."
            }
        },
        readout = text,
        scanning = scanning,
        scanError = problem,
        listen = {
            try {
                dictate.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es")
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Dicta tu pregunta"))
            } catch (_: Exception) {
                speechError = unavailable
            }
        },
        speech = speech,
        speechError = speechError,
    )
}

