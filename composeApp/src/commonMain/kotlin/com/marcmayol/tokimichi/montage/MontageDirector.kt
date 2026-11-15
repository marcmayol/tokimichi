package com.marcmayol.tokimichi.montage

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.cancellation.CancellationException

/** El guion que se monta y cómo se llegó a él. [failures] tiene los fallos de cada intento rechazado. */
data class Direction(
    val script: MontageScript,
    val attempts: Int,
    val usedFallback: Boolean,
    val failures: List<List<String>>,
)

/**
 * Pide el guion a la IA, lo revisa y, si falla, se lo vuelve a pedir explicándole los fallos, hasta
 * [maxAttempts] veces. Si ninguno vale, monta el de reserva: el usuario siempre recibe su película.
 *
 * [writer] recibe el texto que se manda a la IA y devuelve su respuesta tal cual.
 */
class MontageDirector(
    private val writer: suspend (prompt: String) -> String,
    private val maxAttempts: Int = 3,
) {
    suspend fun direct(input: MontageInput, style: MontageStyle): Direction {
        val failures = mutableListOf<List<String>>()
        repeat(maxAttempts) {
            val prompt = MontagePrompt.build(input, style, failures.lastOrNull())
            val problems = try {
                val script = parse(writer(prompt))
                val found = ScriptCheck.problems(script, input, style)
                if (found.isEmpty()) return Direction(script, failures.size + 1, usedFallback = false, failures = failures)
                found
            } catch (e: CancellationException) {
                throw e
            } catch (e: SerializationException) {
                listOf("La respuesta no es un guion JSON válido: ${e.message?.take(300)}")
            } catch (e: IllegalArgumentException) {
                listOf("La respuesta no es un guion JSON válido: ${e.message?.take(300)}")
            } catch (e: Exception) {
                listOf("No se pudo pedir el guion: ${e.message?.take(300)}")
            }
            failures += problems
        }
        return Direction(FallbackScript.build(input, style), maxAttempts, usedFallback = true, failures = failures)
    }

    /** Admite que la IA envuelva el JSON en un bloque de código o añada texto alrededor. */
    internal fun parse(answer: String): MontageScript {
        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        require(start >= 0 && end > start) { "No hay ningún objeto JSON" }
        return MontageJson.decodeFromString(MontageScript.serializer(), answer.substring(start, end + 1))
    }
}

/** El encargo para la IA: el estilo, las reglas, el material y, si hubo, los fallos del intento anterior. */
object MontagePrompt {
    private val pretty = Json { prettyPrint = false }

    fun build(input: MontageInput, style: MontageStyle, previousProblems: List<String>?): String {
        val e = input.experience
        val material = buildJsonObject {
            put("experiencia", buildJsonObject {
                put("titulo", e.title)
                put("tipo", e.kind.name)
                e.objective?.let { put("destino", it) }
                e.origin?.let { put("origen", it) }
                put("idioma", input.language)
                put("porDias", !input.continuous)
            })
            put("lugaresPermitidos", JsonArray(input.places.sorted().map(::JsonPrimitive)))
            put("dias", JsonArray(input.days.map(::JsonPrimitive)))
            put("clips", buildJsonArray {
                input.clips.forEach { c ->
                    add(buildJsonObject {
                        put("momentId", c.momentId)
                        put("attachmentId", c.attachmentId)
                        put("tipo", c.kind.name)
                        put("dia", c.day)
                        put("hora", c.time.toString())
                        c.durationSeconds?.let { put("duracionVideo", it) }
                        c.body?.let { put("texto", it.take(400)) }
                        input.narrations[c.momentId]?.let { put("notasDeVoz", JsonArray(it.map(::JsonPrimitive))) }
                    })
                }
            })
        }
        val minSeconds = input.minSeconds(style)
        val retry = previousProblems?.let {
            "\n\nTu guion anterior no valía por esto. Corrígelo y devuelve el guion completo:\n" + it.joinToString("\n") { p -> "- $p" }
        }.orEmpty()
        return """
Eres el montador de Tokimichi. Escribe el guion de una película de recuerdos con el estilo «${style.nameEs}».

Estilo:
- Planos de foto entre ${style.shotMinSeconds} y ${style.shotMaxSeconds} s, unos ${style.shotTypicalSeconds} s de media. Los vídeos pueden durar hasta ${style.shotMaxSeconds * 2} s, sin pasar de lo que dura el vídeo.
- Título de unos ${style.titleSeconds} s, rótulos de día de unos ${style.dayCardSeconds} s y final de unos ${style.endingSeconds} s.
- Música: ${style.musicPrompt}.

Reglas:
- Duración total entre ${minSeconds} y ${MontageInput.MAX_SECONDS} s; apunta a unos ${input.targetSeconds.coerceIn(minSeconds, MontageInput.MAX_SECONDS)} s.
- Usa solo clips de la lista, cada uno una vez como mucho, en orden cronológico. No hace falta usarlos todos: elige los mejores y reparte entre todos los días.
- El primer segmento es el título y el último el final. ${if (input.continuous) "Es un solo bloque: no pongas rótulos de día." else "Puedes poner un rótulo de día (type \"day\") antes de los planos de cada día; place debe ser uno de lugaresPermitidos o no ponerlo."}
- Textos de ${style.captionMaxChars} caracteres como mucho, en el idioma «${input.language}», basados en lo que cuentan los momentos. No inventes lugares, nombres ni días.
- narrationId solo puede ser una nota de voz del mismo momento, y cada una una vez.
- Responde SOLO con el JSON, sin explicaciones.

Formato:
{"version":$SCRIPT_VERSION,"styleId":"${style.id}","music":"matiz opcional para la música","segments":[
 {"type":"title","text":"…","seconds":${style.titleSeconds}},
 {"type":"day","day":1,"place":"…","seconds":${style.dayCardSeconds}},
 {"type":"shot","momentId":"…","attachmentId":"…","seconds":2.5,"startSeconds":0,"caption":"opcional","narrationId":"opcional"},
 {"type":"ending","text":"…","seconds":${style.endingSeconds}}]}

Material:
${pretty.encodeToString(JsonObject.serializer(), material)}$retry
""".trim()
    }
}
