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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * El dibujo de cada diapositiva, en 1080×1350 (el 4:5 de Instagram).
 * - Clásico: una foto grande y las demás pequeñas debajo.
 * - Columnas: las fotos del mismo tamaño, en columnas.
 * - Rasgado: la foto rota en trozos y el texto en un cartón rasgado.
 * - Decorado: fondo con confeti o estrellas y las fotos pegadas con cinta.
 * Las gratis llevan abajo la barra con la grulla, el nombre y el eslogan.
 */
object CarouselArt {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val W = WIDTH.toFloat()
    private const val H = HEIGHT.toFloat()
    private const val PAD = 64f
    private const val GAP = 16f
    private const val BAR = 124f

    private val Paper = Color(0xFFEFE8DC)
    private val Cardboard = Color(0xFFD7B68C)
    private val PaperInk = Color(0xFF2B2320)
    private val PaperMuted = Color(0xFF5E5148)
    private val Sun = Color(0xFFFFD98E)

    /**
     * Dibuja [slide] con [template]. [photos] son las fotos ya cargadas, por ruta; si falta una, va
     * un hueco rosa con la grulla. [kind] elige el adorno del fondo de «Decorado». [scale] menor que 1
     * da una vista previa más ligera.
     */
    fun draw(
        slide: Slide, template: CarouselTemplate, kind: ExperienceKind, photos: Map<String, Painter?>,
        measurer: TextMeasurer, family: FontFamily?, colors: Palette, scale: Float = 1f,
    ): ImageBitmap {
        val bitmap = ImageBitmap((W * scale).toInt(), (H * scale).toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            scale(scale, scale, pivot = Offset.Zero) {
                with(Painting(template, kind, photos, measurer, family, colors, this)) { slide(slide) }
            }
        }
        return bitmap
    }

    private class Painting(
        val template: CarouselTemplate, val kind: ExperienceKind, val photos: Map<String, Painter?>,
        val measurer: TextMeasurer, val family: FontFamily?, val colors: Palette, val density: Density,
    ) {
        val paper = template == CarouselTemplate.TORN
        val background = when (template) {
            CarouselTemplate.COLUMNS -> colors.card
            CarouselTemplate.TORN -> Paper
            else -> colors.background
        }
        val ink = if (paper) PaperInk else colors.ink
        val muted = if (paper) PaperMuted else colors.muted
        /** Hasta dónde llega el contenido: en las gratis, la barra se queda el final. */
        val bottom = if (template.free) H - BAR else H

        fun style(size: Int, color: Color, bold: Boolean = false, line: Float = 1.25f, align: TextAlign = TextAlign.Start) = TextStyle(
            fontFamily = family, fontSize = size.sp, lineHeight = (size * line).sp, color = color, textAlign = align,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )

        /** Con [fill], el texto ocupa todo [width] (para centrarlo o alinearlo); sin él, solo lo que mide. */
        fun measure(text: String, style: TextStyle, width: Float, maxLines: Int = Int.MAX_VALUE, fill: Boolean = true): TextLayoutResult =
            measurer.measure(
                text, style, TextOverflow.Ellipsis, maxLines = maxLines,
                constraints = Constraints(minWidth = if (fill) width.toInt() else 0, maxWidth = width.toInt()), density = density,
            )

        fun painter(slide: Slide, index: Int) = slide.photos.getOrNull(index)?.let { photos[it.attachment.relativePath] }

        fun DrawScope.slide(slide: Slide) {
            drawRect(background)
            if (template == CarouselTemplate.DECOR) pattern()
            when (slide.kind) {
                SlideKind.COVER -> cover(slide)
                SlideKind.NOTE -> note(slide)
                SlideKind.CLOSING -> closing(slide)
                else -> photoSlide(slide)
            }
            if (template.free) bar()
        }

        // ——— Textos ———

        /** El título de la portada: lo de encima, el título y la fecha, uno debajo de otro. */
        fun coverTexts(slide: Slide, width: Float, align: TextAlign = TextAlign.Start, big: Int = 86): List<TextLayoutResult> = listOf(
            measure(slide.lead.orEmpty(), style(38, muted, align = align), width),
            measure(slide.heading.orEmpty(), style(big, ink, bold = true, line = 1.08f, align = align), width, maxLines = 2),
            measure(slide.detail.orEmpty(), style(38, muted, align = align), width),
        )

        /** Lo escrito en el momento y, debajo, el día, la hora y el sitio. */
        fun captionTexts(slide: Slide, width: Float, fill: Boolean = true): List<TextLayoutResult> = listOfNotNull(
            slide.heading?.let { measure(it, style(if (it.length < 90) 46 else 38, ink), width, maxLines = 4, fill = fill) },
            (slide.detail ?: slide.photos.firstOrNull()?.caption)?.let { measure(it, style(32, muted), width, maxLines = 2, fill = fill) },
        )

        fun List<TextLayoutResult>.height(gap: Float) = if (isEmpty()) 0f else sumOf { it.size.height }.toFloat() + gap * (size - 1)

        fun DrawScope.stack(texts: List<TextLayoutResult>, left: Float, top: Float, gap: Float) {
            var y = top
            texts.forEach { drawText(it, topLeft = Offset(left, y)); y += it.size.height + gap }
        }

        // ——— Portada ———

        fun DrawScope.cover(slide: Slide) {
            val photo = painter(slide, 0)
            when (template) {
                CarouselTemplate.CLASSIC -> {
                    val texts = coverTexts(slide, W - 2 * PAD)
                    val textTop = bottom - PAD * 0.7f - texts.height(8f)
                    picture(photo, Rect(PAD, PAD, W - PAD, textTop - 40f), 48f)
                    stack(texts, PAD, textTop, 8f)
                }
                CarouselTemplate.COLUMNS -> {
                    // El título arriba y la foto partida en tres columnas.
                    val texts = coverTexts(slide, W - 2 * PAD)
                    stack(texts, PAD, PAD, 8f)
                    val top = PAD + texts.height(8f) + 44f
                    val w = (W - 2 * PAD - 2 * 14f) / 3
                    val whole = Rect(PAD, top, W - PAD, bottom - PAD * 0.7f)
                    for (i in 0..2) {
                        val column = Rect(PAD + i * (w + 14f), top, PAD + i * (w + 14f) + w, whole.bottom)
                        clipPath(Path().apply { addRoundRect(RoundRect(column, CornerRadius(22f))) }) { picture(photo, whole, 0f) }
                    }
                }
                CarouselTemplate.TORN -> {
                    tornPhoto(photo, Rect(0f, 0f, W, bottom), seed = 3)
                    label(coverTexts(slide, W - 2 * 170f, TextAlign.Center, big = 90), center = Offset(W / 2, bottom * 0.56f), width = W - 2 * 110f, angle = -3f, seed = 7)
                }
                CarouselTemplate.DECOR -> {
                    val texts = coverTexts(slide, W - 2 * PAD - 2 * 44f)
                    val card = texts.height(8f) + 2 * 40f
                    val cardTop = bottom - PAD - card
                    print(photo, Rect(PAD + 30f, PAD + 30f, W - PAD - 30f, cardTop - 50f), angle = -2.5f, seed = 1)
                    drawRoundRect(colors.card, Offset(PAD, cardTop), Size(W - 2 * PAD, card), CornerRadius(44f))
                    stack(texts, PAD + 44f, cardTop + 40f, 8f)
                }
            }
        }

        // ——— Fotos ———

        fun DrawScope.photoSlide(slide: Slide) {
            val n = slide.photos.size.coerceAtLeast(1)
            when (template) {
                CarouselTemplate.CLASSIC, CarouselTemplate.COLUMNS -> {
                    val texts = captionTexts(slide, W - 2 * PAD)
                    val textHeight = texts.height(10f)
                    val area = Rect(PAD, PAD, W - PAD, bottom - PAD * 0.7f - if (textHeight > 0f) textHeight + 36f else 0f)
                    val rects = if (template == CarouselTemplate.CLASSIC) classic(area, n) else columns(area, n)
                    rects.forEachIndexed { i, r -> picture(painter(slide, i), r, if (template == CarouselTemplate.CLASSIC) 36f else 22f) }
                    stack(texts, PAD, area.bottom + 36f, 10f)
                }
                CarouselTemplate.TORN -> {
                    if (n == 1) tornPhoto(painter(slide, 0), Rect(0f, 0f, W, bottom), seed = slide.hashCode())
                    else {
                        val mid = bottom / 2
                        torn(painter(slide, 0), Rect(0f, 0f, W, mid + 30f), tornTop = false, seed = slide.hashCode(), angle = -1.2f)
                        torn(painter(slide, 1), Rect(0f, mid - 10f, W, bottom), tornTop = true, seed = slide.hashCode() + 1, angle = 1f)
                    }
                    // El cartón, del ancho de lo que lleva: una hora sola va en un trozo pequeño.
                    val texts = captionTexts(slide, W - 2 * 130f, fill = false)
                    if (texts.isNotEmpty()) {
                        val h = texts.height(10f) + 2 * 50f
                        val width = texts.maxOf { it.size.width } + 2 * 64f
                        label(texts, center = Offset(W / 2, bottom - 80f - h / 2), width = width, angle = -1.5f, seed = slide.hashCode() + 2)
                    }
                }
                CarouselTemplate.DECOR -> {
                    val texts = captionTexts(slide, W - 2 * PAD - 2 * 40f)
                    val card = if (texts.isEmpty()) 0f else texts.height(10f) + 2 * 34f
                    val area = Rect(PAD, PAD, W - PAD, bottom - PAD - if (card > 0f) card + 30f else 0f)
                    scrapbook(area, n).forEachIndexed { i, (r, angle) -> print(painter(slide, i), r, angle, seed = i) }
                    if (card > 0f) {
                        drawRoundRect(colors.card, Offset(PAD, bottom - PAD - card), Size(W - 2 * PAD, card), CornerRadius(40f))
                        stack(texts, PAD + 40f, bottom - PAD - card + 34f, 10f)
                    }
                }
            }
        }

        /** Una grande arriba y las demás, iguales, debajo. */
        fun classic(a: Rect, n: Int): List<Rect> {
            if (n == 1) return listOf(a)
            val big = (a.height - GAP) * 0.62f
            val rest = n - 1
            val w = (a.width - GAP * (rest - 1)) / rest
            return listOf(Rect(a.left, a.top, a.right, a.top + big)) +
                List(rest) { i -> Rect(a.left + i * (w + GAP), a.top + big + GAP, a.left + i * (w + GAP) + w, a.bottom) }
        }

        /** Todas del mismo tamaño, una al lado de otra. */
        fun columns(a: Rect, n: Int): List<Rect> {
            val gap = 14f
            val w = (a.width - gap * (n - 1)) / n
            return List(n) { i -> Rect(a.left + i * (w + gap), a.top, a.left + i * (w + gap) + w, a.bottom) }
        }

        /** Fotos pegadas a mano: un poco torcidas y montadas unas sobre otras. */
        fun scrapbook(a: Rect, n: Int): List<Pair<Rect, Float>> = when (n) {
            1 -> listOf(Rect(a.left + 30f, a.top + 30f, a.right - 30f, a.bottom - 20f) to -2f)
            2 -> {
                val h = a.height * 0.54f
                listOf(
                    Rect(a.left, a.top + 20f, a.left + a.width * 0.78f, a.top + 20f + h) to -3f,
                    Rect(a.right - a.width * 0.78f, a.bottom - h, a.right, a.bottom) to 2.5f,
                )
            }
            else -> {
                val h = a.height * 0.52f
                val w = a.width * 0.54f
                listOf(
                    Rect(a.left + a.width * 0.08f, a.top + 10f, a.right - a.width * 0.08f, a.top + 10f + h) to -1.5f,
                    Rect(a.left, a.bottom - h * 0.86f, a.left + w, a.bottom) to 3f,
                    Rect(a.right - w, a.bottom - h * 0.86f - 20f, a.right, a.bottom - 20f) to -2.5f,
                )
            }
        }

        // ——— Nota (un momento solo con texto) ———

        fun DrawScope.note(slide: Slide) {
            val text = slide.heading.orEmpty()
            val inset = 56f
            val width = W - 2 * PAD - 2 * inset
            val quote = measure("“", style(190, if (paper) Color(0xFF9C6B3C) else colors.primary, bold = true, line = 1f), width)
            val texts = listOf(
                measure(text, style(if (text.length < 120) 62 else 46, ink, line = 1.3f), width, maxLines = 11),
                measure(slide.detail.orEmpty(), style(34, muted), width),
            )
            val inner = quote.size.height * 0.5f + texts.height(34f)
            val height = inner + 2 * 60f
            val top = max(PAD, (bottom - height) / 2)
            when (template) {
                CarouselTemplate.TORN -> rotate(-1.5f, Offset(W / 2, top + height / 2)) {
                    tornPaper(Rect(PAD - 10f, top, W - PAD + 10f, top + height), Cardboard, seed = text.hashCode())
                    drawText(quote, topLeft = Offset(PAD + inset, top + 30f))
                    stack(texts, PAD + inset, top + 60f + quote.size.height * 0.5f, 34f)
                }
                else -> {
                    drawRoundRect(if (template == CarouselTemplate.COLUMNS) colors.background else colors.card, Offset(PAD, top), Size(W - 2 * PAD, height), CornerRadius(56f))
                    if (template == CarouselTemplate.DECOR) tape(Offset(W / 2, top), -4f)
                    drawText(quote, topLeft = Offset(PAD + inset, top + 30f))
                    stack(texts, PAD + inset, top + 60f + quote.size.height * 0.5f, 34f)
                }
            }
        }

        // ——— Cierre ———

        fun DrawScope.closing(slide: Slide) {
            val logo = 250f
            val center = Offset(W / 2, bottom * 0.38f)
            drawCircle(if (template == CarouselTemplate.COLUMNS) colors.background else if (paper) Cardboard else colors.card, logo * 0.62f, center)
            drawCrane(colors, logo, center)
            val texts = listOf(
                measure(slide.heading.orEmpty(), style(74, ink, bold = true, line = 1.1f, align = TextAlign.Center), W - 2 * PAD, maxLines = 2),
                measure(slide.detail.orEmpty(), style(40, muted, align = TextAlign.Center), W - 2 * PAD, maxLines = 2),
            )
            stack(texts, PAD, center.y + logo * 0.62f + 60f, 18f)
            // Las gratis ya lo dicen en la barra.
            if (!template.free) {
                val made = measure(T.madeWith, style(32, muted, bold = true, align = TextAlign.Center), W - 2 * PAD)
                drawText(made, topLeft = Offset(PAD, H - PAD - made.size.height))
            }
        }

        // ——— Piezas ———

        /** La barra de las plantillas gratis: la grulla, «Tokimichi» y el eslogan. */
        fun DrawScope.bar() {
            val top = H - BAR
            drawRect(if (template == CarouselTemplate.COLUMNS) colors.background else colors.card, Offset(0f, top), Size(W, BAR))
            drawLine(colors.line, Offset(0f, top), Offset(W, top), strokeWidth = 3f)
            val logo = 76f
            val c = Offset(PAD + logo / 2, top + BAR / 2)
            drawCircle(colors.primary, logo / 2, c)
            drawCrane(colors, logo, c)
            val name = measure("Tokimichi", style(38, colors.ink, bold = true), 260f)
            drawText(name, topLeft = Offset(PAD + logo + 20f, top + (BAR - name.size.height) / 2))
            val sloganWidth = W - 2 * PAD - logo - 20f - 260f
            val slogan = measure(T.slogan, style(30, colors.muted, align = TextAlign.End), sloganWidth, maxLines = 2)
            drawText(slogan, topLeft = Offset(W - PAD - sloganWidth, top + (BAR - slogan.size.height) / 2))
        }

        /** La foto recortada para llenar [rect] (como ContentScale.Crop); sin foto, el rosa con la grulla. */
        fun DrawScope.picture(photo: Painter?, rect: Rect, radius: Float) {
            if (rect.width <= 0f || rect.height <= 0f) return
            clipPath(Path().apply { addRoundRect(RoundRect(rect, CornerRadius(radius))) }) {
                val source = photo?.intrinsicSize
                if (photo == null || source == null || source.width <= 0f || source.height <= 0f || source.width.isNaN()) {
                    drawRect(colors.primary, rect.topLeft, rect.size)
                    drawCrane(colors, minOf(rect.width, rect.height) * 0.7f, rect.center)
                } else {
                    val s = max(rect.width / source.width, rect.height / source.height)
                    val drawn = Size(source.width * s, source.height * s)
                    translate(rect.left + (rect.width - drawn.width) / 2, rect.top + (rect.height - drawn.height) / 2) {
                        with(photo) { draw(drawn) }
                    }
                }
            }
        }

        /** Una foto en papel con borde blanco, torcida y pegada con un trozo de cinta. */
        fun DrawScope.print(photo: Painter?, rect: Rect, angle: Float, seed: Int) {
            rotate(angle, rect.center) {
                drawRoundRect(Color.Black.copy(alpha = 0.14f), Offset(rect.left + 6f, rect.top + 12f), rect.size, CornerRadius(8f))
                drawRoundRect(Color(0xFFFFFEFB), rect.topLeft, rect.size, CornerRadius(8f))
                picture(photo, Rect(rect.left + 18f, rect.top + 18f, rect.right - 18f, rect.bottom - 18f), 4f)
            }
            tape(Offset(rect.center.x + (seed % 3 - 1) * 60f, rect.top + 4f), if (seed % 2 == 0) -6f else 5f)
        }

        /** Un trozo de cinta adhesiva medio transparente. */
        fun DrawScope.tape(center: Offset, angle: Float) {
            rotate(angle, center) {
                drawRect(colors.soft.copy(alpha = 0.85f), Offset(center.x - 90f, center.y - 26f), Size(180f, 52f))
            }
        }

        /** La foto a sangre, rota en dos trozos por una línea en diagonal que deja ver el papel. */
        fun DrawScope.tornPhoto(photo: Painter?, rect: Rect, seed: Int) {
            val y1 = rect.top + rect.height * 0.42f
            val y2 = rect.top + rect.height * 0.30f
            val edge = jagged(Offset(rect.left - 20f, y1), Offset(rect.right + 20f, y2), seed)
            val upper = Path().apply {
                moveTo(rect.left - 20f, rect.top - 20f); lineTo(rect.right + 20f, rect.top - 20f)
                edge.asReversed().forEach { lineTo(it.x, it.y) }
                close()
            }
            val lower = Path().apply {
                moveTo(edge.first().x, edge.first().y)
                edge.forEach { lineTo(it.x, it.y) }
                lineTo(rect.right + 20f, rect.bottom + 20f); lineTo(rect.left - 20f, rect.bottom + 20f)
                close()
            }
            // Cada trozo se mueve un poco, como si se hubiera roto la foto de verdad.
            translate(0f, -14f) { rotate(-1.2f, rect.center) { clipPath(upper) { picture(photo, rect, 0f) } } }
            translate(8f, 22f) { rotate(1f, rect.center) { clipPath(lower) { picture(photo, rect, 0f) } } }
        }

        /** Una foto con un borde rasgado: el de abajo, o el de arriba si [tornTop]. */
        fun DrawScope.torn(photo: Painter?, rect: Rect, tornTop: Boolean, seed: Int, angle: Float) {
            val y = if (tornTop) rect.top else rect.bottom
            val edge = jagged(Offset(rect.left - 20f, y), Offset(rect.right + 20f, y), seed)
            val path = Path().apply {
                if (tornTop) {
                    moveTo(edge.first().x, edge.first().y); edge.forEach { lineTo(it.x, it.y) }
                    lineTo(rect.right + 20f, rect.bottom + 20f); lineTo(rect.left - 20f, rect.bottom + 20f)
                } else {
                    moveTo(rect.left - 20f, rect.top - 20f); lineTo(rect.right + 20f, rect.top - 20f)
                    edge.asReversed().forEach { lineTo(it.x, it.y) }
                }
                close()
            }
            rotate(angle, rect.center) { clipPath(path) { picture(photo, rect, 0f) } }
        }

        /** El texto en un trozo de cartón rasgado, centrado en [center]. */
        fun DrawScope.label(texts: List<TextLayoutResult>, center: Offset, width: Float, angle: Float, seed: Int) {
            val height = texts.height(10f) + 2 * 50f
            val rect = Rect(center.x - width / 2, center.y - height / 2, center.x + width / 2, center.y + height / 2)
            rotate(angle, center) {
                tornPaper(rect, Cardboard, seed)
                val textWidth = texts.maxOf { it.size.width }
                stack(texts, center.x - textWidth / 2, rect.top + 50f, 10f)
            }
        }

        /** Un trozo de papel con los cuatro bordes rasgados. */
        fun DrawScope.tornPaper(rect: Rect, color: Color, seed: Int) {
            val top = jagged(rect.topLeft, rect.topRight, seed, amplitude = 10f)
            val right = jagged(rect.topRight, rect.bottomRight, seed + 1, amplitude = 10f)
            val bottomEdge = jagged(rect.bottomRight, rect.bottomLeft, seed + 2, amplitude = 10f)
            val left = jagged(rect.bottomLeft, rect.topLeft, seed + 3, amplitude = 10f)
            val path = Path().apply {
                moveTo(top.first().x, top.first().y)
                (top + right + bottomEdge + left).forEach { lineTo(it.x, it.y) }
                close()
            }
            translate(6f, 12f) { drawPath(path, Color.Black.copy(alpha = 0.22f)) }
            drawPath(path, color)
            // La fibra del cartón: unas rayitas más oscuras.
            var r = seed.toLong() and 0x7fffffff
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 10000) / 10000f }
            clipPath(path) {
                repeat(260) {
                    val x = rect.left + next() * rect.width
                    val y = rect.top + next() * rect.height
                    drawLine(Color(0xFF8E6A43).copy(alpha = 0.22f), Offset(x, y), Offset(x + 6f + next() * 10f, y + 1f), strokeWidth = 2f)
                }
            }
        }

        /** Puntos de una línea de [from] a [to] con dientes, como un borde roto. */
        fun jagged(from: Offset, to: Offset, seed: Int, amplitude: Float = 16f): List<Offset> {
            var r = seed.toLong() and 0x7fffffff
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 1000) / 1000f }
            val dx = to.x - from.x
            val dy = to.y - from.y
            val length = kotlin.math.sqrt(dx * dx + dy * dy)
            val steps = (length / 22f).toInt().coerceAtLeast(2)
            val nx = -dy / length
            val ny = dx / length
            return List(steps + 1) { i ->
                val t = i.toFloat() / steps
                val off = if (i == 0 || i == steps) 0f else (next() - 0.5f) * 2 * amplitude
                Offset(from.x + dx * t + nx * off, from.y + dy * t + ny * off)
            }
        }

        /** El fondo de «Decorado»: confeti en las celebraciones y estrellitas en lo demás. */
        fun DrawScope.pattern() {
            var r = 1234L + kind.ordinal
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 10000) / 10000f }
            val palette = listOf(colors.primary, colors.soft, Sun)
            val party = kind in setOf(ExperienceKind.BIRTHDAY, ExperienceKind.PARTY, ExperienceKind.MEETUP, ExperienceKind.FAMILY)
            repeat(if (party) 110 else 70) {
                val c = Offset(next() * W, next() * H)
                val color = palette[(next() * palette.size).toInt().coerceAtMost(palette.lastIndex)].copy(alpha = 0.8f)
                if (party) {
                    if (next() > 0.5f) drawCircle(color, 6f + next() * 8f, c)
                    else rotate(next() * 180f, c) { drawRoundRect(color, Offset(c.x - 16f, c.y - 6f), Size(32f, 12f), CornerRadius(4f)) }
                } else {
                    sparkle(c, 10f + next() * 16f, color)
                }
            }
        }

        /** Una estrellita de cuatro puntas. */
        fun DrawScope.sparkle(c: Offset, size: Float, color: Color) {
            val path = Path()
            for (i in 0 until 8) {
                val a = i * PI / 4 - PI / 2
                val radius = if (i % 2 == 0) size else size * 0.3f
                val p = Offset(c.x + (cos(a) * radius).toFloat(), c.y + (sin(a) * radius).toFloat())
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            path.close()
            drawPath(path, color)
        }
    }
}
