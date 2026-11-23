package com.marcmayol.tokimichi

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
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
import kotlin.math.floor
import kotlin.math.max

/**
 * El dibujo del álbum continuo, diapositiva a diapositiva: cada una es un trozo de 1080×1350 de la
 * misma tira de papel, así que lo que pasa de una a otra casa al deslizar.
 */
object AlbumArt {
    private const val W = AlbumPlanner.W
    private const val H = AlbumPlanner.H
    private const val FRAME = 16f

    private val Paper = Color(0xFFF1ECE4)
    private val Hole = Color(0xFFE0D8CC)
    private val Ink = Color(0xFF2B2320)
    private val Muted = Color(0xFF6A5D53)
    private val Terracotta = Color(0xFFB9573F)

    /**
     * La diapositiva [page] de [plan], con [choices] en los huecos. [photos] son las fotos ya cargadas,
     * por ruta. Con [editing], los huecos vacíos se ven con un «+»; sin él (lo que se comparte), no se ven.
     */
    fun draw(
        page: Int, plan: AlbumPlan, choices: List<AlbumPhoto?>, photos: Map<String, Painter?>,
        measurer: TextMeasurer, family: FontFamily?, colors: Palette, scale: Float = 1f, editing: Boolean = false,
    ): ImageBitmap {
        val bitmap = ImageBitmap((W * scale).toInt(), (H * scale).toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            scale(scale, scale, pivot = Offset.Zero) {
                translate(-page * W, 0f) {
                    with(Strip(plan, choices, photos, measurer, family, colors, editing, this)) { page(page) }
                }
            }
        }
        return bitmap
    }

    private class Strip(
        val plan: AlbumPlan, val choices: List<AlbumPhoto?>, val photos: Map<String, Painter?>,
        val measurer: TextMeasurer, val family: FontFamily?, val colors: Palette, val editing: Boolean, val density: Density,
    ) {
        fun style(size: Int, color: Color, bold: Boolean = false, line: Float = 1.2f) = TextStyle(
            fontFamily = family, fontSize = size.sp, lineHeight = (size * line).sp, color = color,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )

        fun measure(text: String, style: TextStyle, width: Float, maxLines: Int = Int.MAX_VALUE): TextLayoutResult =
            measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = maxLines, constraints = Constraints(maxWidth = width.toInt()), density = density)

        fun DrawScope.stack(texts: List<TextLayoutResult>, left: Float, top: Float, gap: Float) {
            var y = top
            texts.forEach { drawText(it, topLeft = Offset(left, y)); y += it.size.height + gap }
        }

        fun List<TextLayoutResult>.height(gap: Float) = if (isEmpty()) 0f else sumOf { it.size.height }.toFloat() + gap * (size - 1)

        fun DrawScope.page(page: Int) {
            val start = page * W
            drawRect(Paper, Offset(start, 0f), Size(W, H))
            grain(start, page)
            if (page == 0) title()
            plan.layout.slots.forEachIndexed { i, slot ->
                // Con margen, por la sombra de los marcos.
                if (slot.right >= start - 40f && slot.left <= start + W + 40f) hole(slot, choices.getOrNull(i))
            }
            if (plan.layout.closingLeft < start + W && plan.layout.closingLeft + AlbumPlanner.CLOSING > start) closing()
        }

        /** El principio de la tira: de qué es, el título y las fechas. */
        fun DrawScope.title() {
            val width = AlbumPlanner.TITLE - 140f
            val texts = listOf(
                measure(plan.cover.lead.orEmpty(), style(34, Muted), width),
                measure(plan.cover.heading.orEmpty(), style(80, Ink, bold = true, line = 1.05f), width, maxLines = 3),
                measure(plan.cover.detail.orEmpty(), style(32, Terracotta, bold = true), width),
            )
            stack(texts, 80f, (H - texts.height(14f)) / 2 - 40f, 14f)
        }

        /** El final de la tira: la grulla, el título y la cuenta. */
        fun DrawScope.closing() {
            val left = plan.layout.closingLeft + 40f
            val width = AlbumPlanner.CLOSING - 80f
            val logo = 88f
            val texts = listOf(
                measure(plan.closing.heading.orEmpty(), style(60, Ink, bold = true, line = 1.05f), width, maxLines = 2),
                measure(plan.closing.detail.orEmpty(), style(30, Muted), width, maxLines = 2),
                measure(T.madeWith, style(26, Muted), width),
            )
            val top = (H - logo - 28f - texts.height(12f)) / 2
            drawCircle(colors.primary, logo / 2, Offset(left + logo / 2, top + logo / 2))
            drawCrane(colors, logo, Offset(left + logo / 2, top + logo / 2))
            stack(texts, left, top + logo + 28f, 12f)
        }

        /** Un hueco: la foto (con marco blanco y sombra, si lo lleva) y su pie; vacío, un «+» al editar. */
        fun DrawScope.hole(slot: AlbumSlot, photo: AlbumPhoto?) {
            val rect = Rect(slot.left, slot.top, slot.right, slot.bottom)
            if (photo == null) {
                if (!editing) return
                drawRoundRect(Hole, rect.topLeft, rect.size, CornerRadius(if (slot.framed) 6f else 0f))
                val r = minOf(64f, rect.minDimension / 5)
                drawCircle(Muted.copy(alpha = 0.6f), r, rect.center)
                drawRect(Color.White, Offset(rect.center.x - r * 0.45f, rect.center.y - 4f), Size(r * 0.9f, 8f))
                drawRect(Color.White, Offset(rect.center.x - 4f, rect.center.y - r * 0.45f), Size(8f, r * 0.9f))
                return
            }
            val painter = photos[photo.attachment.relativePath]
            if (slot.framed) {
                drawRoundRect(Color.Black.copy(alpha = 0.07f), Offset(rect.left + 4f, rect.top + 18f), rect.size, CornerRadius(6f))
                drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(rect.left + 2f, rect.top + 7f), rect.size, CornerRadius(6f))
                drawRoundRect(Color.White, rect.topLeft, rect.size, CornerRadius(6f))
                picture(painter, rect.deflate(FRAME))
            } else picture(painter, rect)
            if (slot.captioned) caption(slot, photo)
        }

        /** El pie, entero en una diapositiva: si el marco cruza un corte, va al lado donde quepa mejor. */
        fun DrawScope.caption(slot: AlbumSlot, photo: AlbumPhoto) {
            val boundary = (floor(slot.left / W) + 1) * W
            val room = boundary - slot.left - 30f
            val (left, width) = when {
                boundary >= slot.right -> slot.left to slot.width
                room >= 320f -> slot.left to room
                else -> boundary + 30f to slot.right - boundary - 30f
            }
            val texts = listOfNotNull(
                photo.title?.let { measure(it, style(28, Ink, bold = true), width, maxLines = 1) },
                measure(photo.detail, style(24, Muted), width, maxLines = 1),
            )
            stack(texts, left, slot.bottom + 22f, 4f)
        }

        /** La foto recortada para llenar [rect]; sin foto, el rosa con la grulla. */
        fun DrawScope.picture(photo: Painter?, rect: Rect) {
            if (rect.width <= 0f || rect.height <= 0f) return
            clipPath(Path().apply { addRoundRect(RoundRect(rect, CornerRadius(2f))) }) {
                val source = photo?.intrinsicSize
                if (photo == null || source == null || source.width <= 0f || source.height <= 0f || source.width.isNaN()) {
                    drawRect(colors.primary, rect.topLeft, rect.size)
                    drawCrane(colors, rect.minDimension * 0.6f, rect.center)
                } else {
                    val s = max(rect.width / source.width, rect.height / source.height)
                    val drawn = Size(source.width * s, source.height * s)
                    translate(rect.left + (rect.width - drawn.width) / 2, rect.top + (rect.height - drawn.height) / 2) {
                        with(photo) { draw(drawn) }
                    }
                }
            }
        }

        /** Motas finas para que el papel no sea un color plano; distintas en cada diapositiva. */
        fun DrawScope.grain(start: Float, page: Int) {
            var r = 42L + page * 7919L
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 10000) / 10000f }
            repeat(1400) {
                drawCircle(Color(0xFF8C7A62).copy(alpha = 0.05f + next() * 0.07f), 0.8f + next() * 1.6f, Offset(start + next() * W, next() * H))
            }
        }
    }
}
