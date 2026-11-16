package com.marcmayol.tokimichi.montage

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class MontageTest {
    private val start = Instant.parse("2026-11-08T00:00:00Z")

    private object ExperienceKind {
        const val TRIP = "TRIP"
        const val PARTY = "PARTY"
    }

    private fun experience(kind: String = ExperienceKind.TRIP, title: String = "Japón con los colegas") =
        MontageExperience("exp", title, kind, origin = "Palma", objective = "Kioto", year = 2026)

    /** [perDay] momentos al día durante [days] días, cada uno con una foto; el primero de cada día, con un vídeo y una nota de voz. */
    private fun moments(days: Int, perDay: Int, body: (Int, Int) -> String? = { d, i -> "Momento $i del día ${d + 1}" }): List<MontageMoment> =
        (0 until days).flatMap { d ->
            (0 until perDay).map { i ->
                val id = "m$d-$i"
                val files = buildList {
                    add(MontageFile("$id-p", ClipKind.PHOTO, null))
                    if (i == 0) {
                        add(MontageFile("$id-v", ClipKind.VIDEO, 12_000))
                        add(MontageFile("$id-a", ClipKind.AUDIO, 8_000))
                    }
                }
                MontageMoment(id, start + (d * 24).hours + (i * 40).minutes, d + 1, body(d, i), files)
            }
        }

    private fun input(days: Int = 4, perDay: Int = 6, excluded: Set<String> = emptySet(), kind: String = ExperienceKind.TRIP) =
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

    @Test
    fun leeUnaCopiaDeLaApp() {
        val json = """
        {"app":"Tokimichi","formato":1,"experiencias":[{"id":"e1","titulo":"Japón","tipo":"TRIP","origen":"Palma","objetivo":"Kioto",
         "inicio":"2026-11-07T23:30:00Z","zona_horaria":"Asia/Tokyo","fin":null,"estado":"IN_PROGRESS","momentos":[
          {"id":"a","instante":"2026-11-08T01:00:00Z","zona_horaria":"Asia/Tokyo","desfase_minutos":540,"hora_local":"2026-11-08T10:00","texto":"Templo","pregunta":null,
           "archivos":[{"ruta":"media/a.jpg","tipo":"PHOTO","mime":"image/jpeg","duracion_ms":null},{"ruta":"media/a.m4a","tipo":"AUDIO","mime":"audio/mp4","duracion_ms":4000}]},
          {"id":"b","instante":"2026-11-09T12:00:00Z","zona_horaria":"Asia/Tokyo","desfase_minutos":540,"hora_local":"2026-11-09T21:00","texto":"","pregunta":null,
           "archivos":[{"ruta":"media/b.mp4","tipo":"VIDEO","mime":"video/mp4","duracion_ms":9000}]}]}]}
        """
        val entry = BackupReader.read(json).single()
        assertEquals("Kioto", entry.experience.objective)
        assertEquals(listOf(1, 2), entry.moments.map { it.day })
        assertEquals(null, entry.moments[1].body)
        val input = MontageInput.from(entry.experience, entry.moments, emptySet(), "es")
        assertEquals(listOf("media/a.m4a"), input.narrations["a"])
        assertEquals(9.0, input.clips.last().durationSeconds)
    }

    @Test
    fun elCobroEstaApagadoEnPruebas() = runTest {
        assertFalse(Billing.ENABLED)
        val decision = Billing.gate().authorize("marc", Product.MOVIE, "h1", null)
        assertTrue(decision is PaymentDecision.Allowed)
    }

    @Test
    fun laReservaNoRepiteUnaNotaDeVozCompartida() {
        val shared = moments(3, 4).map { m -> m.copy(files = m.files.map { if (it.kind == ClipKind.AUDIO) it.copy(id = "media/voz.m4a") else it }) }
        val input = MontageInput.from(experience(), shared, emptySet(), "es")
        val script = FallbackScript.build(input, MontageStyles.cheerful)
        assertEquals(emptyList(), ScriptCheck.problems(script, input, MontageStyles.cheerful))
        assertEquals(1, script.segments.filterIsInstance<Shot>().count { it.narrationId != null })
    }

    @Test
    fun laPeliculaVivaCogeComoMucho5MomentosPorDiaYPrefiereElVideo() {
        val input = input(3, 8)
        val script = LivelyScript.build(input, MontageStyles.neutral) { 7.0 }
        val shots = script.segments.filterIsInstance<Shot>()
        val perDay = shots.groupBy { input.clip(it.momentId, it.attachmentId)!!.day }
        assertEquals(setOf(1, 2, 3), perDay.keys)
        assertTrue(perDay.values.all { it.size <= LivelyScript.MAX_PER_DAY })
        assertEquals(shots.size, shots.map { it.momentId }.distinct().size, "un plano por momento")
        // El primer momento de cada día tiene vídeo y nota: sale el vídeo, alargado para la nota.
        val first = shots.first { it.momentId == "m0-0" }
        assertEquals("m0-0-v", first.attachmentId)
        assertEquals("m0-0-a", first.narrationId)
        assertEquals(7.5, first.seconds)
        assertTrue(shots.all { it.seconds <= LivelyScript.MAX_SHOT_SECONDS })
        assertEquals(3, script.segments.filterIsInstance<DayCard>().size)
        assertTrue(LivelyScript.photosToAnimate(script, input).all { it.kind == ClipKind.PHOTO })
    }
}
