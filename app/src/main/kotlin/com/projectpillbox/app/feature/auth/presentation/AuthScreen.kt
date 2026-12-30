package com.projectpillbox.app.feature.auth.presentation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.auth.AuthPage
import com.projectpillbox.app.feature.auth.AuthState
import com.projectpillbox.app.feature.auth.SessionAccess
import com.projectpillbox.app.feature.auth.Field
import com.projectpillbox.app.feature.auth.InvalidField
import com.projectpillbox.app.feature.auth.validate

@Composable
internal fun AuthScreen(
    state: AuthState,
    onSwitch: (String) -> Unit,
    onSubmit: (String, String, String) -> Unit,
    onClearError: () -> Unit,
    onSignOut: () -> Unit,
) {
    MaterialTheme(colorScheme = pillboxColorScheme()) {
        Box(Modifier.fillMaxSize()) {
            GlassBackdrop(Modifier.matchParentSize())
            key(state.page) {
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                    val register = state.page == AuthPage.Register
                    val compact = maxHeight < 700.dp
                    val illustration = if (register) {
                        (maxHeight - 724.dp).coerceIn(84.dp, 160.dp)
                    } else {
                        (maxHeight - 525.dp).coerceIn(90.dp, 234.dp)
                    }
                    val inset = if (maxWidth < 360.dp) 14.dp else 22.dp
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight).padding(horizontal = inset, vertical = if (compact) 10.dp else 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PillboxBrand(Modifier.height(48.dp), markSize = 35, textSize = 25)
                        }
                        PillIllustration(Modifier.fillMaxWidth().height(illustration))
                        if (state.page == AuthPage.Loading) {
                            CircularProgressIndicator(Modifier.size(28.dp), color = Teal)
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.loading_label), color = Slate)
                        } else {
                            GlassCard {
                                when (state.page) {
                                    AuthPage.Login, AuthPage.Register ->
                                        Credentials(state, onSubmit, onClearError, onSwitch)
                                    AuthPage.Confirm, AuthPage.SignedIn ->
                                        AccountStatus(state, onSwitch, onSignOut)
                                    AuthPage.Loading -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
        state.accessNotice?.let { reason ->
            val blocked = reason == SessionAccess.Blocked
            AlertDialog(
                onDismissRequest = {},
                containerColor = AppSurface,
                title = { Text(if (blocked) "Cuenta bloqueada" else "Sesión cerrada", color = Ink, fontWeight = FontWeight.Bold) },
                text = { Text(if (blocked) "Tu cuenta está bloqueada por un administrador. Contacta con el administrador para recuperar el acceso."
                    else "Tu sesión ha sido cerrada por un administrador. Puedes volver a iniciar sesión con tus credenciales.", color = Slate) },
                confirmButton = { Button(onClick = onClearError) { Text("Aceptar") } },
            )
        }
    }
}

@Composable
private fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    BoxWithConstraints(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        val padding = if (maxWidth < 338.dp) 18.dp else 25.dp
        Column(
            Modifier.fillMaxWidth()
                .shadow(24.dp, shape, clip = false, ambientColor = Color(0x44377490), spotColor = Color(0x50348CA0))
            .background(Brush.linearGradient(if (IsDark) listOf(AppSurface, AppSurface) else
                listOf(Color.White.copy(.87f), Color.White.copy(.60f))), shape)
            .border(1.5.dp, Brush.linearGradient(if (IsDark) listOf(Color(0xFF292D34), Color(0xFF292D34)) else
                listOf(Color.White, Color.White.copy(.54f), Color.White)), shape)
                .padding(horizontal = padding).padding(top = 26.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
private fun Heading(@StringRes title: Int, caption: String) {
    Text(
        stringResource(title), color = Ink, fontSize = 29.sp, lineHeight = 35.sp,
        letterSpacing = (-.85).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(7.dp))
    Text(caption, fontSize = 15.sp, lineHeight = 21.sp, color = Slate, textAlign = TextAlign.Center)
    Spacer(Modifier.height(26.dp))
}

@Composable
private fun Credentials(
    state: AuthState,
    onSubmit: (String, String, String) -> Unit,
    onClearError: () -> Unit,
    onSwitch: (String) -> Unit,
) {
    val register = state.page == AuthPage.Register
    var email by rememberSaveable(state.email) { mutableStateOf(state.email) }
    var name by rememberSaveable { mutableStateOf("") }
    // Las contraseñas permanecen únicamente en memoria mientras el formulario está abierto.
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf<InvalidField?>(null) }
    val focus = LocalFocusManager.current
    val switch = {
        focus.clearFocus()
        onSwitch(email.trim())
    }
    BackHandler(enabled = register && !state.busy, onBack = switch)
    fun editing() {
        invalid = null
        onClearError()
    }
    fun submit() {
        if (state.busy) return
        invalid = validate(register, name, email, password, repeat)
        focus.clearFocus()
        if (invalid == null) onSubmit(name.trim(), email.trim(), password)
    }

    Heading(
        if (register) R.string.register_title else R.string.login_title,
        stringResource(if (register) R.string.register_caption else R.string.login_caption),
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (register) 14.dp else 19.dp)) {
        if (register) {
            EntryField(Field.Name, name, { name = it; editing() }, true, invalid, !state.busy)
        }
        EntryField(Field.Email, email, { email = it; editing() }, register, invalid, !state.busy)
        EntryField(
            Field.Password, password, { password = it; editing() }, register, invalid, !state.busy,
            onDone = if (register) null else ::submit,
        )
        if (register) {
            EntryField(Field.Repeat, repeat, { repeat = it; editing() }, true, invalid, !state.busy, ::submit)
        }
        state.error?.let { Problem(stringResource(it)) }
    }
    Spacer(Modifier.height(if (register) 22.dp else 28.dp))
    PrimaryAction(if (register) R.string.create_action else R.string.login_action, state.busy, ::submit)
    Spacer(Modifier.height(9.dp))
    TextButton(
        onClick = switch, enabled = !state.busy,
        contentPadding = PaddingValues(horizontal = 3.dp, vertical = 10.dp),
    ) {
        val question = stringResource(if (register) R.string.existing_user else R.string.new_user)
        val action = stringResource(if (register) R.string.login_link else R.string.register_link)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Slate, fontWeight = FontWeight.Normal)) { append(question) }
                append("  ")
                withStyle(SpanStyle(color = Teal, fontWeight = FontWeight.Bold)) { append(action) }
            },
            fontSize = 14.sp, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AccountStatus(state: AuthState, onSwitch: (String) -> Unit, onSignOut: () -> Unit) {
    val verify = state.page == AuthPage.Confirm
    val back = { onSwitch(state.email) }
    BackHandler(enabled = verify, onBack = back)
    Heading(
        if (verify) R.string.verify_title else R.string.signed_in_title,
        stringResource(if (verify) R.string.verify_caption else R.string.signed_in_caption, state.email),
    )
    state.error?.let {
        Problem(stringResource(it))
        Spacer(Modifier.height(16.dp))
    }
    PrimaryAction(
        if (verify) R.string.return_login else R.string.sign_out, state.busy,
        if (verify) back else onSignOut, arrow = verify,
    )
    Spacer(Modifier.height(10.dp))
}

@Preview(name = "Inicio de sesión", widthDp = 390, heightDp = 820)
@Composable
private fun LoginPreview() {
    AuthScreen(AuthState(AuthPage.Login), {}, { _, _, _ -> }, {}, {})
}

@Preview(name = "Registro", widthDp = 390, heightDp = 820)
@Composable
private fun RegisterPreview() {
    AuthScreen(AuthState(AuthPage.Register), {}, { _, _, _ -> }, {}, {})
}
