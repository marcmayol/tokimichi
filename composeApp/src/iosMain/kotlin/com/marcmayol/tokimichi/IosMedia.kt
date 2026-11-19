package com.marcmayol.tokimichi

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.duration
import platform.AVFoundation.creationDate
import platform.AVFoundation.dateValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreGraphics.CGImageRelease
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSDate
import platform.Foundation.NSDictionary
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithURL
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeJPEG

/**
 * Los archivos viven en Documents/media; en la base de datos solo su ruta relativa.
 * La carpeta del contenedor cambia al reinstalar o actualizar: por eso nunca se guarda la ruta entera.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object IosMedia : MediaStore {
    private val fm get() = NSFileManager.defaultManager

    val root: String by lazy {
        val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String
        "$docs/media".also { fm.createDirectoryAtPath(it, true, null, null) }
    }

    fun path(relativePath: String) = "$root/$relativePath"

    fun url(relativePath: String): NSURL = NSURL.fileURLWithPath(path(relativePath))

    override fun listAll(): List<String> =
        fm.contentsOfDirectoryAtPath(root, null).orEmpty().map { it as String }.filterNot { it.startsWith(".") }

    override fun delete(relativePath: String) {
        fm.removeItemAtPath(path(relativePath), null)
    }

    fun newTempPath(extension: String): String = NSTemporaryDirectory() + NSUUID().UUIDString + "." + extension

    fun size(path: String): Long? =
        (fm.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber)?.longLongValue

    /** Mueve (o copia, si no se puede mover) a la carpeta de la app con un nombre nuevo. */
    fun adopt(sourcePath: String, extension: String, mime: String, kind: AttachmentKind, move: Boolean = true): NewAttachment? {
        val name = NSUUID().UUIDString.lowercase() + "." + extension.lowercase()
        val target = path(name)
        val ok = (move && fm.moveItemAtPath(sourcePath, target, null)) || fm.copyItemAtPath(sourcePath, target, null)
        if (!ok) return null
        val duration = if (kind == AttachmentKind.PHOTO) null else durationMs(target)
        val place = if (kind == AttachmentKind.VIDEO) IosPlace.fromVideo(target) else null
        return NewAttachment(name, kind, mime, size(target), duration, place)
    }

    fun durationMs(path: String): Long? = runCatching {
        val seconds = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null).duration.useContents {
            if (timescale == 0) 0.0 else value.toDouble() / timescale
        }
        (seconds * 1000).toLong().takeIf { it > 0 }
    }.getOrNull()

    fun mimeFor(extension: String, fallback: String): String =
        UTType.typeWithFilenameExtension(extension)?.preferredMIMEType ?: fallback

    /**
     * Las fotos del iPhone suelen ser HEIC, que el visor de la app no sabe pintar. Se guardan en JPEG,
     * ya giradas como se ven y a 4096 px de lado como mucho. Devuelve también la hora de la cámara.
     */
    fun importPhoto(sourcePath: String, zone: TimeZone): ImportedFile? {
        val source = withCfUrl(sourcePath) { CGImageSourceCreateWithURL(it, null) } ?: return null
        val time = photoTime(source, zone)
        // Al pasar a JPEG se pierde el EXIF: la ubicación se lee antes y va a la base de datos.
        val place = runCatching {
            IosPlace.fromPhotoProperties(CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0u, null)) as? NSDictionary)
        }.getOrNull()
        val options = CFBridgingRetain(
            mapOf<Any?, Any?>(
                CFBridgingRelease(kCGImageSourceCreateThumbnailFromImageAlways) to true,
                CFBridgingRelease(kCGImageSourceCreateThumbnailWithTransform) to true,
                CFBridgingRelease(kCGImageSourceThumbnailMaxPixelSize) to 4096,
            ) as NSDictionary,
        ) as CFDictionaryRef?
        val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, options)
        CFBridgingRelease(options)
        CFBridgingRelease(source)
        image ?: return null
        val tmp = newTempPath("jpg")
        val written = try {
            val jpeg = CFBridgingRetain(UTTypeJPEG.identifier) as platform.CoreFoundation.CFStringRef?
            val dest = withCfUrl(tmp) { CGImageDestinationCreateWithURL(it, jpeg, 1u, null) }
            CFBridgingRelease(jpeg)
            dest ?: return null
            val props = CFBridgingRetain(
                mapOf<Any?, Any?>(CFBridgingRelease(kCGImageDestinationLossyCompressionQuality) to 0.9) as NSDictionary,
            ) as CFDictionaryRef?
            CGImageDestinationAddImage(dest, image, props)
            val ok = CGImageDestinationFinalize(dest)
            CFBridgingRelease(props)
            CFBridgingRelease(dest)
            ok
        } finally {
            CGImageRelease(image)
        }
        if (!written) return null
        val attachment = adopt(tmp, "jpg", "image/jpeg", AttachmentKind.PHOTO) ?: return null
        return ImportedFile(attachment.copy(place = place), time)
    }

    private fun photoTime(source: platform.ImageIO.CGImageSourceRef, zone: TimeZone): PlaceTime? = runCatching {
        val props = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0u, null)) as? NSDictionary ?: return null
        val exif = props.objectForKey("{Exif}") as? NSDictionary ?: return null
        exifTime(exif.objectForKey("DateTimeOriginal") as? String, exif.objectForKey("OffsetTimeOriginal") as? String, zone)
    }.getOrNull()

    /** Vídeos y audios: tal cual, con la fecha que guarde el propio archivo. */
    fun importAsIs(sourcePath: String, kind: AttachmentKind, fallbackMime: String, zone: TimeZone, move: Boolean): ImportedFile? {
        val extension = sourcePath.substringAfterLast('.', "bin")
        val time = creationTime(sourcePath, zone)
        val attachment = adopt(sourcePath, extension, mimeFor(extension, fallbackMime), kind, move) ?: return null
        return ImportedFile(attachment, time)
    }

    private fun creationTime(path: String, zone: TimeZone): PlaceTime? = runCatching {
        val date: NSDate = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null).creationDate?.dateValue ?: return null
        val instant = Instant.fromEpochMilliseconds((date.timeIntervalSince1970 * 1000).toLong())
        PlaceTime.at(instant, zone).takeIf { instant > Instant.parse("1990-01-01T00:00:00Z") }
    }.getOrNull()

    private inline fun <R> withCfUrl(path: String, block: (platform.CoreFoundation.CFURLRef?) -> R): R {
        val url = CFBridgingRetain(NSURL.fileURLWithPath(path)) as platform.CoreFoundation.CFURLRef?
        try {
            return block(url)
        } finally {
            CFBridgingRelease(url)
        }
    }
}
