package com.marcmayol.tokimichi

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MomentPlaceTest {
    private fun assertPoint(expected: Pair<Double, Double>, actual: GeoPoint?) {
        assertNotNull(actual)
        assertEquals(expected.first, actual.latitude, 1e-4)
        assertEquals(expected.second, actual.longitude, 1e-4)
    }

    @Test
    fun plainCoordinates() {
        assertPoint(39.7667 to 2.715, PlaceLinks.parse("39.7667, 2.715").point)
        assertPoint(39.7667 to 2.715, PlaceLinks.parse("39.7667 2.715").point)
        assertPoint(-33.8568 to 151.2153, PlaceLinks.parse(" -33.8568,151.2153 ").point)
        assertPoint(39.7667 to 2.715, PlaceLinks.parse("39,7667 2,715").point)
    }

    @Test
    fun degreesMinutesSeconds() {
        assertPoint(39.7667 to 2.715, PlaceLinks.parse("39°46'00.1\"N 2°42'54.0\"E").point)
        assertPoint(35.0116 to -135.7681, PlaceLinks.parse("35°00'41.8\"N 135°46'05.2\"W").point)
    }

    @Test
    fun longGoogleMapsLinks() {
        val place = "https://www.google.com/maps/place/S%C3%B3ller/@39.7656,2.7006,14z/data=!3m1!4b1!4m6!3m5!1s0x0:0x0!8m2!3d39.7667!4d2.715"
        val parsed = PlaceLinks.parse(place)
        assertPoint(39.7667 to 2.715, parsed.point)
        assertEquals("Sóller", parsed.name)
        assertPoint(35.0116 to 135.7681, PlaceLinks.parse("https://maps.google.com/?q=35.0116,135.7681").point)
        assertPoint(35.0116 to 135.7681, PlaceLinks.parse("https://www.google.com/maps/search/?api=1&query=35.0116%2C135.7681").point)
        assertPoint(35.0116 to 135.7681, PlaceLinks.parse("https://www.google.com/maps/@35.0116,135.7681,15z").point)
    }

    @Test
    fun sharedFromMapsWithShortLink() {
        val parsed = PlaceLinks.parse("Fushimi Inari Taisha\nhttps://maps.app.goo.gl/AbCdEf123")
        assertNull(parsed.point)
        assertTrue(parsed.needsFetching)
        assertEquals("Fushimi Inari Taisha", parsed.name)
        val after = PlaceLinks.afterFetching(
            parsed,
            LinkPage("https://www.google.com/maps/place/Fushimi+Inari+Taisha/@34.967,135.77,17z/data=!3d34.9671!4d135.7727", ""),
        )
        assertPoint(34.9671 to 135.7727, after.point)
        assertEquals("Fushimi Inari Taisha", after.name)
    }

    @Test
    fun consentPageAndPageCenter() {
        val consent = LinkPage(
            "https://consent.google.com/ml?continue=https://www.google.com/maps/place/Kyoto/@35.0116,135.7681,12z&gl=ES",
            "",
        )
        val after = PlaceLinks.afterFetching(PlaceLinks.parse("https://maps.app.goo.gl/x"), consent)
        assertPoint(35.0116 to 135.7681, after.point)
        assertEquals("Kyoto", after.name)
        val page = LinkPage("https://www.google.com/maps?ftid=0x1", "...APP_INITIALIZATION_STATE=[[[2735.8,2.715,39.7667],[0,0,0]...")
        assertPoint(39.7667 to 2.715, PlaceLinks.afterFetching(PlaceLinks.parse("https://maps.app.goo.gl/y"), page).point)
    }

    @Test
    fun addressIsSearchedByName() {
        val parsed = PlaceLinks.parse("Chūō-ku, Osaka, Prefectura de Osaka 542-0071")
        assertNull(parsed.point)
        assertFalse(parsed.needsFetching)
        assertEquals("Chūō-ku, Osaka, Prefectura de Osaka 542-0071", parsed.query)
    }

    @Test
    fun shortLinkToSearchAndNewPageCenter() {
        val page = LinkPage(
            "https://www.google.com/maps?q=Dotonbori,+Osaka&ftid=0x6000e7139c5a4e4d:0x1",
            """..."jp",[[26248.80134938206,135.5022336,34.67741885],[0,0,0],[1024,768],13.1],"5fIB...""",
        )
        val after = PlaceLinks.afterFetching(PlaceLinks.parse("https://maps.app.goo.gl/z?g_st=ac"), page)
        assertPoint(34.67741885 to 135.5022336, after.point)
        assertEquals("Dotonbori, Osaka", after.query)
        val noPage = PlaceLinks.afterFetching(PlaceLinks.parse("https://maps.app.goo.gl/z"), page.copy(body = ""))
        assertNull(noPage.point)
        assertEquals("Dotonbori, Osaka", noPage.query)
    }

    @Test
    fun nothingUsable() {
        assertNull(PlaceLinks.parse("cena con Aina").point)
        assertFalse(PlaceLinks.parse("cena con Aina").needsFetching)
        assertNull(PlaceLinks.parse("200.0, 10.0").point)
    }

    private fun moment(body: String?, at: String, place: MomentPlace? = null, files: Int = 0) = Moment(
        id = at, experienceId = "e", time = PlaceTime(Instant.parse(at), "Asia/Tokyo", 540),
        body = body, mood = null, prompt = null,
        attachments = List(files) { Attachment("a$at$it", "f$at$it.jpg", AttachmentKind.PHOTO, "image/jpeg", null, null) },
        place = place,
    )

    @Test
    fun momentMessage() {
        val m = moment("Los torii", "2026-11-20T01:30:00Z", MomentPlace(GeoPoint(34.9671, 135.7727), "Fushimi Inari"), files = 2)
        val request = MomentShare.moment("Japón", m)
        assertEquals(2, request.files.size)
        assertEquals(
            "Marc te manda este momento de «Japón»:\n20 de noviembre de 2026, 10:30\n\nLos torii\n\n" +
                "Fushimi Inari: https://www.google.com/maps/search/?api=1&query=34.96710,135.77270",
            request.text("Marc"),
        )
        assertTrue(request.text("").startsWith("Te mando este momento de «Japón»:"))
    }

    @Test
    fun dayMessageInOrderAndParts() {
        val day = listOf(
            moment("Cena", "2026-11-20T11:00:00Z", files = 20),
            moment("Desayuno", "2026-11-19T23:00:00Z", files = 25),
        )
        val request = MomentShare.day("Japón", kotlinx.datetime.LocalDate(2026, 11, 20), day)
        val text = request.text("Marc")
        assertTrue(text.startsWith("Marc te manda el 20 de noviembre de 2026 de «Japón»:"))
        assertTrue(text.indexOf("08:00 · Desayuno") < text.indexOf("20:00 · Cena"))
        assertEquals(45, request.files.size)
        // Un solo envío: la tarjeta delante y todas las fotos, sin texto.
        val steps = MomentShare.steps(request, "Marc")
        assertEquals(listOf(ShareStep("", request.files, withCard = true)), steps)
        val card = request.card("Marc")
        assertEquals("Marc te manda un día de", card.lead)
        assertEquals(listOf("08:00 · Desayuno", "20:00 · Cena"), card.lines.map { it.text })
        val many = MomentShare.day("Japón", kotlinx.datetime.LocalDate(2026, 11, 20), List(3) { moment("x", "2026-11-20T0$it:00:00Z", null, files = 45) })
        assertEquals(listOf(99, 36), MomentShare.steps(many, "Marc").map { it.files.size })
    }
}
