package com.marcmayol.tokimichi

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp

/** Una línea de la tarjeta; las [muted] (los sitios) van más suaves. */
data class CardLine(val text: String, val muted: Boolean = false)

/**
 * La tarjeta que abre lo que se manda con varias fotos: lleva el «Marc te manda…» como imagen,
 * porque WhatsApp, con varias fotos de golpe, o repite el texto en cada una o no lo pone.
 */
data class ShareCard(val lead: String, val title: String, val date: String, val lines: List<CardLine>)

object ShareCardArt {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val PAD = 96f

    fun draw(card: ShareCard, measurer: TextMeasurer, family: FontFamily?, colors: Palette): ImageBitmap {
        val bitmap = ImageBitmap(WIDTH, HEIGHT)
        // Densidad 1: un sp es un píxel, la tarjeta sale igual en cualquier móvil.
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(WIDTH.toFloat(), HEIGHT.toFloat())) {
            drawRect(colors.background)
            val constraints = Constraints(maxWidth = (WIDTH - 2 * PAD).toInt())
            fun style(size: Int, color: Color, bold: Boolean = false) = TextStyle(
                fontFamily = family, fontSize = size.sp, lineHeight = (size * 1.3f).sp, color = color,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            )
            fun measure(text: String, style: TextStyle, maxLines: Int = Int.MAX_VALUE) =
                measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = maxLines, constraints = constraints, density = this)

            var y = PAD
            drawRoundRect(colors.primary, Offset(PAD, y), Size(120f, 14f), CornerRadius(7f))
            y += 64f
            measure(card.lead, style(50, colors.muted)).also { drawText(it, topLeft = Offset(PAD, y)); y += it.size.height + 8f }
            measure(card.title, style(112, colors.ink, bold = true), maxLines = 3).also { drawText(it, topLeft = Offset(PAD, y)); y += it.size.height + 12f }
            measure(card.date, style(50, colors.muted)).also { drawText(it, topLeft = Offset(PAD, y)); y += it.size.height + 48f }

            val footer = measure("Tokimichi", style(40, colors.muted, bold = true))
            val bottom = HEIGHT - PAD - footer.size.height - 32f
            if (card.lines.isNotEmpty()) {
                drawLine(colors.line, Offset(PAD, y), Offset(WIDTH - PAD, y), strokeWidth = 3f)
                y += 40f
            }
            for ((index, line) in card.lines.withIndex()) {
                val layout = measure(line.text, style(if (line.muted) 42 else 54, if (line.muted) colors.muted else colors.ink), maxLines = 4)
                // Se deja sitio para la línea de «…y N más» por si no cabe lo siguiente.
                val room = bottom - y - if (index < card.lines.lastIndex) 70f else 0f
                if (layout.size.height > room) {
                    // No cabe todo: se corta con «…» y se cuenta lo que falta.
                    val left = card.lines.drop(index).count { !it.muted }
                    if (left > 0) drawText(measure(T.cardMore(left), style(44, colors.muted)), topLeft = Offset(PAD, y))
                    break
                }
                drawText(layout, topLeft = Offset(PAD, y))
                y += layout.size.height + if (line.muted) 22f else 6f
            }
            drawText(footer, topLeft = Offset(PAD, HEIGHT - PAD - footer.size.height))
        }
        return bitmap
    }
}
