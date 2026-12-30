package com.projectpillbox.app.feature.admin.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.admin.*
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import java.time.ZoneId

@Composable
internal fun OperationForm(state: AdminState, action: Action, send: Dispatch) {
    val target = state.selected
    val check = state.check ?: return
    if (action == Action.Create) {
        CreateAccountForm(state, check, send)
        return
    }
    val focus = LocalFocusManager.current
    var email by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var zone by remember { mutableStateOf("") }
    var confirmation by remember(action, target?.id) { mutableStateOf("") }
    var password by remember(action, target?.id) { mutableStateOf("") }
    var invalid by remember { mutableStateOf<String?>(null) }
    val ready = !state.busy
    val submit = AdminEvent.Submit(action, target?.id, email, name, zone, confirmation, password = password)
    val permitted = !(action == Action.Delete && check.hasFiles) &&
        !(action == Action.Logout && check.sessions == 0)
    fun edit() {
        invalid = null
        if (state.problem != null) send(AdminEvent.Dismiss)
    }
    Panel {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconDisc(action.icon(), if (action.dangerous) Coral else Teal, if (action.dangerous) Rose else Mint, 48)
                Text(target?.label ?: "Nueva cuenta", color = Ink, fontSize = 17.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            Text(explanation(action, check), color = if (action == Action.Delete) Coral else Slate,
                fontSize = 15.sp, lineHeight = 22.sp)
            when (action) {
                Action.Edit -> {
                    AdminField("Nuevo nombre", name, { name = it; edit() }, "Nombre y apellido", enabled = ready)
                    AdminField("Zona horaria", zone, { zone = it; edit() }, "America/Guayaquil", enabled = ready)
                    val zones = remember { ZoneId.getAvailableZoneIds().sorted() }
                    val suggestions = remember(zone) {
                        if (zone.trim().length < 2 || zone in zones) emptyList()
                        else zones.filter { it.contains(zone.trim(), ignoreCase = true) }.take(4)
                    }
                    if (suggestions.isNotEmpty()) {
                        Column {
                            suggestions.forEach { match ->
                                TextButton(onClick = { zone = match; edit(); focus.clearFocus() }) { Text(match) }
                            }
                        }
                    }
                }
                Action.Delete -> if (permitted) {
                    AdminField("Confirma el correo", email, { email = it; edit() },
                        keyboard = KeyboardType.Email, enabled = ready)
                }
                Action.Reset -> {
                    SecretField("Nueva contraseña", password, ready, false) { password = it; edit() }
                    SecretField("Confirmar contraseña", confirmation, ready, true) { confirmation = it; edit() }
                    Text("Mínimo 8 caracteres. No se enviará ningún correo.", color = Slate, fontSize = 13.sp)
                }
                else -> Unit
            }
            if (permitted && (action == Action.Delete || action == Action.Logout)) {
                val word = if (action == Action.Delete) "ELIMINAR" else "CERRAR"
                AdminField("Escribe $word", confirmation, { confirmation = it; edit() }, enabled = ready)
            }
            invalid?.let { Message(it, true) { invalid = null } }
            if (permitted) {
                ActionButton(
                    when (action) {
                        Action.Edit -> "Guardar cambios"
                        Action.Reset -> "Guardar nueva contraseña"
                        else -> action.title()
                    },
                    enabled = ready, danger = action.dangerous,
                ) {
                    focus.clearFocus()
                    invalid = submit.invalidReason(target, check)
                    if (invalid == null) {
                        send(submit)
                        if (action == Action.Reset) {
                            password = ""
                            confirmation = ""
                        }
                    }
                }
            }
            TextButton(onClick = { send(AdminEvent.Back) }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                Text(if (permitted) "Cancelar" else "Volver al detalle")
            }
        }
    }
}

private fun explanation(action: Action, check: Check) = when (action) {
    Action.Create -> error("El alta tiene un formulario propio.")
    Action.Edit -> "Escribe solo los datos que quieras cambiar. Si es la primera vez que se crea el perfil, indica también una zona horaria."
    Action.Reset -> "Define una nueva contraseña para esta cuenta. Sustituirá la contraseña anterior y el paciente podrá iniciar sesión con la nueva."
    Action.Block -> "El usuario perderá el acceso a Pillbox. Sus datos se conservarán y podrás desbloquear la cuenta después."
    Action.Unblock -> "El usuario podrá volver a iniciar sesión en Pillbox."
    Action.Logout -> when (check.sessions) {
        0 -> "Esta cuenta no tiene sesiones que cerrar."
        1 -> "Se cerrará una sesión. El usuario tendrá que volver a iniciar sesión para acceder a Pillbox."
        else -> "Se detectaron ${check.sessions} sesiones. Se cerrarán todas las sesiones de la cuenta en todos los dispositivos."
    }
    Action.Delete -> if (check.hasFiles) "Esta cuenta tiene archivos en Storage. El servidor impide eliminarla mientras conserve esos archivos."
        else "Se eliminarán la cuenta, el perfil y los registros de medicación asociados. Esta acción es permanente."
}
