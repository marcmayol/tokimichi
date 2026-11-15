package com.marcmayol.tokimichi

import com.marcmayol.tokimichi.montage.ClipKind
import com.marcmayol.tokimichi.montage.MontageExperience
import com.marcmayol.tokimichi.montage.MontageFile
import com.marcmayol.tokimichi.montage.MontageMoment

/**
 * Pasa una experiencia al modelo del montaje. Los archivos se identifican por su ruta en la copia
 * («media/…»), igual que en experiencias.json: así la app y el servidor hablan de los mismos.
 */
fun Experience.toMontage() = MontageExperience(
    id = id,
    title = title,
    kind = kind.name,
    origin = origin,
    objective = objective,
    year = startDate().year,
)

fun Moment.toMontage(experience: Experience) = MontageMoment(
    id = id,
    time = time.instant,
    day = if (experience.kind.continuous) 1 else experience.dayNumber(time.local.date).coerceAtLeast(1),
    body = body?.takeIf { it.isNotBlank() },
    files = attachments.map { MontageFile("media/" + it.relativePath, ClipKind.valueOf(it.kind.name), it.durationMs) },
)
