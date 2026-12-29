package com.projectpillbox.app.feature.auth.presentation

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projectpillbox.app.R
import com.projectpillbox.app.feature.auth.Field
import com.projectpillbox.app.feature.auth.InvalidField

internal val IsDark: Boolean get() = com.projectpillbox.app.core.preferences.BrandingRuntime.settings.darkMode
internal val Ink: Color get() = if (IsDark) Color(0xFFF0F3F6) else Color(0xFF122D42)
internal val Slate: Color get() = if (IsDark) Color(0xFFADB7C2) else Color(0xFF516A7B)
internal val Teal: Color get() = com.projectpillbox.app.core.preferences.BrandingRuntime.settings.accent
internal val OnAccent: Color get() = if (IsDark) Color(0xFF07110F) else Color.White
internal val AppBackground: Color get() = if (IsDark) Color.Black else Color(0xFFF7FCFC)
internal val AppSurface: Color get() = if (IsDark) Color(0xFF111317) else Color.White
internal val AppSurfaceRaised: Color get() = if (IsDark) Color(0xFF1A1D22) else Color.White

@Composable
internal fun pillboxColorScheme(error: Color = Color(0xFFB13E4F)): ColorScheme = if (IsDark) {
    darkColorScheme(
        primary = Teal, onPrimary = OnAccent, secondary = Teal, onSecondary = OnAccent,
        background = Color.Black, onBackground = Ink, surface = AppSurface, onSurface = Ink,
        surfaceVariant = AppSurfaceRaised, onSurfaceVariant = Slate, error = error,
    )
} else {
    lightColorScheme(primary = Teal, onPrimary = Color.White, secondary = Teal, onSecondary = Color.White,
        background = AppBackground, surface = Color.White, onSurface = Ink, error = error)
}
private val ErrorRed = Color(0xFFAE263D)
private val FieldShape = RoundedCornerShape(16.dp)

@Composable
internal fun EntryField(
    field: Field,
    value: String,
    onChange: (String) -> Unit,
    register: Boolean,
    invalid: InvalidField?,
    enabled: Boolean,
    onDone: (() -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val secret = field == Field.Password || field == Field.Repeat
    val label = stringResource(when (field) {
        Field.Name -> R.string.name_label
        Field.Email -> R.string.email_label
        Field.Password -> R.string.password_label
        Field.Repeat -> R.string.confirm_label
    })
    val hint = when (field) {
        Field.Name -> R.string.name_hint
        Field.Email -> R.string.email_hint
        Field.Password -> if (register) R.string.register_password_hint else R.string.password_hint
        Field.Repeat -> R.string.confirm_hint
    }
    val leadingIcon = when (field) {
        Field.Name -> R.drawable.ic_user
        Field.Email -> R.drawable.ic_mail
        else -> R.drawable.ic_lock
    }
    val problem = invalid?.takeIf { it.field == field }?.let { stringResource(it.message) }
    val stroke by animateColorAsState(
        when {
            problem != null -> ErrorRed
            focused -> Teal
            else -> Color(0xFFDAE6EA)
        },
        label = "Borde del campo",
    )

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = Ink, fontSize = 16.sp),
            cursorBrush = SolidColor(Teal),
            modifier = Modifier.fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = label
                    contentType = when (field) {
                        Field.Name -> ContentType.PersonFullName
                        Field.Email -> ContentType.EmailAddress
                        else -> if (register) ContentType.NewPassword else ContentType.Password
                    }
                    if (problem != null) error(problem)
                    if (secret) password()
                }
                .clip(FieldShape)
                .background(if (IsDark) AppSurfaceRaised else Color.White.copy(.82f))
                .border(if (focused) 1.6.dp else 1.dp, stroke, FieldShape),
            keyboardOptions = KeyboardOptions(
                keyboardType = when (field) {
                    Field.Email -> KeyboardType.Email
                    Field.Name -> KeyboardType.Text
                    else -> KeyboardType.Password
                },
                capitalization = if (field == Field.Name) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
            visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox = { input ->
                Row(
                    modifier = Modifier.heightIn(min = 54.dp).padding(start = 16.dp, end = if (secret) 3.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(leadingIcon), null, Modifier.size(20.dp), tint = if (focused) Teal else Slate)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        if (value.isEmpty()) Text(stringResource(hint), fontSize = 15.sp, color = Color(0xFF657D8C))
                        input()
                    }
                    if (secret) {
                        IconButton(enabled = enabled, onClick = { visible = !visible }) {
                            Icon(
                                painterResource(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye),
                                stringResource(if (visible) R.string.hide_password else R.string.show_password),
                                Modifier.size(21.dp),
                                tint = Slate,
                            )
                        }
                    }
                }
            },
        )
        if (problem != null) Problem(problem)
    }
}

@Composable
internal fun Problem(text: String) {
    Text(
        text, color = ErrorRed, fontSize = 14.sp, lineHeight = 19.sp,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun PrimaryAction(@StringRes label: Int, busy: Boolean, onClick: () -> Unit, arrow: Boolean = true) {
    val shape = RoundedCornerShape(18.dp)
    Button(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .shadow(12.dp, shape, spotColor = Teal, ambientColor = Teal)
            .background(Brush.linearGradient(listOf(Teal, Teal.copy(alpha = .83f))), shape)
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(if (IsDark) .16f else .45f), Color.Transparent)), shape),
        shape = shape,
        enabled = !busy,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = OnAccent,
            disabledContentColor = OnAccent,
        ),
    ) {
        Text(stringResource(label), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .1.sp)
        if (busy || arrow) {
            Spacer(Modifier.width(12.dp))
            if (busy) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                Icon(painterResource(R.drawable.ic_arrow), null, Modifier.size(21.dp))
            }
        }
    }
}
