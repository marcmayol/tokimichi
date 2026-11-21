package com.marcmayol.tokimichi

/**
 * La foto de partida de una experiencia. Se deduce del nombre sin conexión, y lo que no se reconoce cae en
 * [GENERIC]: ninguna experiencia se queda sin foto. Para añadir un destino basta con una entrada
 * más y su foto en composeResources/drawable.
 */
enum class PlaceTheme(private val names: Set<String>) {
    JAPAN(setOf("japon", "japan", "tokio", "tokyo", "kioto", "kyoto", "osaka", "nara", "hiroshima", "hokkaido", "okinawa", "fuji")),
    GERMANY(setOf("alemania", "germany", "deutschland", "berlin", "munich", "hamburgo", "hamburg", "colonia", "frankfurt")),
    EGYPT(setOf("egipto", "egypt", "cairo", "luxor", "asuan", "aswan", "giza", "guiza")),
    MADRID(setOf("madrid")),
    USA(setOf("estados unidos", "eeuu", "ee uu", "usa", "united states", "nueva york", "new york", "california", "san francisco", "los angeles", "chicago", "las vegas", "miami", "texas")),
    BIRTHDAY(emptySet()),
    PARTY(emptySet()),
    MEETUP(emptySet()),
    EXCURSION(emptySet()),
    GETAWAY(emptySet()),
    GENERIC(emptySet());

    /** Un destino reconocido ya dice dónde estás; lo demás cede la portada a la primera foto propia. */
    val isDestination: Boolean
        get() = names.isNotEmpty()

    companion object {
        /** En un viaje manda el lugar. En una celebración, lo que se celebra, sea donde sea. */
        fun forExperience(kind: ExperienceKind, title: String): PlaceTheme = when (kind) {
            ExperienceKind.BIRTHDAY -> BIRTHDAY
            ExperienceKind.PARTY -> PARTY
            ExperienceKind.MEETUP -> MEETUP
            ExperienceKind.EXCURSION -> fromPlace(title).takeIf { it.isDestination } ?: EXCURSION
            ExperienceKind.GETAWAY -> fromPlace(title).takeIf { it.isDestination } ?: GETAWAY
            // En familia, la portada la pone la primera foto propia, salvo que el nombre diga un destino.
            ExperienceKind.TRIP, ExperienceKind.FAMILY, ExperienceKind.OTHER -> fromPlace(title)
        }

        fun fromPlace(text: String): PlaceTheme {
            val normalized = " " + normalize(text) + " "
            return entries.firstOrNull { theme -> theme.names.any { " $it " in normalized } } ?: GENERIC
        }

        fun fromStored(name: String): PlaceTheme =
            entries.firstOrNull { it.name == name } ?: GENERIC

        private fun normalize(text: String): String =
            text.lowercase()
                .replace('á', 'a').replace('é', 'e').replace('í', 'i')
                .replace('ó', 'o').replace('ú', 'u').replace('ü', 'u')
                .replace('ñ', 'n')
                .replace(".", "")
                .replace(Regex("[^a-z]+"), " ")
                .trim()
    }
}
