package com.marcmayol.tokimichi

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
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
import kotlin.math.max

/** Una línea de la tarjeta; las [muted] (los sitios) van más suaves y debajo de su momento. */
data class CardLine(val text: String, val muted: Boolean = false)

/**
 * La tarjeta que abre lo que se manda con varias fotos: lleva el «Marc te manda…» como imagen,
 * porque WhatsApp, con varias fotos de golpe, o repite el texto en cada una o no lo pone.
 * [cover] es la foto (o el vídeo) que va de portada: la primera de lo que se manda.
 */
data class ShareCard(
    val lead: String,
    val title: String,
    val date: String,
    val lines: List<CardLine>,
    val cover: Attachment? = null,
)

/**
 * El dibujo, con el mismo aire que Inicio: arriba la grulla y «Tokimichi», la portada grande como
 * la de «En curso», el título en la escala de la app y los momentos en una tarjeta, separados
 * por una línea como las experiencias terminadas. Las medidas son las de la app por 2,6, que es
 * lo que mide de más una imagen de 1080 frente a un móvil de unos 410 de ancho.
 */
object ShareCardArt {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val PAD = 64f
    private const val LOGO = 96f
    /** La portada nunca baja de aquí; por encima de eso, el sitio es antes para los momentos. */
    private const val MIN_COVER = 360f
    private const val COVER_GAP = 44f
    private const val CARD_GAP = 36f
    private const val INNER = 36f
    private const val INSET = 44f

    fun draw(card: ShareCard, measurer: TextMeasurer, family: FontFamily?, colors: Palette, cover: Painter?): ImageBitmap {
        val bitmap = ImageBitmap(WIDTH, HEIGHT)
        // Densidad 1: un sp es un píxel, la tarjeta sale igual en cualquier móvil.
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(WIDTH.toFloat(), HEIGHT.toFloat())) {
            drawRect(colors.background)
            fun style(size: Int, color: Color, bold: Boolean = false, line: Float = 1.3f) = TextStyle(
                fontFamily = family, fontSize = size.sp, lineHeight = (size * line).sp, color = color,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            )
            fun measure(text: String, style: TextStyle, width: Float, maxLines: Int = Int.MAX_VALUE) =
                measurer.measure(
                    text, style, TextOverflow.Ellipsis, maxLines = maxLines,
                    constraints = Constraints(maxWidth = width.toInt()), density = this,
                )
            val full = WIDTH - 2 * PAD

            // La barra de Inicio: la grulla en su círculo y el nombre al lado.
            drawCircle(colors.card, LOGO / 2, Offset(PAD + LOGO / 2, PAD + LOGO / 2))
            translate(PAD, PAD) { drawCraneIn(LOGO, colors) }
            val brand = measure("Tokimichi", style(46, colors.ink, bold = true), full)
            drawText(brand, topLeft = Offset(PAD + LOGO + 26f, PAD + (LOGO - brand.size.height) / 2))
            var y = PAD + LOGO + 40f

            // Primero se mide todo: la portada se queda con el sitio que no usa el texto, para que
            // no quede un hueco abajo cuando el momento no lleva nada escrito.
            val lead = measure(card.lead, style(40, colors.muted), full)
            val title = measure(card.title, style(84, colors.ink, bold = true, line = 1.15f), full, maxLines = 2)
            val date = measure(card.date, style(44, colors.muted), full)
            val texts = lead.size.height + 4f + title.size.height + 6f + date.size.height
            val free = HEIGHT - PAD - y - COVER_GAP - texts
            val moments = if (card.lines.isEmpty()) null else planMoments(card.lines, free - CARD_GAP - MIN_COVER, colors, ::style) { text, st ->
                measure(text, st, full - 2 * INSET, maxLines = 2)
            }
            val coverHeight = if (moments == null) free else free - CARD_GAP - moments.height

            // La portada, recortada como la de «En curso». Si no se pudo cargar, la grulla sobre el rosa.
            val box = RoundRect(PAD, y, PAD + full, y + coverHeight, CornerRadius(72f))
            clipPath(Path().apply { addRoundRect(box) }) {
                if (cover != null) drawCropped(cover, Offset(PAD, y), Size(full, coverHeight))
                else {
                    drawRect(colors.primary, Offset(PAD, y), Size(full, coverHeight))
                    val side = minOf(full, coverHeight)
                    translate(PAD + (full - side) / 2, y + (coverHeight - side) / 2) { drawCraneIn(side, colors) }
                }
            }
            y += coverHeight + COVER_GAP

            drawText(lead, topLeft = Offset(PAD, y)); y += lead.size.height + 4f
            drawText(title, topLeft = Offset(PAD, y)); y += title.size.height + 6f
            drawText(date, topLeft = Offset(PAD, y)); y += date.size.height + CARD_GAP

            moments?.let { plan ->
                drawRoundRect(colors.card, Offset(PAD, y), Size(full, plan.height), CornerRadius(60f))
                plan.dividers.forEach { drawLine(colors.line, Offset(PAD + INSET, y + it), Offset(WIDTH - PAD - INSET, y + it), strokeWidth = 3f) }
                plan.placed.forEach { (layout, at) -> drawText(layout, topLeft = Offset(PAD + INSET, y + at)) }
            }
        }
        return bitmap
    }

    /** Dónde va cada línea de la tarjeta de momentos, contado desde su borde de arriba. */
    private class MomentsPlan(val placed: List<Pair<TextLayoutResult, Float>>, val dividers: List<Float>, val height: Float)

    /**
     * Los momentos en una tarjeta blanca tan alta como su texto, sin pasar de [maxHeight]. Lo que no
     * cabe se cuenta con «…y N más».
     */
    private fun planMoments(
        lines: List<CardLine>, maxHeight: Float, colors: Palette,
        style: (Int, Color, Boolean, Float) -> TextStyle,
        measure: (String, TextStyle) -> TextLayoutResult,
    ): MomentsPlan? {
        val placed = mutableListOf<Pair<TextLayoutResult, Float>>()
        val dividers = mutableListOf<Float>()
        var y = INNER
        var more: TextLayoutResult? = null
        for ((index, line) in lines.withIndex()) {
            val gap = if (!line.muted && index > 0) 44f else 0f
            val layout = measure(line.text, if (line.muted) style(38, colors.muted, false, 1.3f) else style(46, colors.ink, false, 1.3f))
            // Se deja sitio para «…y N más» por si después no cabe lo siguiente.
            val room = maxHeight - INNER - y - gap - if (index < lines.lastIndex) 72f else 0f
            if (layout.size.height > room) {
                val left = lines.drop(index).count { !it.muted }
                if (left > 0) more = measure(T.cardMore(left), style(40, colors.muted, true, 1.3f))
                break
            }
            if (gap > 0f) dividers += y + gap / 2
            y += gap
            placed += layout to y
            y += layout.size.height + if (line.muted) 0f else 2f
        }
        more?.let { if (placed.isNotEmpty()) y += 24f; placed += it to y; y += it.size.height }
        return if (placed.isEmpty()) null else MomentsPlan(placed, dividers, y + INNER)
    }

    /** La grulla en un cuadrado de [side] que empieza en el origen. */
    private fun DrawScope.drawCraneIn(side: Float, colors: Palette) = drawCrane(colors, side, Offset(side / 2, side / 2))

    /** Como ContentScale.Crop: llena el hueco y recorta lo que sobra, centrado. */
    private fun DrawScope.drawCropped(painter: Painter, at: Offset, box: Size) {
        val source = painter.intrinsicSize
        if (source.width <= 0f || source.height <= 0f || source.width.isNaN()) {
            with(painter) { translate(at.x, at.y) { draw(box) } }
            return
        }
        val scale = max(box.width / source.width, box.height / source.height)
        val drawn = Size(source.width * scale, source.height * scale)
        translate(at.x + (box.width - drawn.width) / 2, at.y + (box.height - drawn.height) / 2) {
            with(painter) { draw(drawn) }
        }
    }
}
