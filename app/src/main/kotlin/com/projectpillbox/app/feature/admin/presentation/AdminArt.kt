package com.projectpillbox.app.feature.admin.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.*

/** Escudo de vidrio del panel. Se escala en coordenadas locales para pantallas estrechas. */
@Composable
internal fun AdminShield(modifier: Modifier) {
    Canvas(modifier) {
        val white = Color.White
        val scale = size.minDimension / 148f
        translate(center.x, center.y) {
            scale(scale, pivot = Offset.Zero) {
                translate(0f, 56f) {
                    scale(1f, .12f, pivot = Offset.Zero) {
                        drawCircle(Brush.radialGradient(listOf(Color(0x53006A75), Color.Transparent), Offset.Zero, 52f), 52f, Offset.Zero)
                    }
                }
                fun bubble(x: Float, y: Float, radius: Float) {
                    val p = Offset(x,y)
                    drawCircle(Brush.radialGradient(
                        0f to white.copy(.04f), .7f to white.copy(.13f), .88f to Color(0x400585A1), 1f to white,
                        center = p, radius = radius,
                    ), radius, p)
                    drawCircle(white, radius*.17f, p - Offset(radius*.35f, radius*.42f))
                }
                bubble(-51f, 19f, 12f)
                bubble(47f, -43f, 8f)
                listOf(Offset(-53f,-37f), Offset(55f,17f)).forEach { p ->
                    drawLine(white, p-Offset(0f,5f),p+Offset(0f,5f), 2f, StrokeCap.Round)
                    drawLine(white, p-Offset(4f,0f),p+Offset(4f,0f), 2f, StrokeCap.Round)
                }
                val shell = Path().apply {
                    moveTo(0f, -56f)
                    cubicTo(5f,-56f,18f,-44f,40f,-40f)
                    quadraticTo(45f,-39f,45f,-33f)
                    cubicTo(45f,10f,43f,25f,4f,48f)
                    quadraticTo(0f,50f,-4f,48f)
                    cubicTo(-43f,25f,-45f,10f,-45f,-33f)
                    quadraticTo(-45f,-39f,-40f,-40f)
                    cubicTo(-18f,-44f,-5f,-56f,0f,-56f)
                    close()
                }
                rotate(10f, Offset.Zero) {
                    translate(4f, 3f) {
                        drawPath(shell, Brush.verticalGradient(listOf(Color(0xFF60EBDD), Color(0xFF007D8E)), -56f,50f))
                    }
                    drawPath(shell, Brush.linearGradient(
                        listOf(Color(0xFFC5FFF7), Color(0xFF34DACF), Color(0xFF068C97), Color(0xFF7EFFF3)),
                        Offset(-35f,-48f), Offset(25f,43f),
                    ))
                    drawPath(shell, white.copy(.9f), style = Stroke(1.7f))
                    scale(.84f, pivot = Offset(0f,-4f)) {
                        drawPath(shell, Brush.verticalGradient(
                            listOf(Color(0xFF55E5D8), Color(0xFF08BAAE), Color(0xFF008295)), -52f,45f,
                        ))
                        drawPath(shell, white.copy(.65f), style = Stroke(1.4f))
                    }
                    clipPath(shell) {
                        val shine = Path().apply {
                            moveTo(-55f,27f)
                            quadraticTo(-20f,-15f,46f,-17f)
                            lineTo(46f,-64f)
                            lineTo(-55f,-64f)
                            close()
                        }
                        drawPath(shine, Brush.linearGradient(
                            listOf(white.copy(.7f), white.copy(.03f)), Offset(-40f,-26f), Offset(-4f,-4f),
                        ))
                    }
                    val tick = Path().apply { moveTo(-17f,-5f); lineTo(-5f,7f); lineTo(17f,-17f) }
                    val stroke = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    translate(1f,2.5f) { drawPath(tick,Color(0x47005F78), style = stroke) }
                    drawPath(tick, white, style = stroke)
                }
            }
        }
    }
}
