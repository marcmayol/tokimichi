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
import kotlin.math.max
import kotlin.math.sqrt

/**
 * El dibujo de cada diapositiva, en 1080×1350 (el 4:5 de Instagram).
 * - Clásico: una foto grande y las demás pequeñas debajo.
 * - Columnas: las fotos del mismo tamaño, en columnas.
 * - Rasgado: una foto de fondo y las demás encima, arrancadas de una hoja; el título en una cinta.
 * - Decorado: papel crema y las fotos impresas, unas sobre otras, como una página de álbum.
 * Las gratis llevan abajo la barra con la grulla, el nombre y el eslogan.
 */
object CarouselArt {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val W = WIDTH.toFloat()
    private const val H = HEIGHT.toFloat()
    private const val PAD = 64f
    private const val GAP = 16f
    /** Lo que mide la barra de Tokimichi de las plantillas gratis. */
    const val BAR = 124f

    private val Paper = Color(0xFFEFE8DC)
    private val Cream = Color(0xFFF4EFE7)
    private val Cardboard = Color(0xFFD7B68C)
    private val PaperInk = Color(0xFF2B2320)
    private val PaperMuted = Color(0xFF5E5148)
    private val Terracotta = Color(0xFFB9573F)
    private val TornWhite = Color(0xFFF6F3ED)
    private val Tape = Color(0xFF1D1C1C)

    /**
     * Dibuja [slide] con [template]. [photos] son las fotos ya cargadas, por ruta; si falta una, va
     * un hueco rosa con la grulla. [scale] menor que 1 da una vista previa más ligera.
     */
    fun draw(
        slide: Slide, template: CarouselTemplate, photos: Map<String, Painter?>,
        measurer: TextMeasurer, family: FontFamily?, colors: Palette, scale: Float = 1f,
    ): ImageBitmap {
        val bitmap = ImageBitmap((W * scale).toInt(), (H * scale).toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            scale(scale, scale, pivot = Offset.Zero) {
                with(Painting(template, photos, measurer, family, colors, this)) { slide(slide) }
            }
        }
        return bitmap
    }

    /** Los pinceles de un estilo; también los usa el álbum continuo ([AlbumArt]). */
    internal class Painting(
        val template: CarouselTemplate, val photos: Map<String, Painter?>,
        val measurer: TextMeasurer, val family: FontFamily?, val colors: Palette, val density: Density,
    ) {
        /** Rasgado y Decorado van sobre papel, con sus propios colores; las gratis, con los de la app. */
        val paper = template == CarouselTemplate.TORN || template == CarouselTemplate.DECOR
        val background = when (template) {
            CarouselTemplate.COLUMNS -> colors.card
            CarouselTemplate.TORN -> Paper
            CarouselTemplate.DECOR -> Cream
            else -> colors.background
        }
        val ink = if (paper) PaperInk else colors.ink
        val muted = if (paper) PaperMuted else colors.muted
        /** Hasta dónde llega el contenido: en las gratis, la barra se queda el final. */
        val bottom = if (template.free) H - BAR else H
        /** El color de las fechas y los pies. */
        val accent = when (template) {
            CarouselTemplate.DECOR -> Terracotta
            CarouselTemplate.TORN -> PaperInk
            else -> colors.muted
        }
        /** El círculo donde va la grulla del cierre. */
        val badge = when (template) {
            CarouselTemplate.COLUMNS -> colors.background
            CarouselTemplate.TORN -> Cardboard
            CarouselTemplate.DECOR -> Color.White
            else -> colors.card
        }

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
            drawRect(background, Offset.Zero, Size(W, H))
            if (paper) grain()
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
        fun coverTexts(slide: Slide, width: Float): List<TextLayoutResult> = listOf(
            measure(slide.lead.orEmpty(), style(38, muted), width),
            measure(slide.heading.orEmpty(), style(86, ink, bold = true, line = 1.08f), width, maxLines = 2),
            measure(slide.detail.orEmpty(), style(38, muted), width),
        )

        /** Lo escrito en el momento y, debajo, el día, la hora y el sitio. */
        fun captionTexts(slide: Slide, width: Float): List<TextLayoutResult> = listOfNotNull(
            slide.heading?.let { measure(it, style(if (it.length < 90) 46 else 38, ink), width, maxLines = 4) },
            detailOf(slide)?.let { measure(it, style(32, muted), width, maxLines = 2) },
        )

        fun detailOf(slide: Slide) = slide.detail ?: slide.photos.firstOrNull()?.caption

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
                    collage(slide)
                    val title = measure(
                        slide.heading.orEmpty().uppercase(), style(72, Color.White, bold = true, line = 1.05f).copy(letterSpacing = 10.sp),
                        W - 2 * PAD - 120f, maxLines = 2, fill = false,
                    )
                    val small = listOf(
                        measure(slide.lead.orEmpty(), style(32, PaperMuted), 640f, fill = false),
                        measure(slide.detail.orEmpty(), style(32, PaperInk, bold = true), 640f, fill = false),
                    )
                    val smallWidth = small.maxOf { it.size.width } + 2 * 40f
                    val smallTop = H - PAD - small.height(6f) - 2 * 40f
                    val titleTop = smallTop - title.size.height - 2 * 22f - 40f
                    tapeLabel(listOf(title), Offset(PAD, titleTop), angle = -5f)
                    scrap(small, Offset(W - PAD - smallWidth, smallTop), angle = 3f, seed = 5)
                }
                CarouselTemplate.DECOR -> {
                    // Como una página de álbum: el título arriba y las fotos impresas, unas sobre otras.
                    val texts = listOf(
                        measure(slide.lead.orEmpty().uppercase(), style(30, PaperMuted, bold = true).copy(letterSpacing = 6.sp), W - 2 * PAD),
                        measure(slide.heading.orEmpty(), style(96, PaperInk, bold = true, line = 1.02f), W - 2 * PAD, maxLines = 2),
                        measure(slide.detail.orEmpty(), style(38, Terracotta, bold = true), W - 2 * PAD),
                    )
                    stack(texts, PAD, PAD, 6f)
                    prints(slide, Rect(PAD - 10f, PAD + texts.height(6f) + 56f, W - PAD + 10f, bottom - PAD))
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
                    collage(slide)
                    // Lo escrito, en un recorte de papel; el día, la hora y el sitio, en la cinta.
                    var y = H - PAD - 30f
                    slide.heading?.let {
                        val texts = listOf(measure(it, style(if (it.length < 90) 42 else 34, PaperInk), W - 2 * PAD - 140f, maxLines = 4, fill = false))
                        y -= texts.height(0f) + 2 * 40f
                        scrap(texts, Offset(PAD + 10f, y), angle = -2f, seed = it.hashCode())
                    }
                    detailOf(slide)?.let {
                        val tape = measure(it.uppercase(), style(30, Color.White, bold = true).copy(letterSpacing = 5.sp), W - 2 * PAD - 140f, maxLines = 2, fill = false)
                        tapeLabel(listOf(tape), Offset(W - PAD - tape.size.width - 2 * 34f, y - tape.size.height - 84f), angle = 4f)
                    }
                }
                CarouselTemplate.DECOR -> {
                    val texts = listOfNotNull(
                        slide.heading?.let { measure(it, style(if (it.length < 90) 44 else 36, PaperInk, bold = true, line = 1.2f), W - 2 * PAD, maxLines = 3) },
                        detailOf(slide)?.let { measure(it.uppercase(), style(28, Terracotta, bold = true).copy(letterSpacing = 4.sp), W - 2 * PAD, maxLines = 2) },
                    )
                    stack(texts, PAD, PAD, 10f)
                    prints(slide, Rect(PAD - 10f, PAD + (if (texts.isEmpty()) 0f else texts.height(10f) + 50f), W - PAD + 10f, bottom - PAD))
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

        // ——— Nota (un momento solo con texto) ———

        fun DrawScope.note(slide: Slide) {
            val text = slide.heading.orEmpty()
            val inset = 56f
            val width = W - 2 * PAD - 2 * inset
            val quote = measure("“", style(190, if (paper) Terracotta else colors.primary, bold = true, line = 1f), width)
            val texts = listOf(
                measure(text, style(if (text.length < 120) 62 else 46, ink, line = 1.3f), width, maxLines = 11),
                measure(slide.detail.orEmpty(), style(34, muted), width),
            )
            val inner = quote.size.height * 0.5f + texts.height(34f)
            val height = inner + 2 * 60f
            val top = max(PAD, (bottom - height) / 2)
            val rect = Rect(PAD, top, W - PAD, top + height)
            when (template) {
                CarouselTemplate.TORN -> rotate(-1.5f, rect.center) { tornPaper(rect, TornWhite, seed = text.hashCode()) }
                CarouselTemplate.DECOR -> rotate(-1.5f, rect.center) {
                    drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(rect.left + 2f, rect.top + 10f), rect.size, CornerRadius(6f))
                    drawRoundRect(Color.White, rect.topLeft, rect.size, CornerRadius(6f))
                }
                else -> drawRoundRect(if (template == CarouselTemplate.COLUMNS) colors.background else colors.card, rect.topLeft, rect.size, CornerRadius(56f))
            }
            drawText(quote, topLeft = Offset(PAD + inset, top + 30f))
            stack(texts, PAD + inset, top + 60f + quote.size.height * 0.5f, 34f)
        }

        // ——— Cierre ———

        fun DrawScope.closing(slide: Slide) {
            val logo = 250f
            val center = Offset(W / 2, bottom * 0.38f)
            val circle = when (template) {
                CarouselTemplate.COLUMNS -> colors.background
                CarouselTemplate.TORN -> Cardboard
                CarouselTemplate.DECOR -> Color.White
                else -> colors.card
            }
            drawCircle(circle, logo * 0.62f, center)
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

        /** Una copia impresa: borde blanco, una sombra suave y un poco torcida. */
        fun DrawScope.print(photo: Painter?, rect: Rect, angle: Float) {
            rotate(angle, rect.center) {
                drawRoundRect(Color.Black.copy(alpha = 0.07f), Offset(rect.left + 4f, rect.top + 20f), rect.size, CornerRadius(6f))
                drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(rect.left + 2f, rect.top + 8f), rect.size, CornerRadius(6f))
                drawRoundRect(Color.White, rect.topLeft, rect.size, CornerRadius(6f))
                picture(photo, Rect(rect.left + 20f, rect.top + 20f, rect.right - 20f, rect.bottom - 20f), 2f)
            }
        }

        /** Las fotos de «Decorado», solapadas como en una página de álbum. */
        fun DrawScope.prints(slide: Slide, a: Rect) {
            when (slide.photos.size.coerceAtLeast(1)) {
                1 -> print(painter(slide, 0), Rect(a.left + 40f, a.top, a.right - 40f, a.bottom), -1.5f)
                2 -> {
                    print(painter(slide, 0), Rect(a.left, a.top, a.left + a.width * 0.74f, a.top + a.height * 0.72f), -2f)
                    print(painter(slide, 1), Rect(a.right - a.width * 0.56f, a.bottom - a.height * 0.50f, a.right, a.bottom), 3f)
                }
                else -> {
                    print(painter(slide, 0), Rect(a.left, a.top + a.height * 0.06f, a.left + a.width * 0.66f, a.bottom), -1.5f)
                    print(painter(slide, 1), Rect(a.right - a.width * 0.44f, a.top, a.right, a.top + a.height * 0.46f), 4f)
                    print(painter(slide, 2), Rect(a.right - a.width * 0.42f, a.top + a.height * 0.50f, a.right + 6f, a.bottom - a.height * 0.04f), -3f)
                }
            }
        }

        /**
         * «Rasgado»: la primera foto de fondo, a sangre, y las demás encima como trozos arrancados.
         * Con una sola, el fondo es ella misma oscurecida y encima va entera, arrancada.
         */
        fun DrawScope.collage(slide: Slide) {
            val n = slide.photos.size
            val seed = slide.hashCode()
            picture(painter(slide, 0), Rect(0f, 0f, W, H), 0f)
            when {
                n <= 1 -> {
                    drawRect(Color.Black.copy(alpha = 0.40f), Offset.Zero, Size(W, H))
                    tornPiece(painter(slide, 0), Rect(110f, 150f, W - 110f, H * 0.64f), -3f, seed)
                }
                n == 2 -> {
                    drawRect(Color.Black.copy(alpha = 0.10f), Offset.Zero, Size(W, H))
                    tornPiece(painter(slide, 1), Rect(150f, 170f, W - 70f, H * 0.60f), -4f, seed)
                }
                else -> {
                    drawRect(Color.Black.copy(alpha = 0.10f), Offset.Zero, Size(W, H))
                    tornPiece(painter(slide, 1), Rect(230f, 120f, W - 60f, H * 0.47f), 4f, seed)
                    tornPiece(painter(slide, 2), Rect(40f, H * 0.40f, W * 0.62f, H * 0.72f), -6f, seed + 1)
                }
            }
        }

        /**
         * Una foto arrancada de una hoja: su forma es irregular y alrededor asoma el blanco fibroso
         * del papel roto, más ancho en unos sitios que en otros. Lleva sombra, como si estuviera encima.
         */
        fun DrawScope.tornPiece(photo: Painter?, rect: Rect, angle: Float, seed: Int) {
            var r = (seed.toLong() * 31 + 7) and 0x7fffffff
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 1000) / 1000f }
            // Las esquinas, movidas: un trozo arrancado nunca es un rectángulo.
            val jitter = minOf(rect.width, rect.height) * 0.07f
            val corners = listOf(rect.topLeft, rect.topRight, rect.bottomRight, rect.bottomLeft).map {
                Offset(it.x + (next() - 0.5f) * 2 * jitter, it.y + (next() - 0.5f) * 2 * jitter)
            }
            val c = rect.center
            fun ring(grow: Float, amplitude: Float, s: Int): Path {
                val pts = corners.map { p ->
                    val dx = p.x - c.x
                    val dy = p.y - c.y
                    val len = sqrt(dx * dx + dy * dy)
                    Offset(p.x + dx / len * grow, p.y + dy / len * grow)
                }
                val edges = (0..3).flatMap { i -> jagged(pts[i], pts[(i + 1) % 4], s + i, amplitude) }
                return Path().apply { moveTo(edges.first().x, edges.first().y); edges.forEach { lineTo(it.x, it.y) }; close() }
            }
            val outer = ring(30f, 16f, seed * 7)
            val inner = ring(0f, 10f, seed * 13)
            rotate(angle, c) {
                translate(10f, 18f) { drawPath(outer, Color.Black.copy(alpha = 0.32f)) }
                drawPath(outer, TornWhite)
                // Las fibras del papel roto.
                clipPath(outer) {
                    repeat(220) {
                        val x = rect.left - 30f + next() * (rect.width + 60f)
                        val y = rect.top - 30f + next() * (rect.height + 60f)
                        drawLine(Color(0xFFCFC8BC).copy(alpha = 0.5f), Offset(x, y), Offset(x + (next() - 0.5f) * 18f, y + (next() - 0.5f) * 18f), strokeWidth = 1.5f)
                    }
                }
                clipPath(inner) { picture(photo, Rect(rect.left - jitter, rect.top - jitter, rect.right + jitter, rect.bottom + jitter), 0f) }
            }
        }

        /** Una tira de cinta negra con letras blancas; [topLeft] es su esquina antes de torcerla. */
        fun DrawScope.tapeLabel(texts: List<TextLayoutResult>, topLeft: Offset, angle: Float) {
            val padX = 34f
            val padY = 22f
            val rect = Rect(topLeft, Size(texts.maxOf { it.size.width } + 2 * padX, texts.height(4f) + 2 * padY))
            val left = jagged(rect.bottomLeft, rect.topLeft, 11, 6f)
            val right = jagged(rect.topRight, rect.bottomRight, 17, 6f)
            val path = Path().apply {
                moveTo(left.first().x, left.first().y)
                (left + right).forEach { lineTo(it.x, it.y) }
                close()
            }
            rotate(angle, rect.center) {
                translate(6f, 10f) { drawPath(path, Color.Black.copy(alpha = 0.3f)) }
                drawPath(path, Tape)
                stack(texts, rect.left + padX, rect.top + padY, 4f)
            }
        }

        /** Un recorte de papel blanco rasgado con texto; [topLeft] es su esquina antes de torcerlo. */
        fun DrawScope.scrap(texts: List<TextLayoutResult>, topLeft: Offset, angle: Float, seed: Int) {
            val pad = 40f
            val rect = Rect(topLeft, Size(texts.maxOf { it.size.width } + 2 * pad, texts.height(6f) + 2 * pad))
            rotate(angle, rect.center) {
                tornPaper(rect, TornWhite, seed)
                stack(texts, rect.left + pad, rect.top + pad, 6f)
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
        }

        /** Unas motas finas para que el papel no parezca un color plano. */
        fun DrawScope.grain() {
            var r = 42L
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 10000) / 10000f }
            repeat(1400) {
                drawCircle(Color(0xFF8C7A62).copy(alpha = 0.05f + next() * 0.07f), 0.8f + next() * 1.6f, Offset(next() * W, next() * H))
            }
        }

        /** Puntos de una línea de [from] a [to] con dientes, como un borde roto. */
        fun jagged(from: Offset, to: Offset, seed: Int, amplitude: Float = 16f): List<Offset> {
            var r = seed.toLong() and 0x7fffffff
            fun next(): Float { r = (r * 1103515245 + 12345) and 0x7fffffff; return (r % 1000) / 1000f }
            val dx = to.x - from.x
            val dy = to.y - from.y
            val length = sqrt(dx * dx + dy * dy)
            // Pasos cortos y desiguales que van a la deriva, más algún diente: así rompe el papel.
            val steps = (length / 9f).toInt().coerceAtLeast(2)
            val nx = -dy / length
            val ny = dx / length
            var drift = 0f
            return List(steps + 1) { i ->
                val t = i.toFloat() / steps
                drift = (drift + (next() - 0.5f) * amplitude * 0.8f).coerceIn(-amplitude, amplitude)
                val tooth = if (next() > 0.85f) (next() - 0.5f) * amplitude * 1.2f else (next() - 0.5f) * amplitude * 0.3f
                val off = if (i == 0 || i == steps) 0f else drift + tooth
                Offset(from.x + dx * t + nx * off, from.y + dy * t + ny * off)
            }
        }
    }
}
