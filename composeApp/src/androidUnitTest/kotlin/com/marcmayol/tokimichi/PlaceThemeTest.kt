package com.marcmayol.tokimichi

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceThemeTest {
    @Test
    fun reconoceElPaisConOSinAcentos() {
        assertEquals(PlaceTheme.JAPAN, PlaceTheme.fromPlace("Japón"))
        assertEquals(PlaceTheme.JAPAN, PlaceTheme.fromPlace("japon"))
        assertEquals(PlaceTheme.GERMANY, PlaceTheme.fromPlace("ALEMANIA"))
        assertEquals(PlaceTheme.EGYPT, PlaceTheme.fromPlace("Egipto"))
    }

    @Test
    fun reconoceLaCiudadDentroDeUnaFrase() {
        assertEquals(PlaceTheme.JAPAN, PlaceTheme.fromPlace("Dos semanas en Kioto"))
        assertEquals(PlaceTheme.GERMANY, PlaceTheme.fromPlace("Escapada a Berlín"))
    }

    @Test
    fun reconoceNombresDeVariasPalabras() {
        assertEquals(PlaceTheme.USA, PlaceTheme.fromPlace("Estados Unidos"))
        assertEquals(PlaceTheme.USA, PlaceTheme.fromPlace("EE.UU."))
        assertEquals(PlaceTheme.USA, PlaceTheme.fromPlace("Ruta por Nueva York"))
        assertEquals(PlaceTheme.MADRID, PlaceTheme.fromPlace("Fin de semana en Madrid"))
    }

    @Test
    fun soloCoincidePorPalabraEntera() {
        assertEquals(PlaceTheme.GENERIC, PlaceTheme.fromPlace("Narañana"))
    }

    @Test
    fun loDesconocidoTieneFondoGenerico() {
        assertEquals(PlaceTheme.GENERIC, PlaceTheme.fromPlace("Escapada a Sóller"))
        assertEquals(PlaceTheme.GENERIC, PlaceTheme.fromStored("TEMA_QUE_YA_NO_EXISTE"))
    }
}
