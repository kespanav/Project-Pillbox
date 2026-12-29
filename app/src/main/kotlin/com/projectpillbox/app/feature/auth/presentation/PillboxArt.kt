package com.projectpillbox.app.feature.auth.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import android.graphics.BitmapFactory
import com.projectpillbox.app.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.lerp
import com.projectpillbox.app.core.preferences.BrandingRuntime
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate

private val White = Color.White
private val Clear = Color.Transparent
private val Aqua = Color(0xFF12BEB6)
private val Ocean = Color(0xFF006D82)

@Composable
internal fun GlassBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val branding = BrandingRuntime.settings
        if (IsDark) {
            drawRect(Brush.verticalGradient(branding.backgroundGradient))
            drawCircle(Teal.copy(alpha = .11f), w * .68f, Offset(w * .97f, h * .2f))
            drawCircle(Color(0xFF17202A).copy(alpha = .42f), w * .82f, Offset(w * .03f, h * .8f))
            drawLine(Color.White.copy(.035f), Offset(0f, h * .22f), Offset(w, h * .32f), 1.dp.toPx())
            drawLine(Color.White.copy(.035f), Offset(0f, h * .83f), Offset(w, h * .75f), 1.dp.toPx())
            return@Canvas
        }
        drawRect(Brush.verticalGradient(branding.backgroundGradient))
        fun glow(x: Float, y: Float, r: Float, tint: Color) {
            drawRect(Brush.radialGradient(listOf(tint, tint.copy(alpha = 0f)), Offset(x*w, y*h), r*w))
        }
        val warmAccent = lerp(Color.White, branding.palette.primary, .20f)
        glow(.96f, .23f, .68f, warmAccent)
        glow(.03f, .38f, .65f, branding.palette.soft)
        glow(.58f, .53f, .57f, Color(0xFFEFF5FB))
        glow(.02f, .86f, .69f, branding.palette.soft)
        glow(.94f, .82f, .65f, lerp(Color.White, branding.palette.primary, .12f))

        // Curvas de luz detrás del panel translúcido.
        fun wave(y: Float, c1: Float, c2: Float, end: Float, alpha: Float) {
            val path = Path().apply {
                moveTo(-4f, h*y)
                cubicTo(.36f*w, h*c1, .62f*w, h*c2, w+4f, h*end)
                lineTo(w+4f, h+4f)
                lineTo(-4f, h+4f)
                close()
            }
            drawPath(path, Brush.verticalGradient(listOf(White.copy(alpha), White.copy(0f)), h*minOf(y,end), h*maxOf(y,end) + w*.27f))
            drawPath(path, White.copy(alpha + .2f), style = Stroke(.85f * density))
        }
        wave(.23f, .39f, .42f, .22f, .29f)
        wave(.28f, .39f, .34f, .28f, .25f)
        wave(.84f, .68f, 1.07f, .78f, .38f)
        wave(.94f, 1.04f, .77f, .88f, .4f)
    }
}

@Composable
internal fun PillboxMark(modifier: Modifier) {
    Image(
        painter = painterResource(R.drawable.dosivit_original_logo),
        contentDescription = "Logo de DOSIVIT",
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

@Composable
internal fun PillboxBrand(modifier: Modifier = Modifier, markSize: Int = 54, textSize: Int = 23) {
    val branding = com.projectpillbox.app.core.preferences.BrandingRuntime.settings
    val logoPath = branding.logoPath
    val logo = remember(logoPath) { logoPath?.let { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() } }
    androidx.compose.foundation.layout.Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        if (logo != null) {
            Image(
                logo,
                "Logo de ${branding.appName}",
                Modifier.size(54.dp),
                contentScale = ContentScale.Fit,
            )
            androidx.compose.foundation.layout.Spacer(Modifier.width(9.dp))
        } else {
            PillboxMark(Modifier.size(markSize.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(5.dp))
        }
        androidx.compose.material3.Text(branding.appName, color = Ink, fontWeight = FontWeight.Bold,
            fontSize = (if (logo != null) textSize - 1 else textSize).sp,
            letterSpacing = (-.7).sp, maxLines = 1)
    }
}

// Las coordenadas de la ilustración usan un lienzo de 340 × 200.
@Composable
internal fun PillIllustration(modifier: Modifier) {
    Canvas(modifier) {
        val factor = minOf(size.width / 340f, size.height / 200f)
        translate(center.x, center.y) {
            scale(factor, pivot = Offset.Zero) {
                softOval(0f, 77f, 82f, 11f, Color(0x41007886))
                bubble(-113f, -28f, 16f)
                bubble(115f, 30f, 24f)
                bubble(-86f, 49f, 8f)
                bubble(86f, -60f, 7f)
                sparkle(-72f, -60f, 9f, Aqua)
                sparkle(-132f, 24f, 5f, White)
                sparkle(81f, 1f, 8f, White)
                sparkle(134f, -32f, 5f, Aqua)
                rotate(-35f, Offset.Zero) { capsule() }
            }
        }
    }
}

private fun DrawScope.softOval(x: Float, y: Float, w: Float, h: Float, color: Color) {
    val at = Offset(x, y)
    scale(1f, h/w, pivot = at) {
        drawCircle(Brush.radialGradient(listOf(color, color.copy(0f)), at, w), w, at)
    }
}

private fun DrawScope.sparkle(x: Float, y: Float, r: Float, color: Color) {
    translate(x, y) {
        val path = Path().apply {
            moveTo(0f, -r)
            quadraticTo(.12f*r, -.12f*r, r*.82f, 0f)
            quadraticTo(.12f*r, .12f*r, 0f, r)
            quadraticTo(-.12f*r, .12f*r, -r*.82f, 0f)
            quadraticTo(-.12f*r, -.12f*r, 0f, -r)
        }
        drawPath(path, color)
    }
}

private fun DrawScope.bubble(x: Float, y: Float, r: Float) {
    val p = Offset(x,y)
    drawCircle(Brush.radialGradient(
        0f to White.copy(.16f), .65f to White.copy(.04f), .85f to Color(0x394DAFC3), 1f to White.copy(.87f),
        center = p, radius = r,
    ), r, p)
    drawCircle(White.copy(.85f), r, p, style = Stroke(.9f))
    softOval(x-r*.37f, y-r*.52f, r*.42f, r*.25f, White)
    softOval(x+r*.28f, y+r*.64f, r*.49f, r*.16f, White)
    drawCircle(White, r*.09f, Offset(x-r*.47f,y-r*.49f))
}

private fun DrawScope.bead(x: Float, y: Float, radius: Float, light: Boolean) {
    val base = if (light) Color(0xFFC6F6FC) else Color(0xFF34D4C9)
    val shade = if (light) Color(0xFF6BABB9) else Color(0xFF047F8B)
    val p = Offset(x,y)
    drawCircle(Brush.radialGradient(
        listOf(White, base, shade), p - Offset(.28f*radius, .48f*radius), radius*1.62f,
    ), radius, p)
}

private fun DrawScope.capsule() {
    // La parte transparente contiene pequeñas esferas con reflejos propios.
    val shell = Path().apply {
        moveTo(3f, -37f)
        lineTo(-45f, -37f)
        arcTo(Rect(-82f,-37f,-8f,37f), -90f, -180f, false)
        lineTo(3f, 37f)
        close()
    }
    drawPath(shell, Brush.verticalGradient(
        0f to White, .28f to Color(0xB2EEFFFF), .68f to Color(0x5265C4D9),
        .94f to Color(0xCF7DBACE), 1f to White, startY = -37f, endY = 37f,
    ))
    clipPath(shell) {
        bead(-63f, -6f, 11f, true)
        bead(-39f, -9f, 12f, false)
        bead(-17f, -15f, 11f, true)
        bead(-5f, 5f, 12f, false)
        bead(-57f, 15f, 13f, false)
        bead(-36f, 16f, 14f, true)
        bead(-14f, 23f, 12f, false)
        bead(-53f, -1f, 10f, true)
        bead(-23f, 2f, 11f, false)
        softOval(-42f, -25f, 60f, 12f, White)
        softOval(-38f, 30f, 65f, 9f, White.copy(.6f))
        drawPath(shell, Brush.horizontalGradient(listOf(White.copy(.95f), Clear, Ocean.copy(.28f)), -83f, 5f))
    }
    drawPath(shell, White, style = Stroke(2f))
    drawArc(White, 160f, 82f, false, Offset(-76f,-31f), Size(62f,62f), style = Stroke(2.5f))

    val cap = Path().apply {
        moveTo(1f, -39f)
        lineTo(45f,-39f)
        arcTo(Rect(6f,-39f,84f,39f), -90f, 180f, false)
        lineTo(1f,39f)
        cubicTo(-9f,35f,-9f,-35f,1f,-39f)
        close()
    }
    drawPath(cap, Brush.verticalGradient(
        0f to Color(0xFF93FFED), .18f to Color(0xFF3DE2CC), .42f to Color(0xFF07C5B6),
        .72f to Color(0xFF00A599), .94f to Color(0xFF007687), 1f to Color(0xFF48DAD2),
        startY = -39f, endY = 39f,
    ))
    clipPath(cap) {
        softOval(62f, -4f, 43f, 40f, Color(0x7431FFE0))
        softOval(28f,-29f, 42f, 6f, White.copy(.84f))
        softOval(37f,34f, 41f, 4f, Color(0xFF50F1E6))
        drawArc(White.copy(.69f), -71f, 45f, false, Offset(12f,-33f), Size(66f,66f), style = Stroke(2f))
    }
    drawPath(cap, White.copy(.58f), style = Stroke(1.1f))
    drawPath(Path().apply {
        moveTo(5f,-38f)
        cubicTo(-4f,-33f,-4f,33f,5f,38f)
    }, White.copy(.45f), style = Stroke(1.6f))
    // Relieve de la cruz en la cubierta.
    val corner = CornerRadius(3f)
    drawRoundRect(White, Offset(25f,-4.6f), Size(32f,9.2f), corner)
    drawRoundRect(White, Offset(36.4f,-16f), Size(9.2f,32f), corner)
}
