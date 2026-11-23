package com.marcmayol.tokimichi

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CarouselTest {
    private fun experience(kind: ExperienceKind = ExperienceKind.TRIP) = Experience(
        id = "e", title = "Japón", kind = kind, origin = null, objective = null,
        placeTheme = PlaceTheme.forExperience(kind, "Japón"),
        startedAt = Instant.parse("2026-11-18T00:00:00Z"), startedTimeZone = "Asia/Tokyo",
        plannedEndAt = null, completedAt = null, status = ExperienceStatus.IN_PROGRESS,
    )

    private fun moment(at: String, body: String? = null, photos: Int = 0, place: String? = null) = Moment(
        id = at, experienceId = "e", time = PlaceTime(Instant.parse(at), "Asia/Tokyo", 540),
        body = body, mood = null, prompt = null,
        attachments = List(photos) { Attachment("a$at$it", "f$at$it.jpg", AttachmentKind.PHOTO, "image/jpeg", null, null) },
        place = place?.let { MomentPlace(GeoPoint(35.0, 135.0), it) },
    )

    @Test
    fun aDayStartsWithItsCoverAndEndsWithTheSummary() {
        val moments = listOf(
            moment("2026-11-20T01:00:00Z", "Los torii", photos = 2, place = "Fushimi Inari"),
            moment("2026-11-20T03:00:00Z", "Ramen y siesta"),
            moment("2026-11-20T05:00:00Z", photos = 3),
        )
        val slides = CarouselPlanner.plan(CarouselRequest(experience(), moments, CarouselScope.Day(LocalDate(2026, 11, 20))), CarouselTemplate.TORN)
        assertEquals(SlideKind.COVER, slides.first().kind)
        assertEquals("Día 3 de tu viaje", slides.first().lead)
        assertEquals("Japón", slides.first().heading)
        // Lo escrito va con su primera foto; una nota sin fotos, sola; el resto, una por diapositiva.
        assertEquals(SlideKind.ONE, slides[1].kind)
        assertEquals("Los torii", slides[1].heading)
        assertEquals(SlideKind.NOTE, slides[3].kind)
        assertEquals(SlideKind.CLOSING, slides.last().kind)
        assertEquals("3 momentos · 1 sitio", slides.last().detail)
    }

    @Test
    fun anyKindOfExperienceGetsItsOwnLead() {
        val moments = listOf(moment("2026-11-20T01:00:00Z", photos = 1))
        val slides = CarouselPlanner.plan(CarouselRequest(experience(ExperienceKind.FAMILY), moments, CarouselScope.Whole), CarouselTemplate.DECOR)
        assertEquals("En familia", slides.first().lead)
    }

    @Test
    fun manyPhotosNeverPassTheCarouselLimit() {
        val moments = List(40) { i -> moment("2026-11-${18 + i % 5}T0${i % 10}:00:00Z", photos = 4) }
        for (template in CarouselTemplate.entries) {
            val slides = CarouselPlanner.plan(CarouselRequest(experience(), moments, CarouselScope.Whole), template)
            assertTrue(slides.size <= CarouselPlanner.MAX_SLIDES, "$template: ${slides.size}")
            assertEquals(SlideKind.CLOSING, slides.last().kind)
        }
    }

    @Test
    fun theWholeExperienceIsSentDayByDay() {
        val moments = listOf(
            moment("2026-11-20T01:00:00Z", "Los torii", photos = 2),
            moment("2026-11-18T03:00:00Z", "Llegada"),
        )
        val request = MomentShare.whole(experience(), moments)
        assertEquals(2, request.files.size)
        val text = request.text("Marc")
        assertTrue(text.startsWith("Marc te manda «Japón»:"), text)
        assertTrue(text.indexOf("*Día 1 ·") < text.indexOf("*Día 3 ·"), text)
        assertEquals("Marc te manda todo lo de", request.card("Marc").lead)
    }

    @Test
    fun aSingleMomentGetsItsOwnCollage() {
        val m = moment("2026-11-20T01:00:00Z", "Los torii", photos = 3, place = "Fushimi Inari")
        val slides = CarouselPlanner.plan(
            CarouselRequest(experience(), listOf(m), CarouselScope.OneMoment(m.time.local.date, m.time.clock())), CarouselTemplate.CLASSIC,
        )
        assertEquals("Un momento de", slides.first().lead)
        assertEquals("Fushimi Inari", slides.last().detail)
    }

    @Test
    fun thereAreFreeAndPremiumTemplates() {
        assertEquals(2, CarouselTemplate.entries.count { it.free })
        assertTrue(CarouselTemplate.entries.any { !it.free })
    }
}
