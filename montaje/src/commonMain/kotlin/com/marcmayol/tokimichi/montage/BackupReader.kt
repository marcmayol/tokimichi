package com.marcmayol.tokimichi.montage

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Lee el experiencias.json de una copia de Tokimichi (la de «Guardar una copia» o la de Drive).
 * Es el mismo formato que llegará al servidor con cada encargo.
 */
object BackupReader {
    data class Entry(val experience: MontageExperience, val moments: List<MontageMoment>)

    fun read(json: String): List<Entry> {
        val root = MontageJson.parseToJsonElement(json).jsonObject
        require(root.text("app") == "Tokimichi") { "No es una copia de Tokimichi" }
        return root["experiencias"]!!.jsonArray.map { it.jsonObject.toEntry() }
    }

    private fun JsonObject.toEntry(): Entry {
        val start = Instant.parse(text("inicio")!!)
        val zone = runCatching { TimeZone.of(text("zona_horaria")!!) }.getOrDefault(TimeZone.UTC)
        val startDate = start.toLocalDateTime(zone).date
        val experience = MontageExperience(
            id = text("id")!!,
            title = text("titulo").orEmpty(),
            kind = text("tipo") ?: "OTHER",
            origin = text("origen")?.takeIf { it.isNotBlank() },
            objective = text("objetivo")?.takeIf { it.isNotBlank() },
            year = startDate.year,
        )
        val moments = this["momentos"]!!.jsonArray.map { m ->
            val o = m.jsonObject
            // El día sale de la hora que marcaba el reloj donde estabas, como en la app.
            val local = LocalDateTime.parse(o.text("hora_local")!!).date
            val day = if (experience.continuous) 1 else (local.toEpochDays() - startDate.toEpochDays() + 1).coerceAtLeast(1)
            MontageMoment(
                id = o.text("id")!!,
                time = Instant.parse(o.text("instante")!!),
                day = day,
                body = o.text("texto")?.takeIf { it.isNotBlank() },
                files = o["archivos"]!!.jsonArray.mapNotNull { f ->
                    val a = f.jsonObject
                    val kind = ClipKind.entries.firstOrNull { it.name == a.text("tipo") } ?: return@mapNotNull null
                    MontageFile(a.text("ruta")!!, kind, a["duracion_ms"]?.jsonPrimitive?.longOrNull)
                },
            )
        }
        return Entry(experience, moments)
    }

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
}
