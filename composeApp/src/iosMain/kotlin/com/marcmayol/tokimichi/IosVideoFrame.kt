package com.marcmayol.tokimichi

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVURLAsset
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSURL
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

/**
 * Coil en iOS no sabe sacar un fotograma de un vídeo (en Android lo hace coil-video): sin esto, los
 * vídeos salían como un recuadro vacío en la línea del tiempo, en el momento y en el visor.
 */
@OptIn(ExperimentalForeignApi::class)
class IosVideoFrameDecoder(private val path: String) : Decoder {
    override suspend fun decode(): DecodeResult? {
        val bytes = firstFrameJpeg(path) ?: return null
        val bitmap = Bitmap.makeFromImage(Image.makeFromEncoded(bytes))
        return DecodeResult(image = bitmap.asImage(), isSampled = true)
    }

    class Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            val file = result.source.fileOrNull() ?: return null
            val extension = file.name.substringAfterLast('.', "").lowercase()
            val isVideo = result.mimeType?.startsWith("video/") == true || extension in VIDEO_EXTENSIONS
            return if (isVideo) IosVideoFrameDecoder(file.toString()) else null
        }
    }

    private companion object {
        val VIDEO_EXTENSIONS = setOf("mov", "mp4", "m4v", "3gp")

        /** El fotograma del principio, ya girado como se grabó y a 1080 px de lado como mucho. */
        fun firstFrameJpeg(path: String): ByteArray? = runCatching {
            val generator = AVAssetImageGenerator(AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null))
            generator.appliesPreferredTrackTransform = true
            generator.maximumSize = CGSizeMake(1080.0, 1080.0)
            val frame = generator.copyCGImageAtTime(CMTimeMake(0, 600), null, null) ?: return null
            val data = try {
                UIImageJPEGRepresentation(UIImage(cGImage = frame), 0.85)
            } finally {
                CGImageRelease(frame)
            } ?: return null
            ByteArray(data.length.toInt()).also { bytes ->
                if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
            }
        }.onFailure { AppLog.w("miniatura", "No se pudo sacar el fotograma de un vídeo", it) }.getOrNull()
    }
}
