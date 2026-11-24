package com.marcmayol.tokimichi

import platform.Foundation.NSTemporaryDirectory

import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

import kotlinx.cinterop.usePinned

import kotlinx.cinterop.addressOf

import androidx.compose.ui.graphics.asSkiaBitmap

import androidx.compose.ui.graphics.ImageBitmap

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.create
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVEncoderBitRateKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.AVFoundation.AVPlayer
import platform.AVKit.AVPlayerViewController
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.Foundation.NSFileManager
import platform.Foundation.NSItemProvider
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSString
import platform.Foundation.NSURLSession
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setValue
import platform.Foundation.NSUTF8StringEncoding
import platform.UIKit.UIImageWriteToSavedPhotosAlbum
import platform.UIKit.UISaveVideoAtPathToSavedPhotosAlbum
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.PHPickerConfiguration
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIActivityViewController
import platform.MessageUI.MFMailComposeResult
import platform.MessageUI.MFMailComposeViewController
import platform.MessageUI.MFMailComposeViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerMediaURL
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerQualityTypeHigh
import platform.Foundation.writeToFile
import platform.Foundation.stringByAddingPercentEncodingWithAllowedCharacters
import platform.Foundation.URLQueryAllowedCharacterSet
import platform.AVFoundation.play
import platform.Foundation.preferredLanguages
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.math.pow

/** Cómo va una subida de archivos. Vive fuera de la pantalla, como en Android. */
object IosImport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var status by mutableStateOf<ImportStatus?>(null)
        private set

    val running: Boolean get() = status?.finished == false

    fun clear() {
        if (!running) status = null
    }

    /** [load] copia cada archivo a la app y dice cuándo se hizo. */
    fun start(experienceId: String, total: Int, repo: Repository, load: suspend (Int) -> ImportedFile?, after: () -> Unit) {
        if (total == 0 || running) return
        status = ImportStatus(experienceId, 0, total)
        scope.launch {
            val zone = TimeZone.currentSystemDefault()
            val files = (0 until total).mapNotNull { index ->
                runCatching { load(index) }
                    .onFailure { AppLog.e("subida", "No se pudo copiar el archivo ${index + 1} de $total", it) }
                    .getOrNull().also { status = ImportStatus(experienceId, index + 1, total) }
            }
            val undated = runCatching { repo.importMoments(experienceId, files, zone) }
                .onFailure { AppLog.e("subida", "No se pudieron guardar los momentos", it) }
            AppLog.i("subida", "Subida: ${files.size} de $total archivos, ${undated.getOrDefault(0)} sin fecha")
            withContext(Dispatchers.Main) { after() }
            val added = if (undated.isSuccess) files.size else 0
            status = ImportStatus(
                experienceId, total, total, finished = true,
                added = added, failed = total - added, undated = undated.getOrDefault(0),
            )
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
class IosPlatform(private val repo: Repository) : Platform {
    /** La pantalla de Compose: desde ella se presentan la cámara, los selectores y el reproductor. */
    lateinit var controller: UIViewController

    private val main = MainScope()
    private val defaults = NSUserDefaults.standardUserDefaults
    private var recorder: AVAudioRecorder? = null
    private var recordingPath: String? = null
    private var player: AVAudioPlayer? = null
    private var playingPath: String? = null

    // Los delegados de UIKit son referencias débiles: hay que guardarlos mientras se usan.
    private var activeDelegate: NSObject? = null

    private var themeState by mutableStateOf(
        ThemeMode.entries.firstOrNull { it.name == defaults.stringForKey(KEY_THEME) } ?: ThemeMode.SYSTEM,
    )
    private var languageState by mutableStateOf(AppLanguage.fromStored(defaults.stringForKey(KEY_LANGUAGE)))
    private var senderState by mutableStateOf(defaults.stringForKey(KEY_SENDER).orEmpty())
    // Encendido por defecto, como en Android: lo hecho con la cámara también queda en Fotos.
    private var galleryState by mutableStateOf(defaults.objectForKey(KEY_GALLERY) == null || defaults.boolForKey(KEY_GALLERY))

    // ——— Mandar momentos y días ———

    // En iOS el menú de compartir ya pone WhatsApp delante si se usa a menudo.
    override val shareApp: String? = null

    private var slideStamp = 0L

    override fun slideFile(image: ImageBitmap, index: Int): String? {
        if (index == 0) slideStamp = NSDate().timeIntervalSince1970.toLong()
        return saveCard(image, "tokimichi-montaje-$slideStamp-${(index + 1).toString().padStart(3, '0')}.jpg")?.path
    }

    override fun shareFile(path: String, mime: String) {
        val share = UIActivityViewController(activityItems = listOf(NSURL.fileURLWithPath(path)), applicationActivities = null)
        controller.presentViewController(share, animated = true, completion = null)
    }

    override fun shareSlides(paths: List<String>) {
        val items = paths.map { NSURL.fileURLWithPath(it) }
        if (items.isEmpty()) return
        val share = UIActivityViewController(activityItems = items, applicationActivities = null)
        controller.presentViewController(share, animated = true, completion = null)
    }

    override val canSaveImages: Boolean get() = true

    /** A Fotos, una a una. iOS pide permiso la primera vez (NSPhotoLibraryAddUsageDescription). */
    override fun saveSlides(paths: List<String>, done: (Int) -> Unit) {
        // El permiso va antes: UIImageWriteToSavedPhotosAlbum no avisa si se deniega, y se diría
        // «guardadas» sin estarlo. Si ya está decidido, responde al momento y sin preguntar.
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
            dispatch_async(dispatch_get_main_queue()) {
                val allowed = status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited
                if (allowed) paths.forEach { UIImageWriteToSavedPhotosAlbum(UIImage(contentsOfFile = it), null, null, null) }
                done(if (allowed) paths.size else 0)
            }
        }
    }


    override fun shareFiles(text: String, files: List<Attachment>, card: ImageBitmap?, then: (() -> Unit)?) {
        val items = listOfNotNull<Any>(text.takeIf { it.isNotBlank() }, card?.let { saveCard(it) }) + files.map { NSURL.fileURLWithPath(IosMedia.path(it.relativePath)) }
        val share = UIActivityViewController(activityItems = items, applicationActivities = null)
        // Al cerrarse, el siguiente envío (si se ha mandado: si se cancela, se para ahí).
        share.completionWithItemsHandler = { _, completed, _, _ -> if (completed) then?.invoke() }
        controller.presentViewController(share, animated = true, completion = null)
    }

    /** La tarjeta del envío, como JPEG en la carpeta temporal. */
    @OptIn(ExperimentalForeignApi::class)
    private fun saveCard(card: ImageBitmap, name: String = "tokimichi-compartir.jpg"): NSURL? = runCatching {
        val bytes = org.jetbrains.skia.Image.makeFromBitmap(card.asSkiaBitmap())
            .encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 92)?.bytes ?: return null
        val path = NSTemporaryDirectory() + name
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        if (data.writeToFile(path, atomically = true)) NSURL.fileURLWithPath(path) else null
    }.getOrNull()

    override var senderName: String
        get() = senderState
        set(value) {
            senderState = value
            defaults.setObject(value, KEY_SENDER)
        }

    override var saveToGallery: Boolean
        get() = galleryState
        set(value) {
            galleryState = value
            defaults.setBool(value, KEY_GALLERY)
        }

    override fun currentPlace(onResult: (GeoPoint?) -> Unit) {
        val go = {
            main.launch { onResult(IosPlace.current()) }
            Unit
        }
        if (IosPlace.undecided) {
            IosPlace.ask {
                placeGrantedState = it
                go()
            }
        } else if (!IosPlace.granted) {
            // Denegado: iOS no vuelve a preguntar. Se abre la ficha de Tokimichi en Ajustes para darlo.
            openAppSettings()
            onResult(null)
        } else {
            go()
        }
    }

    override suspend fun searchPlaces(query: String): List<PlaceHit> = IosPlaceSearch.find(query)

    // NSURLSession sigue las redirecciones sola: URL de la respuesta es adonde llevó el enlace corto.
    override suspend fun fetchLink(url: String): LinkPage? {
        val target = NSURL.URLWithString(url) ?: return null
        // Sin la cookie, en Europa Google manda antes a su página de cookies y no se llega al sitio.
        val request = platform.Foundation.NSMutableURLRequest(uRL = target)
        request.setValue("SOCS=CAI; CONSENT=YES+", forHTTPHeaderField = "Cookie")
        return suspendCancellableCoroutine { cont ->
            val task = NSURLSession.sharedSession.dataTaskWithRequest(request, completionHandler = { data, response, error ->
                val final = (response as? NSHTTPURLResponse)?.URL?.absoluteString ?: url
                val body = data?.let { NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString() }.orEmpty()
                if (cont.isActive) cont.resume(if (error != null && data == null) null else LinkPage(final, body))
            })
            cont.invokeOnCancellation { task.cancel() }
            task.resume()
        }
    }

    // ——— Ubicación ———

    // Encendido por defecto: lo que falta es el permiso, que se pide con la primera foto o vídeo.
    private var placeWanted by mutableStateOf(defaults.objectForKey(KEY_PLACE) == null || defaults.boolForKey(KEY_PLACE))
    // Cambia al responder al permiso: con él, Ajustes se repinta.
    private var placeGrantedState by mutableStateOf(false)
    private var placeJob: Deferred<GeoPoint?>? = null

    override val capturePlace: Boolean
        get() = placeWanted && (placeGrantedState || IosPlace.granted)

    override fun setCapturePlace(on: Boolean) {
        placeWanted = on
        defaults.setBool(on, KEY_PLACE)
        if (!on) return
        if (IosPlace.undecided) {
            IosPlace.ask { placeGrantedState = it }
        } else if (!IosPlace.granted) {
            // iOS no vuelve a preguntar: se abre la ficha de Tokimichi en Ajustes, como en Android.
            openAppSettings()
        }
    }

    private fun openAppSettings() {
        NSURL.URLWithString(platform.UIKit.UIApplicationOpenSettingsURLString)?.let {
            UIApplication.sharedApplication.openURL(it, options = emptyMap<Any?, Any>(), completionHandler = null)
        }
    }

    /** La primera foto o el primer vídeo preguntan por la ubicación; luego se cambia en Ajustes. */
    private fun withPlace(then: () -> Unit) {
        if (placeWanted && IosPlace.undecided) {
            IosPlace.ask {
                placeGrantedState = it
                startPlace()
                then()
            }
        } else {
            startPlace()
            then()
        }
    }

    private fun startPlace() {
        placeJob?.cancel()
        placeJob = if (placeWanted && IosPlace.granted) main.async { IosPlace.current() } else null
    }

    /** Lo que dice el archivo manda; si no dice nada, dónde estaba el iPhone. */
    private suspend fun NewAttachment.located(): NewAttachment {
        if (place != null) return this
        val job = placeJob ?: return this
        return copy(place = withTimeoutOrNull(6_000) { job.await() })
    }

    override fun openMap(place: GeoPoint, label: String) {
        val q = label.encodeQuery()
        val url = NSURL.URLWithString("https://maps.apple.com/?ll=${place.query()}&q=$q") ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
    }

    override fun shareMedia(relativePath: String, kind: AttachmentKind, place: GeoPoint?, label: String) {
        val text = if (place != null) "$label\n${place.mapsLink()}" else label
        val file = NSURL.fileURLWithPath(IosMedia.path(relativePath))
        val share = UIActivityViewController(activityItems = listOf(file, text), applicationActivities = null)
        controller.presentViewController(share, animated = true, completion = null)
    }

    private fun String.encodeQuery(): String =
        (platform.Foundation.NSString.create(string = this) as platform.Foundation.NSString)
            .stringByAddingPercentEncodingWithAllowedCharacters(platform.Foundation.NSCharacterSet.URLQueryAllowedCharacterSet) ?: ""

    init {
        useLanguage(languageState)
    }

    override fun fileUri(relativePath: String): String = IosMedia.url(relativePath).absoluteString ?: IosMedia.path(relativePath)

    // ——— Fotos y vídeos ———

    override fun pickFromGallery(onCopying: (Int) -> Unit, onPicked: (List<NewAttachment>) -> Unit) {
        // Hasta 100 de golpe, como WhatsApp (antes eran 10).
        pick(limit = 100, images = true, videos = true) { results ->
            onCopying(results.size)
            main.launch {
                val zone = TimeZone.currentSystemDefault()
                val files = withContext(Dispatchers.IO) { results.mapNotNull { loadPicked(it.itemProvider, zone)?.attachment } }
                onPicked(files)
            }
        }
    }

    override fun takePhoto(onPicked: (List<NewAttachment>) -> Unit) = camera(video = false, onPicked)

    override fun recordVideo(onPicked: (List<NewAttachment>) -> Unit) = camera(video = true, onPicked)

    override fun importVisual(experienceId: String) {
        pick(limit = 0, images = true, videos = true) { results ->
            val zone = TimeZone.currentSystemDefault()
            IosImport.start(experienceId, results.size, repo, { i -> loadPicked(results[i].itemProvider, zone) }, ::afterChange)
        }
    }

    override fun importAudio(experienceId: String) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeAudio), asCopy = true)
        picker.allowsMultipleSelection = true
        val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                activeDelegate = null
                val paths = didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.path }
                val zone = TimeZone.currentSystemDefault()
                IosImport.start(experienceId, paths.size, repo, { i ->
                    IosMedia.importAsIs(paths[i], AttachmentKind.AUDIO, "audio/mp4", zone, move = true)
                }, ::afterChange)
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                activeDelegate = null
            }
        }
        activeDelegate = delegate
        picker.delegate = delegate
        controller.presentViewController(picker, animated = true, completion = null)
    }

    override fun importStatus(): ImportStatus? = IosImport.status

    override fun clearImportStatus() = IosImport.clear()

    private fun afterChange() {
        rescheduleCheckIns()
    }

    private fun pick(limit: Long, images: Boolean, videos: Boolean, onResults: (List<PHPickerResult>) -> Unit) {
        val config = PHPickerConfiguration()
        config.selectionLimit = limit
        config.filter = PHPickerFilter.anyFilterMatchingSubfilters(
            listOfNotNull(PHPickerFilter.imagesFilter.takeIf { images }, PHPickerFilter.videosFilter.takeIf { videos }),
        )
        val picker = PHPickerViewController(configuration = config)
        val delegate = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, completion = null)
                activeDelegate = null
                val results = didFinishPicking.filterIsInstance<PHPickerResult>()
                if (results.isNotEmpty()) onResults(results)
            }
        }
        activeDelegate = delegate
        picker.delegate = delegate
        controller.presentViewController(picker, animated = true, completion = null)
    }

    /** iOS borra el archivo al salir del bloque: hay que copiarlo dentro. */
    private suspend fun loadPicked(provider: NSItemProvider, zone: TimeZone): ImportedFile? {
        val isVideo = provider.hasItemConformingToTypeIdentifier(UTTypeMovie.identifier)
        val type = if (isVideo) UTTypeMovie.identifier else UTTypeImage.identifier
        return suspendCancellableCoroutine { cont ->
            provider.loadFileRepresentationForTypeIdentifier(type) { url, _ ->
                val path = url?.path
                val file = if (path == null) {
                    null
                } else if (isVideo) {
                    runCatching { IosMedia.importAsIs(path, AttachmentKind.VIDEO, "video/quicktime", zone, move = false) }
                        .onFailure { AppLog.e("galeria", "No se pudo copiar un vídeo", it) }.getOrNull()
                } else {
                    runCatching { IosMedia.importPhoto(path, zone) }
                        .onFailure { AppLog.e("galeria", "No se pudo convertir una foto", it) }.getOrNull()
                }
                cont.resume(file)
            }
        }
    }

    private fun camera(video: Boolean, onPicked: (List<NewAttachment>) -> Unit) = withPlace { openCamera(video, onPicked) }

    private fun openCamera(video: Boolean, onPicked: (List<NewAttachment>) -> Unit) {
        val source = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (!UIImagePickerController.isSourceTypeAvailable(source)) {
            AppLog.w("camara", "Este dispositivo no tiene cámara")
            onPicked(emptyList())
            return
        }
        val picker = UIImagePickerController()
        picker.sourceType = source
        picker.mediaTypes = listOf(if (video) UTTypeMovie.identifier else UTTypeImage.identifier)
        if (video) picker.videoQuality = UIImagePickerControllerQualityTypeHigh
        val delegate = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                picker.dismissViewControllerAnimated(true, completion = null)
                activeDelegate = null
                val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                val movie = didFinishPickingMediaWithInfo[UIImagePickerControllerMediaURL] as? NSURL
                main.launch {
                    val file = withContext(Dispatchers.IO) {
                        when {
                            video && movie?.path != null -> {
                                val path = movie.path!!
                                IosMedia.adopt(path, path.substringAfterLast('.', "mov"), "video/quicktime", AttachmentKind.VIDEO)
                            }
                            image != null -> savePhoto(image)
                            else -> null
                        }
                    }
                    // También en Fotos, si así está en Ajustes.
                    if (file != null && galleryState) {
                        if (video) {
                            UISaveVideoAtPathToSavedPhotosAlbum(IosMedia.path(file.relativePath), null, null, null)
                        } else if (image != null) {
                            UIImageWriteToSavedPhotosAlbum(image, null, null, null)
                        }
                    }
                    onPicked(listOfNotNull(file?.located()))
                }
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                picker.dismissViewControllerAnimated(true, completion = null)
                activeDelegate = null
            }
        }
        activeDelegate = delegate
        picker.delegate = delegate
        controller.presentViewController(picker, animated = true, completion = null)
    }

    /** La foto de la cámara viene girada solo en sus datos: se pinta derecha antes de guardarla. */
    private fun savePhoto(image: UIImage): NewAttachment? {
        val format = UIGraphicsImageRendererFormat.defaultFormat().apply { scale = 1.0 }
        val upright = UIGraphicsImageRenderer(size = image.size, format = format).imageWithActions { _ ->
            val (w, h) = image.size.useContents { width to height }
            image.drawInRect(CGRectMake(0.0, 0.0, w, h))
        }
        val data = UIImageJPEGRepresentation(upright, 0.9) ?: return null
        val tmp = IosMedia.newTempPath("jpg")
        if (!data.writeToFile(tmp, atomically = true)) return null
        return IosMedia.adopt(tmp, "jpg", "image/jpeg", AttachmentKind.PHOTO)
    }

    // ——— Notas de voz ———

    override fun startVoice(onStarted: (Boolean) -> Unit) {
        val session = AVAudioSession.sharedInstance()
        session.requestRecordPermission { granted ->
            if (!granted) AppLog.w("voz", "Sin permiso de micrófono")
            main.launch { onStarted(granted && beginRecording()) }
        }
    }

    private fun beginRecording(): Boolean = runCatching {
        stopPlayback()
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionCategoryOptionDefaultToSpeaker, null)
        session.setActive(true, null)
        val path = IosMedia.newTempPath("m4a")
        val settings = mapOf<Any?, Any?>(
            AVFormatIDKey to kAudioFormatMPEG4AAC.toInt(),
            AVSampleRateKey to 44_100.0,
            AVNumberOfChannelsKey to 1,
            AVEncoderBitRateKey to 96_000,
        )
        val r = AVAudioRecorder(uRL = NSURL.fileURLWithPath(path), settings = settings, error = null)
        r.meteringEnabled = true
        if (!r.record()) return@runCatching false
        recorder = r
        recordingPath = path
        startPlace()
        // Que la pantalla no se apague a mitad de una nota.
        UIApplication.sharedApplication.idleTimerDisabled = true
        true
    }.onFailure { AppLog.e("voz", "No se pudo empezar a grabar", it) }.getOrDefault(false)

    override fun pauseVoice() {
        recorder?.pause()
    }

    override fun resumeVoice() {
        recorder?.record()
    }

    override fun stopVoice(): NewAttachment? {
        val r = recorder ?: return null
        val path = recordingPath
        recorder = null
        UIApplication.sharedApplication.idleTimerDisabled = false
        val seconds = r.currentTime
        r.stop()
        if (path == null) return null
        // Una grabación demasiado corta no tiene audio que guardar.
        if (seconds < 0.3) {
            NSFileManager.defaultManager.removeItemAtPath(path, null)
            return null
        }
        // La nota se guarda al momento: si la ubicación aún no ha llegado, va sin ella.
        @OptIn(ExperimentalCoroutinesApi::class)
        val here = placeJob?.takeIf { it.isCompleted && !it.isCancelled }?.getCompleted()
        return IosMedia.adopt(path, "m4a", "audio/mp4", AttachmentKind.AUDIO)?.copy(place = here)
    }

    override fun discardVoice() {
        val r = recorder ?: return
        recorder = null
        UIApplication.sharedApplication.idleTimerDisabled = false
        r.stop()
        r.deleteRecording()
    }

    override fun voiceLevel(): Float {
        val r = recorder ?: return 0f
        r.updateMeters()
        // De decibelios (-160 a 0) a una escala de 0 a 1 como la de Android.
        return 10.0.pow(r.peakPowerForChannel(0u).toDouble() / 20).toFloat().coerceIn(0f, 1f)
    }

    private val playerDelegate = object : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
            stopPlayback()
        }
    }

    override fun playVoice(relativePath: String) {
        val current = player
        if (current != null && playingPath == relativePath) {
            current.play()
            return
        }
        stopPlayback()
        runCatching {
            AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, null)
            AVAudioSession.sharedInstance().setActive(true, null)
            val p = AVAudioPlayer(contentsOfURL = IosMedia.url(relativePath), error = null)
            p.delegate = playerDelegate
            if (p.play()) {
                player = p
                playingPath = relativePath
            }
        }
    }

    override fun pausePlayback() {
        player?.pause()
    }

    override fun stopPlayback() {
        player?.stop()
        player = null
        playingPath = null
    }

    override fun playbackState(): Playback? {
        val p = player ?: return null
        val path = playingPath ?: return null
        return Playback(path, p.playing, (p.currentTime * 1000).toLong(), (p.duration * 1000).toLong())
    }

    override fun playVideo(relativePath: String) {
        stopPlayback()
        runCatching { AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, null) }
        val vc = AVPlayerViewController()
        vc.player = AVPlayer(uRL = IosMedia.url(relativePath))
        controller.presentViewController(vc, animated = true) { vc.player?.play() }
    }

    // ——— Avisos ———

    override fun rescheduleCheckIns() = IosCheckIns.reschedule(repo)

    override fun requestNotifications() = IosCheckIns.requestPermission()

    // ——— Copia ———

    override fun exportBackup(onDone: (Boolean) -> Unit) {
        main.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = IosMedia.newTempPath("d")
                    NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
                    val zip = "$dir/${T.backupFileName}"
                    ZipWriter(zip).apply {
                        add("experiencias.json", repo.exportJson().encodeToByteArray())
                        IosMedia.listAll().forEach { addFile("media/$it", IosMedia.path(it)) }
                        close()
                    }
                    zip
                }.onFailure { AppLog.e("copia", "No se pudo crear la copia", it) }.getOrNull()
            }
            if (path == null) {
                onDone(false)
                return@launch
            }
            val picker = UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path)), asCopy = true)
            val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
                override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                    activeDelegate = null
                    NSFileManager.defaultManager.removeItemAtPath(path, null)
                    AppLog.i("copia", "Copia guardada con ${IosMedia.listAll().size} archivos")
                    onDone(true)
                }

                override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                    activeDelegate = null
                    NSFileManager.defaultManager.removeItemAtPath(path, null)
                }
            }
            activeDelegate = delegate
            picker.delegate = delegate
            controller.presentViewController(picker, animated = true, completion = null)
        }
    }

    override fun sendLog() {
        val dir = IosMedia.newTempPath("d")
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val path = "$dir/tokimichi-registro.txt"
        LogFiles.write(path, AppLog.report(reportHeader()))
        val url = NSURL.fileURLWithPath(path)
        val subject = "${T.logSubject} $appVersion"
        // Con Mail configurado, el correo sale ya con destinatario y adjunto; si no, el menú de compartir.
        if (MFMailComposeViewController.canSendMail()) {
            val mail = MFMailComposeViewController()
            val delegate = object : NSObject(), MFMailComposeViewControllerDelegateProtocol {
                override fun mailComposeController(controller: MFMailComposeViewController, didFinishWithResult: MFMailComposeResult, error: platform.Foundation.NSError?) {
                    controller.dismissViewControllerAnimated(true, completion = null)
                    activeDelegate = null
                }
            }
            activeDelegate = delegate
            mail.mailComposeDelegate = delegate
            mail.setToRecipients(listOf(SUPPORT_EMAIL))
            mail.setSubject(subject)
            mail.setMessageBody("", false)
            platform.Foundation.NSData.create(contentsOfURL = url)?.let { mail.addAttachmentData(it, "text/plain", "tokimichi-registro.txt") }
            controller.presentViewController(mail, animated = true, completion = null)
        } else {
            val share = UIActivityViewController(activityItems = listOf("$subject · $SUPPORT_EMAIL", url), applicationActivities = null)
            controller.presentViewController(share, animated = true, completion = null)
        }
    }

    // La copia en Google Drive aún no está en iOS: Ajustes no enseña la sección.
    override val hasDriveCopy: Boolean get() = false
    override fun driveCopy(): DriveCopyStatus = DriveCopyStatus()
    override fun enableDriveCopy() {}
    override fun disableDriveCopy() {}
    override fun copyToDriveNow() {}

    // En iOS se actualiza desde la tienda.
    override fun updateStatus(): AppUpdate? = null
    override fun checkForUpdates() {}
    override fun installUpdate() {}

    override val appVersion: String =
        platform.Foundation.NSBundle.mainBundle.infoDictionary?.get("CFBundleShortVersionString") as? String ?: ""

    override var themeMode: ThemeMode
        get() = themeState
        set(value) {
            themeState = value
            defaults.setObject(value.name, KEY_THEME)
            applyInterfaceStyle()
        }

    override var language: AppLanguage
        get() = languageState
        set(value) {
            if (value == languageState) return
            defaults.setObject(value.name, KEY_LANGUAGE)
            useLanguage(value)
            languageState = value
            rescheduleCheckIns()
        }

    /**
     * Con «Claro» u «Oscuro» la ventana entera adopta ese modo: así la hora y la batería se leen sobre
     * el fondo de la app. En «Automático» se deja al sistema.
     */
    fun applyInterfaceStyle() {
        val window = controller.view.window ?: return
        window.overrideUserInterfaceStyle = when (themeState) {
            ThemeMode.SYSTEM -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            ThemeMode.LIGHT -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            ThemeMode.DARK -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
    }

    companion object {
        private const val KEY_THEME = "tema"
        private const val KEY_LANGUAGE = "idioma"
        private const val KEY_PLACE = "guardar_ubicacion"
        private const val KEY_SENDER = "nombre_al_enviar"
        private const val KEY_GALLERY = "guardar_en_galeria"

        /** Versión, sistema, modelo e idioma: lo que hace falta para entender un informe. */
        fun reportHeader(): String {
            val bundle = platform.Foundation.NSBundle.mainBundle.infoDictionary
            val device = platform.UIKit.UIDevice.currentDevice
            return "${bundle?.get("CFBundleShortVersionString")} (${bundle?.get("CFBundleVersion")}) · " +
                "${device.systemName} ${device.systemVersion} · ${device.model} · ${if (T.english) "en" else "es"}"
        }

        private fun useLanguage(language: AppLanguage) {
            val system = platform.Foundation.NSLocale.preferredLanguages.firstOrNull() as? String ?: "en"
            T.useLanguage(language.code ?: system.substringBefore('-'))
        }
    }
}
