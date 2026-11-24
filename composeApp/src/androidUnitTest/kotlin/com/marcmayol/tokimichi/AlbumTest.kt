package com.marcmayol.tokimichi

import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlbumTest {
    private val w = AlbumPlanner.W

    /** Los cortes que cruza un tramo de la tira, como fracción del tramo. */
    private fun cuts(left: Float, width: Float) =
        generateSequence((floor(left / w) + 1) * w) { it + w }.takeWhile { it < left + width }.map { (it - left) / width }.toList()

    @Test
    fun noPhotoIsCutIntoASliver() {
        for (style in CarouselTemplate.entries) for (n in 1..60) {
            AlbumPlanner.layout(n, style).slots.forEach { slot ->
                val parts = cuts(slot.left, slot.width)
                assertTrue(parts.size <= 1, "$n: $slot cruza ${parts.size} cortes")
                parts.forEach { assertTrue(it in 0.24f..0.76f, "$n: $slot se corta en $it") }
            }
        }
    }

    @Test
    fun everyPhotoGetsAHoleAndTheClosingStaysInOneSlide() {
        for (style in CarouselTemplate.entries) for (n in 1..30) {
            val layout = AlbumPlanner.layout(n, style)
            assertEquals(n, layout.slots.size)
            assertTrue(cuts(layout.closingLeft, AlbumPlanner.CLOSING).isEmpty(), "$n: el cierre cruza un corte")
            assertTrue(layout.closingLeft + AlbumPlanner.CLOSING <= layout.pages * w)
        }
    }

    @Test
    fun manyPhotosNeverPassTheCarouselLimit() {
        for (style in CarouselTemplate.entries) {
            val layout = AlbumPlanner.layout(500, style)
            assertTrue(layout.pages <= CarouselPlanner.MAX_SLIDES, "$style: ${layout.pages}")
            assertTrue(layout.slots.size > 20)
        }
    }

    @Test
    fun freeStylesKeepTheBarClear() {
        for (style in CarouselTemplate.entries.filter { it.free }) {
            AlbumPlanner.layout(30, style).slots.forEach { assertTrue(it.bottom <= AlbumPlanner.H - CarouselArt.BAR, "$style: $it") }
        }
    }

    @Test
    fun aMomentWithManyPhotosDoesNotTakeTheWholeDay() {
        val experience = Experience(
            id = "e", title = "Japón", kind = ExperienceKind.TRIP, origin = null, objective = null,
            placeTheme = PlaceTheme.forExperience(ExperienceKind.TRIP, "Japón"),
            startedAt = kotlinx.datetime.Instant.parse("2026-11-18T00:00:00Z"), startedTimeZone = "Asia/Tokyo",
            plannedEndAt = null, completedAt = null, status = ExperienceStatus.IN_PROGRESS,
        )
        fun moment(hour: Int, photos: Int) = Moment(
            id = "m$hour", experienceId = "e", time = PlaceTime(kotlinx.datetime.Instant.parse("2026-11-20T0$hour:00:00Z"), "Asia/Tokyo", 540),
            body = "Momento $hour", mood = null, prompt = null,
            attachments = List(photos) { Attachment("a$hour-$it", "f$hour-$it.jpg", AttachmentKind.PHOTO, "image/jpeg", null, null) },
            place = null,
        )
        val moments = listOf(moment(1, 80), moment(3, 4), moment(5, 2), moment(7, 30))
        val request = CarouselRequest(experience, moments, CarouselScope.Day(kotlinx.datetime.LocalDate(2026, 11, 20)), album = true)
        for (style in CarouselTemplate.entries) {
            val plan = AlbumPlanner.plan(request, style)
            val byMoment = plan.choices.filterNotNull().groupingBy { it.attachment.id.substringBefore('-') }.eachCount()
            // Los momentos con pocas fotos salen enteros, y los dos grandes se reparten lo demás a medias.
            assertEquals(4, byMoment["a3"], "$style: $byMoment")
            assertEquals(2, byMoment["a5"], "$style: $byMoment")
            assertTrue(kotlin.math.abs(byMoment.getValue("a1") - byMoment.getValue("a7")) <= 1, "$style: $byMoment")
            assertEquals(plan.layout.slots.size, plan.choices.size)
            // Cada momento empieza por su foto con lo escrito.
            assertTrue(plan.choices.filterNotNull().count { it.title != null } == 4, "$style")
            // Con todas las fotos, salen todas, en orden, con las diapositivas que hagan falta.
            val whole = AlbumPlanner.plan(request, style, everything = true)
            assertEquals(plan.all, whole.choices, "$style")
            assertTrue(whole.layout.pages > CarouselPlanner.MAX_SLIDES, "$style: ${whole.layout.pages}")
            assertTrue(cuts(whole.layout.closingLeft, AlbumPlanner.CLOSING).isEmpty(), "$style: el cierre cruza un corte")
            whole.layout.slots.forEach { slot -> cuts(slot.left, slot.width).forEach { assertTrue(it in 0.24f..0.76f, "$style: $slot") } }
        }
    }

    @Test
    fun aTapFindsTheHole() {
        val layout = AlbumPlanner.layout(3)
        val first = layout.slots.first()
        assertEquals(0, layout.slotAt(first.left + 10f, first.top + 10f))
        assertEquals(null, layout.slotAt(40f, 40f))
    }
}
