package com.marcmayol.tokimichi.montage

import com.marcmayol.tokimichi.Attachment
import com.marcmayol.tokimichi.AttachmentKind
import com.marcmayol.tokimichi.Experience
import com.marcmayol.tokimichi.ExperienceKind
import com.marcmayol.tokimichi.ExperienceStatus
import com.marcmayol.tokimichi.Moment
import com.marcmayol.tokimichi.PlaceTheme
import com.marcmayol.tokimichi.PlaceTime
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class MontageTest {
    private val tokyo = TimeZone.of("Asia/Tokyo")
    private val start = Instant.parse("2026-11-08T00:00:00Z") // 9:00 en Tokio

    private fun experience(kind: ExperienceKind = ExperienceKind.TRIP, title: String = "Japón con los colegas") = Experience(
        id = "exp", title = title, kind = kind, origin = "Palma", objective = "Kioto",
        placeTheme = PlaceTheme.JAPAN, startedAt = start, startedTimeZone = tokyo.id,
        plannedEndAt = null, completedAt = null, status = ExperienceStatus.COMPLETED,
    )

    /** [perDay] momentos al día durante [days] días, cada uno con una foto; el primero de cada día, con un vídeo y una nota de voz. */
    private fun moments(days: Int, perDay: Int, body: (Int, Int) -> String? = { d, i -> "Momento $i del día ${d + 1}" }): List<Moment> =
        (0 until days).flatMap { d ->
            (0 until perDay).map { i ->
                val id = "m$d-$i"
                val files = buildList {
                    add(Attachment("$id-p", "p.webp", AttachmentKind.PHOTO, "image/webp", 1, null))
                    if (i == 0) {
                        add(Attachment("$id-v", "v.mp4", AttachmentKind.VIDEO, "video/mp4", 1, 12_000))
                        add(Attachment("$id-a", "a.m4a", AttachmentKind.AUDIO, "audio/mp4", 1, 8_000))
                    }
                }
                Moment(id, "exp", PlaceTime.at(start + (d * 24).hours + (i * 40).minutes, tokyo), body(d, i), null, null, files)
            }
        }

    private fun input(days: Int = 4, perDay: Int = 6, excluded: Set<String> = emptySet(), kind: ExperienceKind = ExperienceKind.TRIP) =
        MontageInput.from(experience(kind), moments(days, perDay), excluded, "es")

    @Test
    fun laReservaPasaLaRevisionEnTodosLosEstilosYTamanos() {
        for (style in MontageStyles.base) {
            for ((days, perDay) in listOf(1 to 1, 1 to 3, 2 to 2, 4 to 6, 7 to 15, 30 to 10)) {
                for (kind in listOf(ExperienceKind.TRIP, ExperienceKind.PARTY)) {
                    val input = input(days, perDay, kind = kind)
                    val script = FallbackScript.build(input, style)
                    assertEquals(emptyList(), ScriptCheck.problems(script, input, style), "${style.id} $days×$perDay $kind")
                    assertTrue(script.seconds <= MontageInput.MAX_SECONDS)
                }
            }
        }
    }

    @Test
    fun conMaterialSuficienteLaReservaDuraEntre60Y90() {
        val input = input(7, 15)
        for (style in MontageStyles.base) {
            val seconds = FallbackScript.build(input, style).seconds
            assertTrue(seconds in 60.0..90.0, "${style.id}: $seconds")
        }
    }

    @Test
    fun laReservaRecorreTodosLosDias() {
        val input = input(7, 15)
        val script = FallbackScript.build(input, MontageStyles.neutral)
        val days = script.segments.filterIsInstance<Shot>().map { s -> input.clip(s.momentId, s.attachmentId)!!.day }.toSet()
        assertEquals((1..7).toSet(), days)
    }

    @Test
    fun losMomentosQuitadosNoSalen() {
        val all = input(2, 3)
        val excluded = setOf("m0-0", "m1-2")
        val input = input(2, 3, excluded)
        val shot = Shot("m0-0", "m0-0-p", 3.0)
        val script = FallbackScript.build(all, MontageStyles.neutral).let { it.copy(segments = listOf(it.segments.first(), shot) + it.segments.drop(1)) }
        assertTrue(ScriptCheck.problems(script, input, MontageStyles.neutral).any { "no está en la lista" in it })
        val fallback = FallbackScript.build(input, MontageStyles.neutral)
        assertFalse(fallback.segments.filterIsInstance<Shot>().any { it.momentId in excluded })
    }

    @Test
    fun rechazaLoInventado() {
        val input = input()
        val style = MontageStyles.cheerful
        val good = FallbackScript.build(input, style)
        fun problemsWith(vararg extra: Segment) = ScriptCheck.problems(
            good.copy(segments = listOf(good.segments.first()) + extra + good.segments.drop(1)), input, style,
        )
        assertTrue(problemsWith(Shot("inventado", "foto", 2.5)).any { "no está en la lista" in it })
        assertTrue(problemsWith(DayCard(9, seconds = 2.0)).any { "día 9" in it })
        assertTrue(problemsWith(DayCard(1, "Osaka", 2.0)).any { "Osaka" in it })
        assertTrue(problemsWith(Shot("m0-0", "m0-0-p", 2.5, caption = "El día 12 fue el mejor")).any { "día 12" in it })
        assertTrue(problemsWith(Shot("m0-0", "m0-0-p", 2.5, narrationId = "m1-0-a")).any { "nota de voz" in it })
        assertTrue(problemsWith(Shot("m0-0", "m0-0-v", 2.5, startSeconds = 11.0)).any { "se sale del vídeo" in it })
    }

    @Test
    fun rechazaDuracionesFueraDeRango() {
        val input = input(7, 15)
        val style = MontageStyles.rock
        val good = FallbackScript.build(input, style)
        val long = good.copy(segments = good.segments.map { if (it is Shot) it.copy(seconds = style.shotMaxSeconds) else it } )
        assertTrue(ScriptCheck.problems(long, input, style).any { "debe durar entre" in it })
        val wrongStyle = good.copy(styleId = "otro")
        assertTrue(ScriptCheck.problems(wrongStyle, input, style).any { "estilo" in it })
    }

    @Test
    fun losEventosNoLlevanRotulosDeDia() {
        val input = input(2, 4, kind = ExperienceKind.PARTY)
        val script = FallbackScript.build(input, MontageStyles.lively)
        assertTrue(script.segments.none { it is DayCard })
        val withDay = script.copy(segments = listOf(script.segments.first(), DayCard(1, seconds = 1.5)) + script.segments.drop(1))
        assertTrue(ScriptCheck.problems(withDay, input, MontageStyles.lively).any { "solo bloque" in it })
    }

    @Test
    fun laReservaNoPoneRotulosQueNoPasarian() {
        val exp = experience(title = "Día 40 de vacaciones")
        val ms = moments(2, 3) { _, _ -> "Recuerdo del día 25 en el templo" }
        val input = MontageInput.from(exp, ms, emptySet(), "es")
        val script = FallbackScript.build(input, MontageStyles.sad)
        assertEquals(emptyList(), ScriptCheck.problems(script, input, MontageStyles.sad))
    }

    @Test
    fun elGuionSeLeeYSeEscribeEnJson() {
        val input = input()
        val script = FallbackScript.build(input, MontageStyles.neutral)
        val json = MontageJson.encodeToString(MontageScript.serializer(), script)
        assertTrue("\"type\":\"shot\"" in json)
        assertEquals(script, MontageJson.decodeFromString(MontageScript.serializer(), json))
    }

    @Test
    fun aceptaElPrimerGuionBueno() = runTest {
        val input = input()
        val style = MontageStyles.neutral
        val good = MontageJson.encodeToString(MontageScript.serializer(), FallbackScript.build(input, style))
        val prompts = mutableListOf<String>()
        val direction = MontageDirector({ prompts += it; "Aquí tienes:\n```json\n$good\n```" }).direct(input, style)
        assertEquals(1, direction.attempts)
        assertFalse(direction.usedFallback)
        assertTrue("Kioto" in prompts.single())
    }

    @Test
    fun reintentaExplicandoElFallo() = runTest {
        val input = input()
        val style = MontageStyles.neutral
        val good = FallbackScript.build(input, style)
        val bad = good.copy(segments = listOf(good.segments.first(), DayCard(9, seconds = 2.0)) + good.segments.drop(1))
        val answers = ArrayDeque(listOf("esto no es json", MontageJson.encodeToString(MontageScript.serializer(), bad), MontageJson.encodeToString(MontageScript.serializer(), good)))
        val prompts = mutableListOf<String>()
        val direction = MontageDirector({ prompts += it; answers.removeFirst() }).direct(input, style)
        assertEquals(3, direction.attempts)
        assertFalse(direction.usedFallback)
        assertTrue("JSON válido" in prompts[1])
        assertTrue("día 9" in prompts[2])
    }

    @Test
    fun trasTresFallosMontaLaReserva() = runTest {
        val input = input()
        var calls = 0
        val direction = MontageDirector({ calls++; error("sin conexión") }).direct(input, MontageStyles.rock)
        assertEquals(3, calls)
        assertTrue(direction.usedFallback)
        assertEquals(3, direction.failures.size)
        assertEquals(emptyList(), ScriptCheck.problems(direction.script, input, MontageStyles.rock))
    }

    @Test
    fun repartirEligeDelPrimeroAlUltimo() {
        assertEquals(listOf(0, 5, 9), FallbackScript.spread((0..9).toList(), 3))
        val lengths = FallbackScript.fit(listOf(1.0 to 3.0, 1.0 to 3.0, 1.0 to 10.0), 2.0, 12.0)
        assertEquals(12.0, lengths.sum(), 0.001)
        assertTrue(lengths[0] <= 3.0 && lengths[1] <= 3.0)
    }
}
