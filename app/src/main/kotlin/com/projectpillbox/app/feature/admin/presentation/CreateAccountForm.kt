package com.projectpillbox.app.feature.admin.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.admin.*
import com.projectpillbox.app.feature.auth.presentation.Ink
import com.projectpillbox.app.feature.auth.presentation.Slate
import com.projectpillbox.app.feature.auth.presentation.Teal
import com.projectpillbox.app.feature.auth.presentation.AppSurface
import com.projectpillbox.app.feature.auth.presentation.OnAccent
import com.projectpillbox.app.feature.auth.presentation.IsDark
import com.projectpillbox.app.feature.auth.presentation.AppSurfaceRaised

@Composable
internal fun CreateAccountForm(state: AdminState, check: Check, send: Dispatch) {
    val focus = LocalFocusManager.current
    val ready = !state.busy
    var role by remember { mutableStateOf(NewAccountRole.Patient) }
    var email by remember { mutableStateOf("") }
    // No guardar credenciales en el estado de la actividad, el controlador ni el almacenamiento local.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }

    fun edit() {
        invalid = null
        if (state.problem != null) send(AdminEvent.Dismiss)
    }

    fun create(approved: Boolean = false) {
        if (!ready) return
        focus.clearFocus()
        val request = AdminEvent.Submit(Action.Create, null, email = email, role = role,
            password = password, confirmation = repeat)
        invalid = request.invalidReason(null, check)
        if (invalid != null) return
        if (role == NewAccountRole.Admin && !approved) {
            confirming = true
            return
        }
        confirming = false
        send(request)
        password = ""
        repeat = ""
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("Tipo de cuenta")
                RoleOptions(role, ready) { role = it; edit() }
                Text(if (role == NewAccountRole.Admin)
                    "Podrá gestionar cuentas y crear otros administradores."
                    else "Tendrá acceso a su pastillero, sus recordatorios y su historial.",
                    color = if (role == NewAccountRole.Admin) Teal else Slate, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Panel {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("Datos de acceso")
                AdminField("Correo electrónico", email, { email = it; edit() }, "nombre@correo.com",
                    keyboard = KeyboardType.Email, enabled = ready)
                SecretField("Contraseña inicial", password, ready, false) { password = it; edit() }
                SecretField("Confirmar contraseña", repeat, ready, true) { repeat = it; edit() }
                Text("Mínimo 8 caracteres. La cuenta podrá iniciar sesión sin esperar un correo.",
                    fontSize = 14.sp, color = Slate, lineHeight = 20.sp)
                invalid?.let { Message(it, true) { invalid = null } }
                ActionButton(if (role == NewAccountRole.Admin) "Crear administrador" else "Crear paciente",
                    enabled = ready) { create() }
                TextButton(onClick = { send(AdminEvent.Back) }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancelar")
                }
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            containerColor = AppSurface,
            icon = { IconDisc(R.drawable.ic_shield) },
            title = { SectionTitle("¿Dar acceso de administrador?") },
            text = { Text("${email.trim()} podrá crear administradores y gestionar o eliminar cuentas de pacientes.", color = Ink) },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Volver") } },
            confirmButton = { Button(onClick = { create(approved = true) }, enabled = ready) { Text("Confirmar alta") } },
        )
    }
}

@Composable
private fun RoleOptions(selected: NewAccountRole, enabled: Boolean, choose: (NewAccountRole) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NewAccountRole.entries.forEach { role ->
            val active = selected == role
            val shape = RoundedCornerShape(19.dp)
            Column(
                Modifier.weight(1f).clip(shape)
                    .background(if (active) Mint else SoftWhite)
                    .border(if (active) 1.5.dp else 1.dp,
                        if (active) Teal else if (IsDark) Color(0xFF343A42) else Color(0xFFCCDFE3), shape)
                    .selectable(selected = active, enabled = enabled, role = Role.RadioButton) { choose(role) }
                    .padding(horizontal = 5.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    IconDisc(if (role == NewAccountRole.Admin) R.drawable.ic_shield else R.drawable.ic_user,
                        if (active) Teal else Slate, if (active || IsDark) AppSurfaceRaised else Color(0xFFF1F6F8), 37)
                    if (active) Box(Modifier.align(Alignment.TopEnd).padding(end = 5.dp)
                        .size(18.dp).background(Teal, CircleShape), contentAlignment = Alignment.Center) {
                        Glyph(R.drawable.ic_check, OnAccent, 13)
                    }
                }
                Text(role.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (active) Teal else Ink)
            }
        }
    }
}

@Composable
internal fun SecretField(label: String, value: String, enabled: Boolean, last: Boolean, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var visible by remember(enabled) { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = change, enabled = enabled, singleLine = true,
        modifier = Modifier.fillMaxWidth().semantics { password() },
        shape = RoundedCornerShape(16.dp), label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false,
            imeAction = if (last) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }, enabled = enabled) {
                Glyph(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye, Slate, 20,
                    if (visible) "Ocultar ${label.lowercase()}" else "Mostrar ${label.lowercase()}")
            }
        },
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = SoftWhite,
            unfocusedContainerColor = SoftWhite,
            unfocusedBorderColor = if (IsDark) Color(0xFF343A42) else Color(0xFFBAD1D7), unfocusedLabelColor = Slate),
    )
}
