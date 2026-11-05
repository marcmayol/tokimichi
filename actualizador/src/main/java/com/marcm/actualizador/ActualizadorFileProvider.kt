package com.marcm.actualizador

import androidx.core.content.FileProvider

/**
 * Clase propia: si la app anfitriona ya declara el FileProvider de AndroidX, los dos se
 * fusionarían en uno solo al unir los manifiestos, con sus authorities en conflicto.
 */
class ActualizadorFileProvider : FileProvider()
