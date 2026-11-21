package com.marcmayol.tokimichi

import coil3.request.ImageRequest

/** En iPhone las imágenes de Coil ya se pueden pintar en un lienzo en memoria. */
actual fun ImageRequest.Builder.forCardCanvas(): ImageRequest.Builder = this
