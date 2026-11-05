package com.marcmayol.tokimichi

import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class TextsTest {
    @AfterTest
    fun backToSpanish() = T.useLanguage("es")

    @Test
    fun spanishAndOtherLanguagesOfSpainGetSpanish() {
        for (code in listOf("es", "ca", "gl", "eu", "ES")) {
            T.useLanguage(code)
            assertEquals("17 de noviembre", T.date(LocalDate(2026, 11, 17)), code)
        }
    }

    @Test
    fun anyOtherLanguageGetsEnglish() {
        T.useLanguage("fr")
        assertEquals("November 17", T.date(LocalDate(2026, 11, 17)))
        assertEquals("November 17, 2026", T.dateWithYear(LocalDate(2026, 11, 17)))
        assertEquals("1 moment", T.moments(1))
        assertEquals("Day 3 of your trip", T.dayOf(3, ExperienceKind.TRIP))
        assertEquals("How are you feeling today?", CHECK_IN_PROMPTS.last())
    }
}
