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
    fun aTapFindsTheHole() {
        val layout = AlbumPlanner.layout(3)
        val first = layout.slots.first()
        assertEquals(0, layout.slotAt(first.left + 10f, first.top + 10f))
        assertEquals(null, layout.slotAt(40f, 40f))
    }
}
