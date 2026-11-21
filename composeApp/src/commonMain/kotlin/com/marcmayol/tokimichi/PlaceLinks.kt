package com.marcmayol.tokimichi

/**
 * Lo que se saca de un texto pegado o compartido desde Maps: «Sóller\nhttps://maps.app.goo.gl/…»,
 * un enlace largo de Google Maps, «39.7667, 2.715» o «39°46'00"N 2°42'54"E».
 */
data class PlaceText(val point: GeoPoint?, val name: String?, val link: String?, val query: String? = null) {
    /** Un enlace corto que hay que abrir para ver adónde lleva: ahí están las coordenadas. */
    val needsFetching: Boolean get() = point == null && link != null
}

/** Una página abierta por la red: adónde llevó al final y el principio de lo que devolvió. */
data class LinkPage(val url: String, val body: String)

/**
 * El sitio de un texto pegado o compartido. Un enlace corto se abre para saber adónde lleva; si ni así
 * salen coordenadas, o es una dirección escrita, se busca por su nombre con el buscador del móvil.
 */
internal suspend fun resolvePlace(platform: Platform, text: String): MomentPlace? {
    var found = PlaceLinks.parse(text)
    val link = found.link
    if (found.needsFetching && link != null) platform.fetchLink(link)?.let { found = PlaceLinks.afterFetching(found, it) }
    found.point?.let { return MomentPlace(it, found.name) }
    val query = found.query ?: found.name ?: return null
    val hit = platform.searchPlaces(query).firstOrNull() ?: return null
    return MomentPlace(hit.place.point, found.name ?: hit.place.name)
}

/** Un resultado del buscador: el sitio, con su nombre, y la dirección para distinguirlo de otros. */
data class PlaceHit(val place: MomentPlace, val detail: String?)

object PlaceLinks {
    private val url = Regex("""https?://\S+""")
    private val num = """(-?\d{1,3}\.\d+)"""

    // De más exacto a menos: el sitio elegido (!3d!4d), lo buscado (q=), el centro del mapa (@).
    private val inLink = listOf(
        Regex("""!3d$num!4d$num"""),
        Regex("""[?&](?:q|query|ll|destination|daddr|center|sll)=(?:loc:)?$num,\s*$num"""),
        Regex("""@$num,$num"""),
        Regex("""geo:$num,$num"""),
    )
    private val decimalPair = Regex("""^\s*$num\s*[,; ]\s*$num\s*$""")
    private val commaDecimalPair = Regex("""^\s*(-?\d{1,3},\d+)\s*[; ]\s*(-?\d{1,3},\d+)\s*$""")
    private val dms = Regex(
        """(\d{1,3})\s*°\s*(\d{1,2})\s*['′]\s*(\d{1,2}(?:[.,]\d+)?)\s*["″]?\s*([NSns])\W*""" +
            """(\d{1,3})\s*°\s*(\d{1,2})\s*['′]\s*(\d{1,2}(?:[.,]\d+)?)\s*["″]?\s*([EWOewo])""",
    )
    // En la página de Google Maps: [[altura, longitud, latitud],[0,0,0],[ancho,alto],zoom] es adonde mira el mapa.
    private val pageCenter = Regex("""\[\[-?[\d.]+,(-?\d+\.\d+),(-?\d+\.\d+)\],\[0,0,0\]""")
    private val queryParam = Regex("""[?&](?:q|query|destination|daddr)=([^&#]+)""")
    private val placePath = Regex("""/maps/place/([^/@?]+)""")

    fun parse(text: String): PlaceText {
        val trimmed = text.trim()
        val link = url.find(trimmed)?.value?.trimEnd('.', ',', ')')
        val point = link?.let(::pointInLink) ?: pointInPlainText(trimmed)
        val name = nameIn(trimmed, link)
        // Sin enlace ni coordenadas, lo escrito es lo que hay que buscar: «Dotonbori», una dirección…
        val query = when {
            point != null -> null
            link != null -> queryInLink(link)
            else -> trimmed.lines().joinToString(", ") { it.trim() }.trim(',', ' ').takeIf { it.isNotEmpty() }?.take(200)
        }
        return PlaceText(point, name, link, query)
    }

    /** Lo que se sabe tras abrir el enlace corto: la dirección final o, si no, la página. */
    fun afterFetching(before: PlaceText, page: LinkPage): PlaceText {
        val target = unwrapConsent(page.url)
        val point = pointInLink(target) ?: pageCenter.find(page.body)?.let {
            GeoPoint.of(it.groupValues[2].toDoubleOrNull(), it.groupValues[1].toDoubleOrNull())
        }
        return before.copy(
            point = point,
            name = before.name ?: nameInLink(target),
            query = before.query ?: queryInLink(target) ?: nameInLink(target),
        )
    }

    /** Lo buscado en un enlace de Maps («?q=Dotonbori, Osaka»), si no son coordenadas. */
    fun queryInLink(link: String): String? =
        queryParam.find(link)?.groupValues?.get(1)?.let { percentDecode(it.replace('+', ' ')) }?.trim()
            ?.takeIf { it.isNotEmpty() && pointInPlainText(it) == null }
            ?: nameInLink(link)

    fun pointInLink(link: String): GeoPoint? {
        val decoded = percentDecode(link)
        for (pattern in inLink) {
            val m = pattern.find(decoded) ?: continue
            GeoPoint.of(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it }
        }
        return null
    }

    private fun pointInPlainText(text: String): GeoPoint? {
        decimalPair.find(text)?.let { return GeoPoint.of(it.groupValues[1].toDoubleOrNull(), it.groupValues[2].toDoubleOrNull()) }
        commaDecimalPair.find(text)?.let {
            return GeoPoint.of(it.groupValues[1].replace(',', '.').toDoubleOrNull(), it.groupValues[2].replace(',', '.').toDoubleOrNull())
        }
        dms.find(text)?.let { m ->
            val g = m.groupValues
            fun deg(d: String, mi: String, s: String) =
                d.toDouble() + mi.toDouble() / 60 + s.replace(',', '.').toDouble() / 3600
            val lat = deg(g[1], g[2], g[3]) * if (g[4].uppercase() == "S") -1 else 1
            val lon = deg(g[5], g[6], g[7]) * if (g[8].uppercase() == "W") -1 else 1
            return GeoPoint.of(lat, lon)
        }
        return null
    }

    /** La primera línea que no es el enlace ni coordenadas: Maps pone ahí el nombre del sitio. */
    private fun nameIn(text: String, link: String?): String? =
        text.lines().map { it.replace(link ?: "\u0000", "").trim() }
            .firstOrNull { it.isNotEmpty() && pointInPlainText(it) == null && url.find(it) == null && dms.find(it) == null }
            ?.take(80)
            ?: link?.let(::nameInLink)

    private fun nameInLink(link: String): String? =
        placePath.find(link)?.groupValues?.get(1)?.let { percentDecode(it.replace('+', ' ')) }?.trim()?.takeIf { it.isNotEmpty() }

    /** En Europa, Google pasa antes por su página de cookies: el destino va en «continue». */
    private fun unwrapConsent(link: String): String {
        if (!link.contains("consent.google.")) return link
        val cont = Regex("""[?&]continue=([^&]+)""").find(link)?.groupValues?.get(1) ?: return link
        return percentDecode(cont)
    }

    fun percentDecode(s: String): String {
        if ('%' !in s) return s
        val bytes = ArrayList<Byte>(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 <= s.lastIndex) {
                val hex = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    bytes.add(hex.toByte())
                    i += 3
                    continue
                }
            }
            c.toString().encodeToByteArray().forEach { bytes.add(it) }
            i++
        }
        return bytes.toByteArray().decodeToString()
    }
}
