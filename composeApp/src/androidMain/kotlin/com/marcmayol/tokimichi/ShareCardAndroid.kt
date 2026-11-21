package com.marcmayol.tokimichi

import coil3.request.ImageRequest
import coil3.request.allowHardware

/** La portada se pinta en un lienzo en memoria, que no admite los bitmaps de GPU de Coil. */
actual fun ImageRequest.Builder.forCardCanvas(): ImageRequest.Builder = allowHardware(false)
