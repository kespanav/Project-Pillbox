package com.projectpillbox.app.feature.patient.presentation

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.admin.presentation.*
import com.projectpillbox.app.feature.assistant.*
import com.projectpillbox.app.feature.auth.presentation.*
import com.projectpillbox.app.feature.patient.*
import kotlinx.coroutines.*
import java.util.Locale

@Composable
internal fun Assistant(s: PatientState, phone: PhoneTools, send: Send) {
    val fallback = remember { AssistantSession() }
    val chat = phone.assistant ?: fallback
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var localMode by remember { mutableStateOf(!chat.available) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var loadingImage by remember { mutableStateOf(false) }
    var imageError by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsError by remember { mutableStateOf<String?>(null) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(ctx) {
        val engine = TextToSpeech(ctx.applicationContext) { status -> ttsReady = status == TextToSpeech.SUCCESS }
        tts = engine
        onDispose { engine.stop(); engine.shutdown() }
    }
    fun speak(text: String) {
        val engine = tts
        val voice = if (ttsReady && engine != null) engine.voices?.firstOrNull {
            it.locale.language == "es" && !it.isNetworkConnectionRequired
        } else null
        if (engine == null || voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS) {
            ttsError = "Instala una voz en español sin conexión en los ajustes de Android."
            return
        }
        ttsError = null
        engine.speak(text.take(3900), TextToSpeech.QUEUE_FLUSH, null, "pillbox-assistant")
    }
    LaunchedEffect(phone.speech) {
        if (phone.speech.isNotBlank()) input = phone.speech.take(2000)
    }
    var attachmentsOpen by remember { mutableStateOf(false) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    fun loadPhoto(uri: Uri, temporary: File? = null) {
        loadingImage = true
        imageError = null
        scope.launch {
            try { photo = withContext(Dispatchers.IO) { prepareChatImage(ctx.contentResolver, uri) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { imageError = "No se pudo preparar la imagen. Elige otra foto." }
            finally { loadingImage = false; temporary?.delete() }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) loadPhoto(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = captureFile
        captureFile = null
        if (ok && file != null) loadPhoto(Uri.fromFile(file), file) else file?.delete()
    }
    DisposableEffect(Unit) { onDispose { captureFile?.delete() } }
    fun openCamera() {
        try {
            val dir = File(ctx.cacheDir, "pillbox-label").apply { mkdirs() }
            val file = File.createTempFile("chat-", ".jpg", dir)
            captureFile = file
            camera.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.labels", file))
        } catch (_: Exception) {
            captureFile?.delete()
            captureFile = null
            imageError = "No se pudo abrir la cámara."
        }
    }
    fun submit() {
        if (chat.busy || loadingImage || (input.isBlank() && photo == null)) return
        if (localMode) {
            chat.local(input.trim(), s.answer(input.trim()))
            input = ""
        } else confirm = true
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ScreenTitle("Mi asistente", Modifier.weight(1f))
        IconButton(onClick = { chat.clear(); input = ""; photo = null; tts?.stop() }, enabled = !chat.busy && !loadingImage) {
            Glyph(R.drawable.ic_trash, Slate, 22, "Nuevo chat")
        }
    }
    Panel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconDisc(R.drawable.ic_spark, size = 46)
                Column(Modifier.padding(start = 12.dp)) {
                    SectionTitle(if (localMode) "Mi agenda" else "Gemini")
                    Text(if (localMode) "Consulta privada en tu teléfono" else "Asistente multimodal · Modo de prueba", color = Slate, fontSize = 13.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = localMode, onClick = { if (!localMode) { localMode = true; photo = null; input = "" } }, label = { Text("Mi agenda") },
                    enabled = !chat.busy && !loadingImage)
                FilterChip(selected = !localMode, onClick = { if (localMode) { localMode = false; input = "" } }, label = { Text("Gemini · Prueba") },
                    enabled = chat.available && !chat.busy && !loadingImage)
            }
            if (chat.lines.isEmpty()) {
                Text(if (localMode) "¿Qué quieres consultar?" else "Adjunta una foto clara de la caja o etiqueta del medicamento.", color = Ink)
                if (localMode) {
                    listOf("¿Cuál es mi próxima toma?", "¿Qué tengo pendiente hoy?", "¿Qué tomé hoy?", "Agenda de mañana").forEach { q ->
                        OutlinedButton(onClick = { chat.local(q, s.answer(q)) }, modifier = Modifier.fillMaxWidth(), enabled = !chat.busy) { Text(q) }
                    }
                } else {
                    Text("La consulta usa Gemini solo para leer la etiqueta; los datos de prospecto se buscan en openFDA. No se envía tu agenda.",
                        color = Slate, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
            chat.lines.forEach { line ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (line.user) Alignment.End else Alignment.Start) {
                    if (!line.user) Text(if (line.remote) "Gemini" else "Mi agenda", color = Slate, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Column(Modifier.fillMaxWidth(if (line.user) .90f else 1f)
                        .background(if (line.user) Teal else Mint, RoundedCornerShape(18.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        line.photo?.let { ChatPhoto(it) }
                        Text(line.text, color = if (line.user) OnAccent else Ink, fontSize = 15.sp, lineHeight = 22.sp)
                        if (!line.user) {
                            TextButton(onClick = { speak(line.text) }) { Text("Escuchar respuesta") }
                        }
                    }
                }
            }
            if (chat.busy) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(23.dp), strokeWidth = 2.dp)
                Text("Gemini está respondiendo…", Modifier.padding(start = 10.dp), color = Slate, fontSize = 14.sp)
            }
            chat.error?.let { Text(it, color = Coral, fontSize = 13.sp) }
            ttsError?.let { Text(it, color = Coral, fontSize = 13.sp) }
        }
    }
    Panel {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (loadingImage) LinearProgressIndicator(Modifier.fillMaxWidth())
            photo?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ChatPhoto(it) }
                    IconButton(onClick = { photo = null }, enabled = !chat.busy) { Glyph(R.drawable.ic_close, Slate, 22, "Quitar imagen") }
                }
            }
            OutlinedTextField(input, { input = it.take(2000) }, Modifier.fillMaxWidth(), enabled = !chat.busy && localMode,
                shape = RoundedCornerShape(18.dp), placeholder = { Text(if (localMode) "Pregunta por tu agenda" else "Escribe tu mensaje") }, maxLines = 4)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    IconButton(onClick = { attachmentsOpen = true },
                    enabled = !localMode && !chat.busy && !loadingImage, modifier = Modifier.background(Mint, CircleShape)) {
                        Glyph(R.drawable.ic_plus, Teal, 24, "Adjuntar imagen")
                    }
                    DropdownMenu(expanded = attachmentsOpen, onDismissRequest = { attachmentsOpen = false }) {
                        DropdownMenuItem(text = { Text("Tomar foto") }, leadingIcon = { Glyph(R.drawable.ic_camera) }, onClick = {
                            attachmentsOpen = false; openCamera()
                        })
                        DropdownMenuItem(text = { Text("Elegir imagen") }, leadingIcon = { Glyph(R.drawable.ic_plus) }, onClick = {
                            attachmentsOpen = false
                            try { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            catch (_: Exception) { imageError = "No se pudo abrir la galería." }
                        })
                    }
                }
                IconButton(onClick = phone.listen, enabled = !chat.busy, modifier = Modifier.background(Mint, CircleShape)) {
                    Glyph(R.drawable.ic_mic, Teal, 24, "Dictar mensaje")
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = ::submit, enabled = !chat.busy && !loadingImage && (localMode && input.isNotBlank() || !localMode && photo != null),
                    shape = RoundedCornerShape(18.dp)) {
                    Text("Enviar")
                    Glyph(R.drawable.ic_arrow, OnAccent, 16)
                }
            }
            phone.speechError?.let { Text(it, color = Coral, fontSize = 13.sp) }
            imageError?.let { Text(it, color = Coral, fontSize = 13.sp) }
        }
    }
    Text("Gemini no identifica pastillas ni indica tratamientos. El dictado y la lectura usan los servicios de Android.", color = Slate, fontSize = 13.sp, lineHeight = 19.sp)
    TextButton(onClick = { send(PatientEvent.Go(Section.Today)) }) { Text("Ver mis tomas de hoy") }
    if (confirm) {
        AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Enviar a Gemini") },
            text = { Text("Google puede utilizar las consultas e imágenes del plan gratuito para mejorar sus servicios. Confirma que solo envías material de prueba sin datos personales, recetas, historial ni información clínica.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val question = input
                    val image = photo
                    scope.launch {
                        chat.send(question, image)
                        if (chat.error == null) { input = ""; photo = null }
                    }
                }) { Text("Confirmar y enviar") }
            }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun ChatPhoto(bytes: ByteArray) {
    val image = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    image?.let { Image(it, "Imagen adjunta", Modifier.fillMaxWidth().heightIn(max = 200.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit) }
}


