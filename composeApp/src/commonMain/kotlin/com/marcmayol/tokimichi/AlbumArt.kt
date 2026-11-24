package com.marcmayol.tokimichi

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.math.floor

/**
 * El dibujo del álbum continuo, diapositiva a diapositiva: cada una es un trozo de 1080×1350 de la
 * misma tira, así que lo que pasa de una a otra casa al deslizar. Usa los pinceles de los estilos del
 * montaje ([CarouselArt.Painting]):
 * - Clásico: el fondo de la app y las fotos con esquinas redondas; abajo, la barra de Tokimichi.
 * - Columnas: columnas iguales y juntas, como las del montaje, también con la barra.
 * - Rasgado: papel, las fotos arrancadas y torcidas, el título en una cinta y los pies en cinta.
 * - Decorado: papel crema y las fotos impresas con borde blanco, un poco torcidas.
 */
object AlbumArt {
    private const val W = AlbumPlanner.W
    private const val H = AlbumPlanner.H

    /**
     * La diapositiva [page] de [plan] en [style], con [choices] en los huecos. [photos] son las fotos ya
     * cargadas, por ruta. Con [editing], los huecos vacíos se ven con un «+»; sin él (lo que se comparte), no.
     */
    fun draw(
        page: Int, plan: AlbumPlan, style: CarouselTemplate, choices: List<AlbumPhoto?>, photos: Map<String, Painter?>,
        measurer: TextMeasurer, family: FontFamily?, colors: Palette, scale: Float = 1f, editing: Boolean = false,
    ): ImageBitmap {
        val bitmap = ImageBitmap((W * scale).toInt(), (H * scale).toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            scale(scale, scale, pivot = Offset.Zero) {
                val p = CarouselArt.Painting(style, photos, measurer, family, colors, this)
                // El papel, en coordenadas de la diapositiva; lo demás, en las de la tira.
                drawRect(p.background, Offset.Zero, Size(W, H))
                if (p.paper) with(p) { grain() }
                translate(-page * W, 0f) {
                    with(Strip(plan, style, choices, p, editing)) { strip(page) }
                }
                if (style.free) with(p) { bar() }
            }
        }
        return bitmap
    }

    /** Si el hueco [slot] se ve en la diapositiva [page]; con margen, que las sombras y los bordes rotos salen un poco. */
    fun shows(slot: AlbumSlot, page: Int) = slot.right >= page * W - 80f && slot.left <= (page + 1) * W + 80f

    private class Strip(
        val plan: AlbumPlan, val look: CarouselTemplate, val choices: List<AlbumPhoto?>,
        val p: CarouselArt.Painting, val editing: Boolean,
    ) {
        fun DrawScope.strip(page: Int) {
            val start = page * W
            if (page == 0) title()
            plan.layout.slots.forEachIndexed { i, slot -> if (shows(slot, page)) hole(slot, i, choices.getOrNull(i)) }
            if (plan.layout.closingLeft < start + W && plan.layout.closingLeft + AlbumPlanner.CLOSING > start) closing()
        }

        /** El principio de la tira: de qué es, el título y las fechas, a la manera de cada estilo. */
        fun DrawScope.title() = with(p) {
            val width = AlbumPlanner.TITLE - 140f
            val bottomEdge = bottom
            when (look) {
                CarouselTemplate.TORN -> {
                    val title = measure(
                        plan.cover.heading.orEmpty().uppercase(), style(60, Color.White, bold = true, line = 1.05f).copy(letterSpacing = 8.sp),
                        width - 60f, maxLines = 3, fill = false,
                    )
                    val small = listOf(
                        measure(plan.cover.lead.orEmpty(), style(30, muted), width - 80f, fill = false),
                        measure(plan.cover.detail.orEmpty(), style(30, ink, bold = true), width - 80f, maxLines = 2, fill = false),
                    )
                    val top = bottomEdge / 2 - title.size.height - 60f
                    tapeLabel(listOf(title), Offset(70f, top), angle = -4f)
                    scrap(small, Offset(100f, top + title.size.height + 110f), angle = 3f, seed = 5)
                }
                CarouselTemplate.DECOR -> {
                    val texts = listOf(
                        measure(plan.cover.lead.orEmpty().uppercase(), style(30, muted, bold = true).copy(letterSpacing = 6.sp), width),
                        measure(plan.cover.heading.orEmpty(), style(86, ink, bold = true, line = 1.02f), width, maxLines = 3),
                        measure(plan.cover.detail.orEmpty(), style(34, accent, bold = true), width, maxLines = 2),
                    )
                    stack(texts, 80f, (bottomEdge - texts.height(12f)) / 2, 12f)
                }
                else -> {
                    val texts = listOf(
                        measure(plan.cover.lead.orEmpty(), style(36, muted), width),
                        measure(plan.cover.heading.orEmpty(), style(84, ink, bold = true, line = 1.05f), width, maxLines = 3),
                        measure(plan.cover.detail.orEmpty(), style(34, muted), width, maxLines = 2),
                    )
                    stack(texts, 80f, (bottomEdge - texts.height(12f)) / 2, 12f)
                }
            }
        }

        /** El final de la tira: la grulla en su círculo, el título y la cuenta. */
        fun DrawScope.closing() = with(p) {
            val left = plan.layout.closingLeft + 40f
            val width = AlbumPlanner.CLOSING - 80f
            val logo = 150f
            val texts = listOfNotNull(
                measure(plan.closing.heading.orEmpty(), style(58, ink, bold = true, line = 1.08f, align = TextAlign.Center), width, maxLines = 2),
                measure(plan.closing.detail.orEmpty(), style(30, muted, align = TextAlign.Center), width, maxLines = 2),
                // Las gratis ya lo dicen en la barra.
                if (look.free) null else measure(T.madeWith, style(26, muted, bold = true, align = TextAlign.Center), width),
            )
            val top = (bottom - logo * 1.24f - 40f - texts.height(14f)) / 2
            val center = Offset(left + width / 2, top + logo * 0.62f)
            drawCircle(badge, logo * 0.62f, center)
            drawCrane(colors, logo, center)
            stack(texts, left, top + logo * 1.24f + 40f, 14f)
        }

        /** Un hueco con su foto en el estilo que toca, y su pie; vacío, un «+» al editar. */
        fun DrawScope.hole(slot: AlbumSlot, index: Int, photo: AlbumPhoto?) = with(p) {
            val rect = Rect(slot.left, slot.top, slot.right, slot.bottom)
            if (photo == null) {
                if (!editing) return@with
                drawRoundRect(muted.copy(alpha = 0.16f), rect.topLeft, rect.size, CornerRadius(radius(slot)))
                val r = minOf(64f, rect.minDimension / 5)
                drawCircle(muted.copy(alpha = 0.6f), r, rect.center)
                drawRect(Color.White, Offset(rect.center.x - r * 0.45f, rect.center.y - 4f), Size(r * 0.9f, 8f))
                drawRect(Color.White, Offset(rect.center.x - 4f, rect.center.y - r * 0.45f), Size(8f, r * 0.9f))
                return@with
            }
            val painter = photos[photo.attachment.relativePath]
            val angle = listOf(-3f, 2f, -1.5f, 3.5f, -2.5f)[index % 5]
            when {
                !slot.framed -> picture(painter, rect, 0f)
                look == CarouselTemplate.TORN -> tornPiece(painter, rect, angle * 1.3f, seed = index * 17 + 3)
                look == CarouselTemplate.DECOR -> print(painter, rect, angle * 0.7f)
                else -> picture(painter, rect, radius(slot))
            }
            if (slot.captioned) caption(slot, photo)
        }

        fun radius(slot: AlbumSlot) = when {
            !slot.framed -> 0f
            look == CarouselTemplate.CLASSIC -> 36f
            look == CarouselTemplate.COLUMNS -> 22f
            else -> 6f
        }

        /** El pie, entero en una diapositiva: si la foto cruza un corte, va al lado donde quepa mejor. */
        fun DrawScope.caption(slot: AlbumSlot, photo: AlbumPhoto) = with(p) {
            val boundary = (floor(slot.left / W) + 1) * W
            val room = boundary - slot.left - 30f
            val (left, width) = when {
                boundary >= slot.right -> slot.left to slot.width
                room >= 320f -> slot.left to room
                else -> boundary + 30f to slot.right - boundary - 30f
            }
            when (look) {
                CarouselTemplate.TORN -> {
                    // En una cinta, como en el montaje: lo escrito y, debajo, la hora y el sitio.
                    val texts = listOfNotNull(
                        photo.title?.let { measure(it, style(26, Color.White, bold = true), width - 70f, maxLines = 1, fill = false) },
                        measure(photo.detail.uppercase(), style(20, Color.White, bold = true).copy(letterSpacing = 3.sp), width - 70f, maxLines = 1, fill = false),
                    )
                    tapeLabel(texts, Offset(left, slot.bottom + 34f), angle = if (slot.left.toInt() % 2 == 0) 2f else -2f)
                }
                CarouselTemplate.DECOR -> stack(
                    listOfNotNull(
                        photo.title?.let { measure(it, style(28, ink, bold = true), width, maxLines = 1) },
                        measure(photo.detail.uppercase(), style(22, accent, bold = true).copy(letterSpacing = 3.sp), width, maxLines = 1),
                    ),
                    left, slot.bottom + 30f, 6f,
                )
                else -> stack(
                    listOfNotNull(
                        photo.title?.let { measure(it, style(28, ink, bold = true), width, maxLines = 1) },
                        measure(photo.detail, style(24, muted), width, maxLines = 1),
                    ),
                    left, slot.bottom + 18f, 4f,
                )
            }
        }
    }
}
