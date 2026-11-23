package com.marcmayol.tokimichi

import kotlinx.datetime.LocalDate

/**
 * Montajes: un día o una experiencia entera contados en diapositivas 4:5, listas para un carrusel
 * de Instagram o para mandar por WhatsApp. Valen para cualquier tipo de experiencia (un viaje, un
 * cumpleaños, una comida en familia…). La misma tanda de diapositivas sirve de álbum rápido.
 */

/** Qué se monta: un momento, un día suelto o todo. */
sealed interface CarouselScope {
    data class OneMoment(val date: LocalDate, val clock: String) : CarouselScope
    data class Day(val date: LocalDate) : CarouselScope
    data object Whole : CarouselScope
}

/**
 * Lo que hay que montar, ya filtrado por [scope]. Con [album], se abre como álbum continuo (ver
 * [AlbumPlanner]) en vez de en diapositivas sueltas; los estilos valen para los dos.
 */
data class CarouselRequest(val experience: Experience, val moments: List<Moment>, val scope: CarouselScope, val album: Boolean = false)

enum class SlideKind { COVER, ONE, TWO, THREE, FOUR, NOTE, CLOSING }

/** Una foto (o vídeo, del que se pinta un fotograma) con lo que dice debajo. */
data class SlidePhoto(val attachment: Attachment, val caption: String?)

/**
 * Una diapositiva. En la portada [heading] es el título, [lead] lo que va encima y [detail] la fecha.
 * En las de fotos, [heading] es lo escrito en el momento y [detail] la hora y el sitio.
 */
data class Slide(
    val kind: SlideKind,
    val photos: List<SlidePhoto> = emptyList(),
    val lead: String? = null,
    val heading: String? = null,
    val detail: String? = null,
)

/**
 * Un estilo de montaje, para diapositivas y para el álbum continuo. Las [free] se usan sin más y llevan abajo la barra de Tokimichi; las demás son de
 * Premium y van sin barra. Cada una junta de [perSlide] a [maxPerSlide] fotos por diapositiva: con
 * muchas fotos, se juntan más para no pasar del máximo del carrusel.
 */
enum class CarouselTemplate(val free: Boolean, val perSlide: Int, val maxPerSlide: Int) {
    /** Una foto grande y dos pequeñas debajo. */
    CLASSIC(true, 3, 4),
    /** Tres fotos del mismo tamaño, en columnas. */
    COLUMNS(true, 3, 4),
    /** Una foto de fondo y las demás encima, arrancadas de una hoja; el título en una cinta. */
    TORN(false, 2, 3),
    /** Papel crema y las fotos impresas, unas sobre otras, como una página de álbum. */
    DECOR(false, 2, 3),
}

object CarouselPlanner {
    /** Lo que admite un carrusel de Instagram; por WhatsApp también cabe de una vez. */
    const val MAX_SLIDES = 20

    fun plan(request: CarouselRequest, template: CarouselTemplate): List<Slide> {
        val experience = request.experience
        val moments = request.moments.sortedBy { it.time.instant }
        val visuals = moments.flatMap { m -> m.attachments.filter { it.kind != AttachmentKind.AUDIO }.map { m to it } }
        val coverPhoto = visuals.firstOrNull { it.second.kind == AttachmentKind.PHOTO } ?: visuals.firstOrNull()
        val whole = request.scope is CarouselScope.Whole
        val days = moments.map { it.time.local.date }.distinct()

        val cover = Slide(
            SlideKind.COVER,
            // La primera foto y, para los collages, hasta dos más de otros momentos.
            photos = (listOfNotNull(coverPhoto) + visuals.filter { it.first.id != coverPhoto?.first?.id }.distinctBy { it.first.id }.take(2))
                .map { SlidePhoto(it.second, null) },
            lead = when (val scope = request.scope) {
                is CarouselScope.OneMoment -> T.cardMomentLead("")
                is CarouselScope.Day ->
                    if (experience.kind.continuous) T.kind(experience.kind)
                    else T.dayOf(experience.dayNumber(scope.date), experience.kind)
                CarouselScope.Whole -> T.kind(experience.kind)
            },
            heading = experience.title,
            detail = when (val scope = request.scope) {
                is CarouselScope.OneMoment -> "${T.dateWithYear(scope.date)}, ${scope.clock}"
                is CarouselScope.Day -> T.dateWithYear(scope.date)
                CarouselScope.Whole -> dateRange(days)
            },
        )

        // Lo del medio, de más suelto a más junto hasta que quepa.
        val room = MAX_SLIDES - 2
        val middle = (template.perSlide..template.maxPerSlide).asSequence()
            .map { middle(moments, experience, whole && days.size > 1, it, skip = coverPhoto?.second) }
            .firstOrNull { it.size <= room }
            ?: spread(middle(moments, experience, whole && days.size > 1, template.maxPerSlide, skip = coverPhoto?.second), room)

        val places = moments.mapNotNull { it.place?.title() }.distinct().size
        val closing = Slide(
            SlideKind.CLOSING,
            heading = experience.title,
            // Un momento suelto cierra con su sitio (o su fecha); lo demás, con la cuenta.
            detail = when (val scope = request.scope) {
                is CarouselScope.OneMoment -> moments.firstNotNullOfOrNull { it.place?.title() } ?: T.dateWithYear(scope.date)
                else -> listOfNotNull(
                    T.days(days.size).takeIf { whole && !experience.kind.continuous && days.size > 1 },
                    T.moments(moments.size),
                    T.places(places).takeIf { places > 0 },
                ).joinToString(" · ")
            },
        )
        return listOf(cover) + middle + closing
    }

    /**
     * Cada momento, en orden: lo escrito va con su primera foto (o solo, como nota) y el resto de
     * fotos se agrupan de [group] en [group]. La foto de portada no se repite si el momento no tiene más.
     */
    private fun middle(moments: List<Moment>, experience: Experience, withDay: Boolean, group: Int, skip: Attachment?): List<Slide> {
        val slides = mutableListOf<Slide>()
        val pending = mutableListOf<SlidePhoto>()
        fun flush() {
            pending.chunked(group).forEach { chunk -> slides += Slide(kindFor(chunk.size), chunk) }
            pending.clear()
        }
        for (m in moments) {
            val detail = listOfNotNull(
                (if (withDay) "${T.day(experience.dayNumber(m.time.local.date))} · " else "") + m.time.clock(),
                m.place?.title(),
            ).joinToString(" · ")
            val photos = m.attachments.filter { it.kind != AttachmentKind.AUDIO }
                .filterNot { it == skip && m.attachments.count { a -> a.kind != AttachmentKind.AUDIO } == 1 && m.body.isNullOrBlank() }
            val body = m.body?.trim()?.takeIf { it.isNotEmpty() }
            when {
                body != null && photos.isEmpty() -> { flush(); slides += Slide(SlideKind.NOTE, heading = body, detail = detail) }
                body != null -> {
                    flush()
                    slides += Slide(SlideKind.ONE, listOf(SlidePhoto(photos.first(), detail)), heading = body, detail = detail)
                    pending += photos.drop(1).map { SlidePhoto(it, detail) }
                }
                else -> pending += photos.map { SlidePhoto(it, detail) }
            }
        }
        flush()
        return slides
    }

    private fun kindFor(n: Int) = when (n) {
        1 -> SlideKind.ONE
        2 -> SlideKind.TWO
        3 -> SlideKind.THREE
        else -> SlideKind.FOUR
    }

    /** Si ni juntando de cuatro cabe, se escogen [room] repartidas de principio a fin. */
    private fun spread(slides: List<Slide>, room: Int): List<Slide> =
        if (slides.size <= room) slides
        else List(room) { i -> slides[(i * (slides.size - 1).toDouble() / (room - 1)).toInt()] }

    fun dateRange(days: List<LocalDate>): String {
        val first = days.minOrNull() ?: return ""
        val last = days.max()
        return when {
            first == last -> T.dateWithYear(first)
            first.year == last.year -> "${T.date(first)} – ${T.dateWithYear(last)}"
            else -> "${T.dateWithYear(first)} – ${T.dateWithYear(last)}"
        }
    }
}
