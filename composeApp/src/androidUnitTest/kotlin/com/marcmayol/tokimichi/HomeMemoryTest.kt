package com.marcmayol.tokimichi

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeMemoryTest {
    private val japan = Experience(
        id = "e", title = "Japón", kind = ExperienceKind.TRIP, origin = null, objective = null,
        placeTheme = PlaceTheme.forExperience(ExperienceKind.TRIP, "Japón"),
        startedAt = Instant.parse("2026-11-18T00:00:00Z"), startedTimeZone = "Asia/Tokyo",
        plannedEndAt = null, completedAt = null, status = ExperienceStatus.COMPLETED,
    )

    private fun moment(id: String, day: Int, body: String?, photo: Boolean) = Moment(
        id = id, experienceId = "e", time = PlaceTime(Instant.parse("2026-11-${day}T03:00:00Z"), "Asia/Tokyo", 540),
        body = body, mood = null, prompt = null,
        attachments = if (photo) listOf(Attachment("a$id", "$id.jpg", AttachmentKind.PHOTO, "image/jpeg", null, null)) else emptyList(),
        place = null,
    )

    @Test
    fun theMemoryIsAPastPhotoWithWordsAndStaysAllDay() {
        val moments = listOf(
            moment("solo", 20, null, photo = true),
            moment("texto", 21, "Ramen en una barra diminuta", photo = false),
            moment("bueno", 22, "Tokyo Sky Tree", photo = true),
            moment("hoy", 30, "Lo de hoy", photo = true),
        )
        val today = LocalDate(2026, 11, 30)
        val pick = HomeMemories.pick(listOf(japan), { moments }, today)
        // Con foto, con algo escrito y de antes de hoy: solo queda uno.
        assertEquals("bueno", pick?.moment?.id)
        assertEquals("bueno.jpg", pick?.photo)
        assertEquals(pick, HomeMemories.pick(listOf(japan), { moments }, today))
        // Sin nada escrito con foto, vale una foto sola; sin fotos, no hay recuerdo.
        assertEquals("solo", HomeMemories.pick(listOf(japan), { moments.take(2) }, today)?.moment?.id)
        assertNull(HomeMemories.pick(listOf(japan), { listOf(moments[1]) }, today))
    }
}
