package com.marcmayol.tokimichi

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Álbum continuo: una tira larga de papel cortada en diapositivas 4:5. Las fotos van en huecos que
 * pueden pasar de una diapositiva a la siguiente, así que al deslizar el carrusel la tira sigue sin
 * cortes. Los huecos los pone la plantilla y se llenan solos con las fotos, en orden; luego se puede
 * cambiar la foto de cada hueco o dejarlo vacío.
 */

/** Una foto del álbum con lo que lleva al pie: lo escrito en el momento (si es su primera foto) y la hora y el sitio. */
data class AlbumPhoto(val attachment: Attachment, val title: String?, val detail: String)

/**
 * Las piezas de la tira: una foto alta, dos una encima de otra, una apaisada, una de arriba abajo sin
 * marco, o una columna (las de «Columnas», todas iguales y juntas).
 */
enum class AlbumPiece(val width: Float) { TALL(700f), STACK(560f), WIDE(1000f), BLEED(860f), COLUMN(470f) }

/**
 * Un hueco, en coordenadas de toda la tira: la diapositiva n empieza en n × [CarouselArt.WIDTH].
 * Los [framed] llevan marco blanco; los [captioned], su pie debajo.
 */
data class AlbumSlot(val left: Float, val top: Float, val width: Float, val height: Float, val framed: Boolean, val captioned: Boolean) {
    val right get() = left + width
    val bottom get() = top + height
    /** Las diapositivas que toca. */
    fun pages(): IntRange = floor(left / AlbumPlanner.W).toInt()..floor((right - 1f) / AlbumPlanner.W).toInt()
    operator fun contains(point: Pair<Float, Float>) = point.first in left..right && point.second in top..bottom
}

/** La tira: cuántas diapositivas, sus huecos y dónde empieza el cierre. */
data class AlbumLayout(val pages: Int, val slots: List<AlbumSlot>, val closingLeft: Float) {
    /** El hueco que hay en ([x], [y]) de la tira, si hay alguno. */
    fun slotAt(x: Float, y: Float): Int? = slots.indexOfFirst { (x to y) in it }.takeIf { it >= 0 }
}

/** Todo lo del álbum: la tira, la portada y el cierre (los mismos textos que el montaje), la foto de cada hueco y todas las que hay para elegir. */
data class AlbumPlan(val layout: AlbumLayout, val cover: Slide, val closing: Slide, val choices: List<AlbumPhoto?>, val all: List<AlbumPhoto>)

object AlbumPlanner {
    const val W = CarouselArt.WIDTH.toFloat()
    const val H = CarouselArt.HEIGHT.toFloat()
    private const val GAP = 70f
    /** Lo que ocupa el título al principio de la tira. */
    const val TITLE = 740f
    /** Lo que ocupa el cierre al final. */
    const val CLOSING = 560f
    /** Lo mínimo de una pieza que queda a cada lado de un corte: menos parecería un error. */
    private const val SLIVER = 0.25f

    private val rhythm = listOf(
        AlbumPiece.TALL, AlbumPiece.STACK, AlbumPiece.WIDE, AlbumPiece.BLEED,
        AlbumPiece.STACK, AlbumPiece.TALL, AlbumPiece.WIDE, AlbumPiece.STACK,
    )

    /**
     * El álbum de [request] con el estilo [style]: cada estilo pone sus propios huecos. Normalmente cabe
     * en un carrusel de Instagram ([CarouselPlanner.MAX_SLIDES]); con [everything], lleva todas las fotos y
     * tiene las diapositivas que hagan falta.
     */
    fun plan(request: CarouselRequest, style: CarouselTemplate = CarouselTemplate.DECOR, everything: Boolean = false): AlbumPlan {
        val moments = photosByMoment(request)
        val all = moments.flatten()
        val chosen = if (everything) all else fair(moments, room(style))
        val layout = layout(chosen.size, style, unlimited = everything)
        val slides = CarouselPlanner.plan(request, CarouselTemplate.CLASSIC)
        return AlbumPlan(layout, slides.first(), slides.last(), chosen.take(layout.slots.size), all)
    }

    /** Cuántas fotos caben en un álbum que no pase de un carrusel de Instagram. */
    fun room(style: CarouselTemplate): Int = layout(Int.MAX_VALUE, style).slots.size

    /**
     * La tira con [photos] huecos (o los que quepan en un carrusel, salvo con [unlimited]). «Columnas» la hace de columnas
     * iguales y juntas; los demás estilos, con piezas variadas. En los gratis, todo queda por encima de
     * la barra de Tokimichi.
     */
    fun layout(photos: Int, style: CarouselTemplate = CarouselTemplate.DECOR, unlimited: Boolean = false): AlbumLayout {
        val slots = mutableListOf<AlbumSlot>()
        val rhythm = if (style == CarouselTemplate.COLUMNS) listOf(AlbumPiece.COLUMN) else rhythm
        val gap = if (style == CarouselTemplate.COLUMNS) 26f else GAP
        val bottom = if (style.free) H - CarouselArt.BAR else H
        val limit = if (unlimited) Float.MAX_VALUE else CarouselPlanner.MAX_SLIDES * W - CLOSING - 80f
        var x = TITLE
        var i = 0
        while (slots.size < photos) {
            var piece = rhythm[i % rhythm.size]
            if (piece == AlbumPiece.STACK && photos - slots.size < 2) piece = AlbumPiece.TALL
            val left = place(x, piece.width, gap)
            if (left + piece.width > limit) break
            slots += slotsOf(piece, left, i, bottom)
            x = left + piece.width + gap
            i++
        }
        // El cierre, entero en una diapositiva.
        val closing = place(x - gap / 2, CLOSING, GAP, split = false)
        return AlbumLayout(ceil((closing + CLOSING) / W).toInt().coerceAtLeast(1), slots, closing)
    }

    /**
     * Dónde empieza una pieza de [width] que podría empezar en [x]. Si un corte la dejara con un trozo
     * minúsculo a un lado, se corre: o empieza en la diapositiva siguiente, o cruza el corte por la mitad.
     * Sin [split], nunca cruza.
     */
    private fun place(x: Float, width: Float, gap: Float, split: Boolean = true): Float {
        val boundary = (floor(x / W) + 1) * W
        if (boundary >= x + width) return x
        val part = (boundary - x) / width
        return when {
            !split || part < SLIVER -> boundary + gap / 2
            part > 1 - SLIVER -> boundary - width / 2
            else -> x
        }
    }

    /** Los huecos de una pieza; las medidas son para 1350 de alto y se encogen hasta [bottom]. */
    private fun slotsOf(piece: AlbumPiece, left: Float, i: Int, bottom: Float): List<AlbumSlot> {
        val f = bottom / H
        fun slot(top: Float, height: Float, captioned: Boolean = true) = AlbumSlot(left, top * f, piece.width, height * f, framed = true, captioned = captioned)
        return when (piece) {
            // Las altas, unas un poco más arriba y otras más abajo, para que la tira no sea una fila.
            AlbumPiece.TALL -> listOf(slot(if (i % 2 == 0) 120f else 190f, 920f))
            AlbumPiece.STACK -> listOf(slot(130f, 470f, captioned = false), slot(640f, 470f))
            AlbumPiece.WIDE -> listOf(slot(250f, 760f))
            AlbumPiece.BLEED -> listOf(AlbumSlot(left, 0f, piece.width, bottom, framed = false, captioned = false))
            AlbumPiece.COLUMN -> listOf(slot(110f, 1070f))
        }
    }

    /** Las fotos y vídeos de los momentos, en orden, cada uno con su pie. */
    fun photos(request: CarouselRequest): List<AlbumPhoto> = photosByMoment(request).flatten()

    /** Lo mismo, separado por momentos (los que no tienen fotos no salen). */
    private fun photosByMoment(request: CarouselRequest): List<List<AlbumPhoto>> {
        val moments = request.moments.sortedBy { it.time.instant }
        val withDay = request.scope is CarouselScope.Whole && moments.map { it.time.local.date }.distinct().size > 1
        return moments.map { m ->
            val detail = listOfNotNull(
                (if (withDay) "${T.day(request.experience.dayNumber(m.time.local.date))} · " else "") + m.time.clock(),
                m.place?.title(),
            ).joinToString(" · ")
            val body = m.body?.trim()?.takeIf { it.isNotEmpty() }
            m.attachments.filter { it.kind != AttachmentKind.AUDIO }
                .mapIndexed { i, a -> AlbumPhoto(a, body.takeIf { i == 0 }, detail) }
        }.filter { it.isNotEmpty() }
    }

    /**
     * Si no caben todas, [room] fotos repartidas entre los momentos: cada uno se lleva lo mismo y lo
     * que no gastan los que tienen pocas pasa a los que tienen muchas. Así un momento con cuarenta fotos
     * no se come el álbum. De cada momento, la primera (la que lleva lo escrito) y el resto repartidas.
     */
    private fun fair(moments: List<List<AlbumPhoto>>, room: Int): List<AlbumPhoto> {
        if (moments.sumOf { it.size } <= room) return moments.flatten()
        if (moments.size >= room) return spread(moments, room).map { it.first() }
        val quota = IntArray(moments.size)
        var left = room
        moments.indices.sortedBy { moments[it].size }.forEachIndexed { k, i ->
            quota[i] = minOf(moments[i].size, left / (moments.size - k))
            left -= quota[i]
        }
        return moments.flatMapIndexed { i, photos -> if (quota[i] == 1) listOf(photos.first()) else spread(photos, quota[i]) }
    }

    /** Si no caben todas, [room] repartidas de principio a fin. */
    private fun <E> spread(items: List<E>, room: Int): List<E> =
        if (items.size <= room) items
        else List(room) { i -> items[(i * (items.size - 1).toDouble() / (room - 1)).toInt()] }
}
