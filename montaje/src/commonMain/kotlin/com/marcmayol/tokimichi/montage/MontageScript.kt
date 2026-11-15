package com.marcmayol.tokimichi.montage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Sube cuando cambie el formato; el fabricante rechaza los guiones de una versión que no conoce. */
const val SCRIPT_VERSION = 1

/**
 * El guion de una película: lo que escribe la IA (o el montaje de reserva) y lo que monta el
 * fabricante. Solo nombra momentos y archivos por su id: la IA no puede inventar fotos.
 */
@Serializable
data class MontageScript(
    val version: Int = SCRIPT_VERSION,
    val styleId: String,
    /** Matices de la música que se añaden a los del estilo («con sonido de olas»). */
    val music: String? = null,
    val segments: List<Segment>,
) {
    val seconds: Double get() = segments.sumOf { it.seconds }
}

@Serializable
sealed class Segment {
    abstract val seconds: Double
}

/** El rótulo de entrada, con el título de la película. */
@Serializable
@SerialName("title")
data class TitleCard(val text: String, override val seconds: Double) : Segment()

/** «Día 2 · Kioto». El texto lo pone el fabricante en el idioma del usuario; aquí solo el día y el lugar. */
@Serializable
@SerialName("day")
data class DayCard(val day: Int, val place: String? = null, override val seconds: Double) : Segment()

/** Una foto o un trozo de vídeo de un momento, con su rótulo y, si hay, una nota de voz encima. */
@Serializable
@SerialName("shot")
data class Shot(
    val momentId: String,
    val attachmentId: String,
    override val seconds: Double,
    /** Para vídeos: desde qué segundo del vídeo empieza el plano. */
    val startSeconds: Double = 0.0,
    val caption: String? = null,
    /** Una nota de voz del mismo momento, que suena como narración. */
    val narrationId: String? = null,
) : Segment()

/** El rótulo final. */
@Serializable
@SerialName("ending")
data class EndCard(val text: String, override val seconds: Double) : Segment()

val MontageJson = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    encodeDefaults = false
    prettyPrint = false
}
