package com.marcmayol.tokimichi.montage

import kotlinx.serialization.Serializable

@Serializable
enum class Transition { CUT, CROSSFADE, SLIDE, ZOOM_PUNCH, FLASH, FADE_TO_BLACK }

/**
 * Un estilo de película: la plantilla que la IA rellena. Es serializable porque los estilos
 * temáticos (anime, oeste…) llegarán como ficheros del servidor, sin sacar otra versión de la app.
 *
 * Las duraciones son de cada plano. Un vídeo puede durar hasta el doble de [shotMaxSeconds].
 */
@Serializable
data class MontageStyle(
    val id: String,
    val nameEs: String,
    val nameEn: String,
    val shotMinSeconds: Double,
    val shotTypicalSeconds: Double,
    val shotMaxSeconds: Double,
    val transition: Transition,
    val transitionSeconds: Double,
    /** Cuánto se acerca la cámara a las fotos durante el plano: 0 nada, 1 mucho. */
    val kenBurns: Double,
    val musicPrompt: String,
    /** Fondo, texto y acento de los rótulos, en hexadecimal. */
    val palette: List<String>,
    val font: String,
    val titleSeconds: Double = 3.0,
    val dayCardSeconds: Double = 2.0,
    val endingSeconds: Double = 3.0,
    val captionMaxChars: Int = 60,
) {
    init {
        require(shotMinSeconds in 0.5..shotTypicalSeconds && shotTypicalSeconds <= shotMaxSeconds) { "Duraciones de plano incoherentes en $id" }
    }
}

object MontageStyles {
    val cheerful = MontageStyle(
        id = "alegre", nameEs = "Alegre", nameEn = "Cheerful",
        shotMinSeconds = 1.5, shotTypicalSeconds = 2.5, shotMaxSeconds = 4.0,
        transition = Transition.SLIDE, transitionSeconds = 0.3, kenBurns = 0.4,
        musicPrompt = "Pop alegre y luminoso, unos 120 bpm, palmas y guitarra acústica, sin voz",
        palette = listOf("#FFF6E9", "#3B2F2F", "#FF8A5B"), font = "Zen Maru Gothic",
    )
    val neutral = MontageStyle(
        id = "neutro", nameEs = "Neutro", nameEn = "Neutral",
        shotMinSeconds = 2.5, shotTypicalSeconds = 3.5, shotMaxSeconds = 5.0,
        transition = Transition.CROSSFADE, transitionSeconds = 0.6, kenBurns = 0.3,
        musicPrompt = "Instrumental acústico suave, unos 95 bpm, piano y guitarra, sin voz",
        palette = listOf("#F4F4F2", "#2A2A2A", "#7A9E9F"), font = "M PLUS Rounded 1c",
    )
    val lively = MontageStyle(
        id = "muy-animado", nameEs = "Muy animado", nameEn = "Upbeat",
        shotMinSeconds = 0.8, shotTypicalSeconds = 1.5, shotMaxSeconds = 2.5,
        transition = Transition.ZOOM_PUNCH, transitionSeconds = 0.15, kenBurns = 0.6,
        musicPrompt = "Electrónica enérgica, unos 128 bpm, ritmo marcado y sintetizadores brillantes, sin voz",
        palette = listOf("#1B1035", "#FFFFFF", "#FFD23F"), font = "M PLUS Rounded 1c",
        titleSeconds = 2.5, dayCardSeconds = 1.5, endingSeconds = 2.5,
    )
    val rock = MontageStyle(
        id = "rock", nameEs = "Rock", nameEn = "Rock",
        shotMinSeconds = 1.0, shotTypicalSeconds = 2.0, shotMaxSeconds = 3.0,
        transition = Transition.FLASH, transitionSeconds = 0.1, kenBurns = 0.2,
        musicPrompt = "Rock con guitarras eléctricas distorsionadas y batería potente, unos 140 bpm, sin voz",
        palette = listOf("#111111", "#F2F2F2", "#E63946"), font = "M PLUS Rounded 1c",
    )
    val sad = MontageStyle(
        id = "triste", nameEs = "Triste", nameEn = "Melancholic",
        shotMinSeconds = 3.0, shotTypicalSeconds = 4.5, shotMaxSeconds = 6.0,
        transition = Transition.FADE_TO_BLACK, transitionSeconds = 0.9, kenBurns = 0.25,
        musicPrompt = "Piano melancólico con cuerdas suaves, unos 70 bpm, sin voz",
        palette = listOf("#1E2430", "#E8E6E3", "#9DB4C0"), font = "Zen Maru Gothic",
        titleSeconds = 4.0, dayCardSeconds = 2.5, endingSeconds = 4.0,
    )

    /** Los estilos de base. Los temáticos se añadirán desde el servidor. */
    val base = listOf(cheerful, neutral, lively, rock, sad)

    fun byId(id: String, extra: List<MontageStyle> = emptyList()): MontageStyle? =
        (base + extra).firstOrNull { it.id == id }
}
