package com.marcmayol.tokimichi

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.math.max

/**
 * El dibujo de cada diapositiva, en 1080×1350 (el 4:5 de Instagram). Cada plantilla es un «aspecto»:
 * colores, cómo se enmarcan las fotos y cómo va el texto. Las dos gratis siguen el tema de la app.
 */
object CarouselArt {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val W = WIDTH.toFloat()
    private const val H = HEIGHT.toFloat()
    private const val PAD = 72f
    private const val GAP = 24f

    private enum class Frame { ROUND, POLAROID, BORDER, FILM, BLEED }

    private class Look(
        val background: Color, val ink: Color, val muted: Color, val accent: Color, val panel: Color,
        val frame: Frame, val upper: Boolean = false,
    )

    private val Kraft = Color(0xFFC49A6C)
    private val KraftLight = Color(0xFFE6CFAE)
    private val KraftInk = Color(0xFF2B1D12)
    private val NightBg = Color(0xFF15121B)

    private fun look(template: CarouselTemplate, colors: Palette) = when (template) {
        CarouselTemplate.CLEAN -> Look(colors.background, colors.ink, colors.muted, colors.primary, colors.card, Frame.ROUND)
        CarouselTemplate.POLAROID -> Look(colors.background, colors.ink, colors.muted, colors.soft, colors.card, Frame.POLAROID)
        CarouselTemplate.MAGAZINE -> Look(Color(0xFF101010), Color.White, Color(0xFFE6E0DC), colors.primary, Color(0xFF1E1E1E), Frame.BLEED, upper = true)
        CarouselTemplate.KRAFT -> Look(Kraft, KraftInk, Color(0xFF5A4330), KraftLight, KraftLight, Frame.BORDER)
        CarouselTemplate.NIGHT -> Look(NightBg, Color(0xFFF6EEF2), Color(0xFFB9AEB8), Color(0xFFFBBAC2), Color(0xFF241F2B), Frame.FILM)
    }

    /**
     * Dibuja [slide] con [template]. [photos] son las fotos ya cargadas, por ruta; si falta una, va
     * un hueco de color con la grulla. [scale] menor que 1 da una vista previa más ligera.
     */
    fun draw(
        slide: Slide, template: CarouselTemplate, photos: Map<String, Painter?>,
        measurer: TextMeasurer, family: FontFamily?, colors: Palette, scale: Float = 1f,
    ): ImageBitmap {
        val bitmap = ImageBitmap((W * scale).toInt(), (H * scale).toInt())
        val look = look(template, colors)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            scale(scale, scale, pivot = Offset.Zero) {
                Painting(this, look, photos, measurer, family, colors).slide(slide)
            }
        }
        return bitmap
    }

    private class Painting(
        val scope: DrawScope, val look: Look, val photos: Map<String, Painter?>,
        val measurer: TextMeasurer, val family: FontFamily?, val colors: Palette,
    ) : DrawScope by scope {

        fun style(size: Int, color: Color, bold: Boolean = false, line: Float = 1.25f, align: TextAlign = TextAlign.Start) = TextStyle(
            fontFamily = family, fontSize = size.sp, lineHeight = (size * line).sp, color = color, textAlign = align,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )

        fun measure(text: String, style: TextStyle, width: Float, maxLines: Int = Int.MAX_VALUE): TextLayoutResult =
            measurer.measure(
                text, style, TextOverflow.Ellipsis, maxLines = maxLines,
                constraints = Constraints(minWidth = width.toInt(), maxWidth = width.toInt()), density = scope,
            )

        fun painter(slide: Slide, index: Int) = slide.photos.getOrNull(index)?.let { photos[it.attachment.relativePath] }

        fun slide(slide: Slide) {
            drawRect(look.background)
            if (look.background == Kraft) grain()
            when (slide.kind) {
                SlideKind.COVER -> cover(slide)
                SlideKind.NOTE -> note(slide)
                SlideKind.CLOSING -> closing(slide)
                else -> photos(slide)
            }
        }

        // ——— Portada ———

        fun cover(slide: Slide) {
            val photo = painter(slide, 0)
            val upper = { s: String -> if (look.upper) s.uppercase() else s }
            when (look.frame) {
                Frame.BLEED -> {
                    picture(photo, Rect(0f, 0f, W, H), 0f)
                    scrim(H * 0.38f)
                    val lead = measure(upper(slide.lead.orEmpty()), style(38, look.accent, bold = true).copy(letterSpacing = 4.sp), W - 2 * PAD)
                    val title = measure(upper(slide.heading.orEmpty()), style(112, look.ink, bold = true, line = 1.0f), W - 2 * PAD, maxLines = 3)
                    val date = measure(slide.detail.orEmpty(), style(40, look.muted), W - 2 * PAD)
                    var y = H - PAD - date.size.height - 18f - title.size.height - 18f - lead.size.height
                    drawText(lead, topLeft = Offset(PAD, y)); y += lead.size.height + 18f
                    drawText(title, topLeft = Offset(PAD, y)); y += title.size.height + 18f
                    drawText(date, topLeft = Offset(PAD, y))
                }
                Frame.BORDER -> {
                    // Cartón: la foto entera y el título en un trozo de papel rasgado.
                    picture(photo, Rect(0f, 0f, W, H), 0f)
                    val width = W - 2 * 150f
                    val lead = measure(slide.lead.orEmpty(), style(38, look.muted, align = TextAlign.Center), width)
                    val title = measure(slide.heading.orEmpty(), style(92, look.ink, bold = true, line = 1.05f, align = TextAlign.Center), width, maxLines = 3)
                    val date = measure(slide.detail.orEmpty(), style(36, look.muted, align = TextAlign.Center), width)
                    val height = lead.size.height + 14f + title.size.height + 14f + date.size.height
                    val top = (H - height) / 2
                    rotate(-3f, Offset(W / 2, H / 2)) {
                        this@Painting.torn(Rect(110f, top - 70f, W - 110f, top + height + 70f), this@Painting.look.panel, seed = 7)
                        var y = top
                        drawText(lead, topLeft = Offset(150f, y)); y += lead.size.height + 14f
                        drawText(title, topLeft = Offset(150f, y)); y += title.size.height + 14f
                        drawText(date, topLeft = Offset(150f, y))
                    }
                }
                else -> {
                    val top = if (look.frame == Frame.FILM) filmStrips() else PAD
                    val lead = measure(slide.lead.orEmpty(), style(40, look.muted), W - 2 * PAD)
                    val title = measure(slide.heading.orEmpty(), style(88, look.ink, bold = true, line = 1.1f), W - 2 * PAD, maxLines = 2)
                    val date = measure(slide.detail.orEmpty(), style(42, look.muted), W - 2 * PAD)
                    val texts = lead.size.height + 6f + title.size.height + 8f + date.size.height
                    val bottom = H - (if (look.frame == Frame.FILM) top else PAD) - texts - 44f
                    framed(photo, Rect(PAD, top, W - PAD, bottom), angle = if (look.frame == Frame.POLAROID) -2f else 0f)
                    var y = bottom + 44f
                    drawText(lead, topLeft = Offset(PAD, y)); y += lead.size.height + 6f
                    drawText(title, topLeft = Offset(PAD, y)); y += title.size.height + 8f
                    drawText(date, topLeft = Offset(PAD, y))
                }
            }
        }

        // ——— Fotos ———

        fun photos(slide: Slide) {
            val bleed = look.frame == Frame.BLEED
            val film = look.frame == Frame.FILM
            val top = when {
                bleed -> 0f
                film -> filmStrips()
                else -> PAD
            }
            val bottomEdge = when {
                bleed -> H
                film -> H - top
                else -> H - PAD
            }
            val side = if (bleed) 0f else PAD
            val textWidth = W - 2 * PAD
            val heading = slide.heading?.let {
                measure(it, style(if (it.length < 90) 50 else 42, if (bleed) Color.White else look.ink, bold = bleed), textWidth, maxLines = 4)
            }
            val detailText = slide.detail ?: slide.photos.firstOrNull()?.caption
            val detail = detailText?.let { measure(it, style(34, if (bleed) Color(0xFFEDE7E3) else look.muted), textWidth, maxLines = 2) }
            val texts = (heading?.size?.height?.toFloat()?.plus(12f) ?: 0f) + (detail?.size?.height?.toFloat() ?: 0f)
            val area = if (bleed) Rect(0f, 0f, W, H)
            else Rect(side, top, W - side, bottomEdge - (if (texts > 0f) texts + 40f else 0f))
            val gap = when (look.frame) {
                Frame.BLEED -> 8f
                Frame.POLAROID, Frame.BORDER -> 40f
                else -> GAP
            }
            val rects = layout(slide.kind, area, gap)
            val angles = listOf(-2.2f, 1.8f, -1.4f, 2.4f)
            rects.forEachIndexed { i, rect ->
                framed(painter(slide, i), rect, angle = if (look.frame == Frame.POLAROID || look.frame == Frame.BORDER) angles[i % angles.size] else 0f)
            }
            if (texts <= 0f) return
            if (bleed) {
                scrim(texts + 2 * PAD + 120f)
                var y = H - PAD - texts
                heading?.let { drawText(it, topLeft = Offset(PAD, y)); y += it.size.height + 12f }
                detail?.let { drawText(it, topLeft = Offset(PAD, y)) }
                return
            }
            var y = area.bottom + 40f
            if (look.frame == Frame.BORDER && heading != null) {
                rotate(-1.2f, Offset(W / 2, y + texts / 2)) {
                    this@Painting.torn(Rect(PAD - 30f, y - 34f, W - PAD + 30f, y + texts + 34f), this@Painting.look.panel, seed = slide.hashCode())
                    drawText(heading, topLeft = Offset(PAD, y)); y += heading.size.height + 12f
                    detail?.let { drawText(it, topLeft = Offset(PAD, y)) }
                }
                return
            }
            heading?.let { drawText(it, topLeft = Offset(PAD, y)); y += it.size.height + 12f }
            detail?.let { drawText(it, topLeft = Offset(PAD, y)) }
        }

        /** Dónde va cada foto según cuántas lleva la diapositiva. */
        fun layout(kind: SlideKind, a: Rect, gap: Float): List<Rect> = when (kind) {
            SlideKind.TWO -> {
                val h = (a.height - gap) / 2
                listOf(Rect(a.left, a.top, a.right, a.top + h), Rect(a.left, a.top + h + gap, a.right, a.bottom))
            }
            SlideKind.THREE -> {
                val h = (a.height - gap) * 0.58f
                val w = (a.width - gap) / 2
                listOf(
                    Rect(a.left, a.top, a.right, a.top + h),
                    Rect(a.left, a.top + h + gap, a.left + w, a.bottom),
                    Rect(a.left + w + gap, a.top + h + gap, a.right, a.bottom),
                )
            }
            SlideKind.FOUR -> {
                val w = (a.width - gap) / 2
                val h = (a.height - gap) / 2
                listOf(
                    Rect(a.left, a.top, a.left + w, a.top + h), Rect(a.left + w + gap, a.top, a.right, a.top + h),
                    Rect(a.left, a.top + h + gap, a.left + w, a.bottom), Rect(a.left + w + gap, a.top + h + gap, a.right, a.bottom),
                )
            }
            else -> listOf(a)
        }

        // ——— Nota (un momento solo con texto) ———

        fun note(slide: Slide) {
            val top = if (look.frame == Frame.FILM) filmStrips() + 40f else PAD
            val width = W - 2 * PAD - 2 * 56f
            val text = slide.heading.orEmpty()
            val body = measure(text, style(if (text.length < 120) 64 else 48, look.ink, line = 1.3f), width, maxLines = 12)
            val detail = measure(slide.detail.orEmpty(), style(36, look.muted), width)
            val quote = measure("“", style(200, look.accent.takeIf { look.frame != Frame.ROUND } ?: colors.primary, bold = true, line = 1f), width)
            val inner = quote.size.height * 0.55f + body.size.height + 36f + detail.size.height
            val panel = Rect(PAD, max(top, (H - inner - 2 * 64f) / 2), W - PAD, 0f).let {
                Rect(it.left, it.top, it.right, it.top + inner + 2 * 64f)
            }
            when (look.frame) {
                Frame.BORDER -> torn(panel, look.panel, seed = text.hashCode())
                Frame.BLEED -> drawRect(look.panel, Offset(0f, panel.top - 40f), Size(W, panel.height + 80f))
                else -> drawRoundRect(look.panel, panel.topLeft, panel.size, CornerRadius(56f))
            }
            var y = panel.top + 40f
            drawText(quote, topLeft = Offset(panel.left + 56f, y - quote.size.height * 0.2f)); y += quote.size.height * 0.55f
            drawText(body, topLeft = Offset(panel.left + 56f, y)); y += body.size.height + 36f
            drawText(detail, topLeft = Offset(panel.left + 56f, y))
        }

        // ——— Cierre ———

        fun closing(slide: Slide) {
            if (look.frame == Frame.FILM) filmStrips()
            val logo = 260f
            val center = Offset(W / 2, H * 0.36f)
            drawCircle(if (look.frame == Frame.ROUND || look.frame == Frame.POLAROID) colors.card else look.panel, logo * 0.62f, center)
            drawCrane(colors, logo, center)
            val width = W - 2 * PAD
            val title = measure(slide.heading.orEmpty(), style(76, look.ink, bold = true, line = 1.1f, align = TextAlign.Center), width, maxLines = 2)
            val detail = measure(slide.detail.orEmpty(), style(40, look.muted, align = TextAlign.Center), width, maxLines = 2)
            val made = measure(T.madeWith, style(32, look.muted, bold = true, align = TextAlign.Center), width)
            var y = center.y + logo * 0.62f + 64f
            drawText(title, topLeft = Offset(PAD, y)); y += title.size.height + 20f
            drawText(detail, topLeft = Offset(PAD, y))
            drawText(made, topLeft = Offset(PAD, H - PAD - made.size.height - (if (look.frame == Frame.FILM) 70f else 0f)))
        }

        // ——— Piezas ———

        /** Una foto en su marco, según la plantilla. */
        fun framed(photo: Painter?, rect: Rect, angle: Float) {
            when (look.frame) {
                Frame.ROUND -> picture(photo, rect, 44f)
                Frame.BLEED, Frame.FILM -> picture(photo, rect, if (look.frame == Frame.FILM) 6f else 0f)
                Frame.POLAROID, Frame.BORDER -> {
                    val polaroid = look.frame == Frame.POLAROID
                    val (side, bottom) = if (polaroid) 22f to 80f else 16f to 16f
                    rotate(angle, rect.center) {
                        // Una sombra suave debajo del papel.
                        drawRect(Color.Black.copy(alpha = 0.14f), Offset(rect.left + 6f, rect.top + 10f), rect.size)
                        drawRect(if (polaroid) Color(0xFFFFFEFB) else Color(0xFFF7F1E6), rect.topLeft, rect.size)
                        this@Painting.picture(photo, Rect(rect.left + side, rect.top + side, rect.right - side, rect.bottom - bottom), 0f)
                    }
                }
            }
        }

        /** La foto recortada para llenar [rect] (como ContentScale.Crop); sin foto, el rosa con la grulla. */
        fun picture(photo: Painter?, rect: Rect, radius: Float) {
            if (rect.width <= 0f || rect.height <= 0f) return
            clipPath(Path().apply { addRoundRect(RoundRect(rect, CornerRadius(radius))) }) {
                val source = photo?.intrinsicSize
                if (photo == null || source == null || source.width <= 0f || source.height <= 0f || source.width.isNaN()) {
                    drawRect(this@Painting.colors.primary, rect.topLeft, rect.size)
                    val side = minOf(rect.width, rect.height) * 0.7f
                    drawCrane(this@Painting.colors, side, rect.center)
                    if (photo != null) with(photo) { translate(rect.left, rect.top) { draw(rect.size) } }
                } else {
                    val s = max(rect.width / source.width, rect.height / source.height)
                    val drawn = Size(source.width * s, source.height * s)
                    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
                        translate(rect.left + (rect.width - drawn.width) / 2, rect.top + (rect.height - drawn.height) / 2) {
                            with(photo) { draw(drawn) }
                        }
                    }
                }
            }
        }

        /** Oscurece la parte de abajo para que el texto blanco se lea sobre cualquier foto. */
        fun scrim(height: Float) = drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)), startY = H - height, endY = H),
            Offset(0f, H - height), Size(W, height),
        )

        /** Las tiras de película de arriba y abajo; devuelve dónde empieza el hueco de las fotos. */
        fun filmStrips(): Float {
            val band = 70f
            val hole = Color(0xFF2E2836)
            for (top in listOf(0f, H - band)) {
                var x = 26f
                while (x < W) {
                    drawRoundRect(hole, Offset(x, top + 22f), Size(34f, 26f), CornerRadius(6f))
                    x += 64f
                }
            }
            return band + 40f
        }

        /** Un trozo de papel con los bordes rasgados; [seed] para que cada uno sea distinto pero estable. */
        fun torn(rect: Rect, color: Color, seed: Int) {
            var r = seed.toLong() and 0x7fffffff
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 1000) / 1000f }
            val path = Path()
            val step = 26f
            path.moveTo(rect.left, rect.top + next() * 14f)
            var x = rect.left
            while (x < rect.right) { x = minOf(x + step, rect.right); path.lineTo(x, rect.top + next() * 16f) }
            var y = rect.top
            while (y < rect.bottom) { y = minOf(y + step, rect.bottom); path.lineTo(rect.right - next() * 16f, y) }
            x = rect.right
            while (x > rect.left) { x = maxOf(x - step, rect.left); path.lineTo(x, rect.bottom - next() * 16f) }
            y = rect.bottom
            while (y > rect.top) { y = maxOf(y - step, rect.top); path.lineTo(rect.left + next() * 16f, y) }
            path.close()
            translate(6f, 10f) { drawPath(path, Color.Black.copy(alpha = 0.18f)) }
            drawPath(path, color)
        }

        /** Unas motas para que el cartón no parezca un color plano. */
        fun grain() {
            var r = 42L
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 10000) / 10000f }
            repeat(900) {
                val dark = next() > 0.5f
                drawCircle(
                    (if (dark) Color(0xFF8A6744) else Color(0xFFE2C39C)).copy(alpha = 0.35f),
                    1.5f + next() * 2.5f, Offset(next() * W, next() * H),
                )
            }
        }
    }
}
