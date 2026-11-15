package com.marcmayol.tokimichi.montage

import kotlinx.datetime.Instant

enum class ClipKind { PHOTO, VIDEO, AUDIO }

/** Lo que el montaje necesita de una experiencia. No usa el modelo de la app: lo comparte con el fabricante. */
data class MontageExperience(
    val id: String,
    val title: String,
    /** El nombre del tipo en la app: TRIP, GETAWAY, PARTY… */
    val kind: String,
    val origin: String?,
    val objective: String?,
    val year: Int,
) {
    /** Los viajes y las escapadas van por días; lo demás es un solo bloque. */
    val continuous: Boolean get() = kind !in DAILY_KINDS

    companion object {
        val DAILY_KINDS = setOf("TRIP", "GETAWAY")
    }
}

/** Un archivo de un momento. [id] es su ruta dentro de la copia, única y estable. */
data class MontageFile(val id: String, val kind: ClipKind, val durationMs: Long?)

/** Un momento. [day] empieza en 1; en los eventos siempre es 1. */
data class MontageMoment(
    val id: String,
    val time: Instant,
    val day: Int,
    val body: String?,
    val files: List<MontageFile>,
)
