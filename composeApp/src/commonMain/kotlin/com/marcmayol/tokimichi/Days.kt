package com.marcmayol.tokimichi

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * Todos los textos en un sitio, en español y en inglés. El idioma lo fija [useLanguage] al arrancar
 * con el del sistema (o con el que el usuario haya elegido para la app en los ajustes de Android).
 */
object T {
    /** Por defecto, español: los tests y la demo se escribieron así. */
    var english = false
        private set

    /** Español para quien tenga el móvil en español o en otra lengua de España; inglés para el resto. */
    fun useLanguage(languageCode: String) {
        english = languageCode.lowercase() !in setOf("es", "ca", "gl", "eu")
    }

    private fun t(es: String, en: String) = if (english) en else es

    val yourExperiences get() = t("Tus experiencias", "Your experiences")

    // ——— Mandar un momento o un día ———
    val send get() = t("Enviar", "Send")
    fun sendBy(app: String?) = if (app == null) send else t("Enviar por $app", "Send via $app")
    val sendMoment get() = t("Enviar el momento", "Send this moment")
    val sendDay get() = t("Enviar el día", "Send the whole day")
    val sendWhole get() = t("Enviar todo", "Send it all")
    fun wholeIntro(sender: String, title: String) =
        if (sender.isBlank()) t("Te mando «$title»:", "Here's “$title”:")
        else t("$sender te manda «$title»:", "$sender sent you “$title”:")
    fun cardWholeLead(sender: String) =
        if (sender.isBlank()) t("Todo lo de", "All of") else t("$sender te manda todo lo de", "$sender sent you all of")
    fun momentIntro(sender: String, title: String) =
        if (sender.isBlank()) t("Te mando este momento de «$title»:", "Here's a moment from “$title”:")
        else t("$sender te manda este momento de «$title»:", "$sender sent you a moment from “$title”:")
    fun dayIntro(sender: String, day: String, title: String) =
        if (sender.isBlank()) t("Te mando el $day de «$title»:", "Here's $day from “$title”:")
        else t("$sender te manda el $day de «$title»:", "$sender sent you $day from “$title”:")
    fun cardMomentLead(sender: String) =
        if (sender.isBlank()) t("Un momento de", "A moment from") else t("$sender te manda un momento de", "$sender sent you a moment from")
    fun cardDayLead(sender: String) =
        if (sender.isBlank()) t("Un día de", "A day of") else t("$sender te manda un día de", "$sender sent you a day of")
    fun cardMore(n: Int) = t("…y $n más", "…and $n more")

    // ——— Montajes ———
    val montage get() = t("Montaje", "Collage")
    val montageWhole get() = t("Montaje de todo", "Collage of it all")
    val montageMoment get() = t("Montaje del momento", "Collage of this moment")
    fun montageCount(n: Int) = t("$n diapositivas, para Instagram o WhatsApp", "$n slides, ready for Instagram or WhatsApp")
    val montageShare get() = t("Compartir el montaje", "Share the collage")
    val montagePreparing get() = t("Preparando…", "Preparing…")
    fun montagePreparingCount(done: Int, total: Int) = t("Preparando $done de $total…", "Preparing $done of $total…")
    val montageSave get() = t("Guardar", "Save")
    fun montageSaved(n: Int) = if (n == 1) t("Guardada en la galería", "Saved to your gallery")
        else t("$n imágenes guardadas en la galería", "$n images saved to your gallery")
    val montageNotSaved get() = t("No se ha podido guardar en la galería", "Couldn’t save to your gallery")
    val premium get() = t("Premium", "Premium")
    val premiumSoonTitle get() = t("Plantilla Premium", "Premium template")
    val premiumSoon get() = t(
        "Esta plantilla será de Premium. Aún no se puede desbloquear: mientras, puedes usar Clásico y Columnas.",
        "This template will be part of Premium. It can’t be unlocked yet; meanwhile you can use Classic and Columns.",
    )
    fun template(template: CarouselTemplate) = when (template) {
        CarouselTemplate.CLASSIC -> t("Clásico", "Classic")
        CarouselTemplate.COLUMNS -> t("Columnas", "Columns")
        CarouselTemplate.TORN -> t("Rasgado", "Torn")
        CarouselTemplate.DECOR -> t("Decorado", "Scrapbook")
    }
    val formatSlides get() = t("Diapositivas", "Slides")
    val formatAlbum get() = t("Álbum continuo", "Seamless album")
    val album get() = t("Álbum", "Album")
    fun albumCount(n: Int) = t("$n diapositivas que se leen seguidas, sin cortes", "$n slides that flow into each other")
    val albumNeedsPhotos get() = t("El álbum se hace con tus fotos y vídeos: aún no hay ninguno.", "Albums are made from your photos and videos: there aren’t any yet.")
    val albumShare get() = t("Compartir en PDF", "Share as PDF")
    val addMoreToMoment get() = t("Añadir más a este momento", "Add more to this moment")
    val shareThisSlide get() = t("Compartir solo esta diapositiva", "Share just this slide")
    fun albumEverything(n: Int) = t("Todas las fotos ($n)", "All photos ($n)")
    val albumLong get() = t("Instagram solo admite 20 por publicación", "Instagram takes 20 per post")
    val albumHint get() = t("Toca una foto para cambiarla, o un hueco para llenarlo", "Tap a photo to change it, or a gap to fill it")
    val albumPick get() = t("Elige la foto", "Choose a photo")
    val albumEmpty get() = t("Dejar el hueco vacío", "Leave it empty")
    /** El de la portada de tokimichi.app: va en la barra de los montajes gratis. */
    fun memoryOf(title: String) = t("Un recuerdo de $title", "A memory from $title")
    val slogan get() = t("Revive tus recuerdos más felices", "Relive your happiest memories")
    fun places(n: Int) = if (n == 1) t("1 sitio", "1 place") else t("$n sitios", "$n places")
    val madeWith get() = t("Hecho con Tokimichi", "Made with Tokimichi")
    val done get() = t("Hecho", "Done")
    val yourName get() = t("Tu nombre", "Your name")
    val senderTitle get() = t("Al enviar", "When sending")
    /** Sin copia en Drive (iPhone) no hay cuenta de la que sacar el nombre. */
    fun senderHint(hasAccount: Boolean) = if (hasAccount) t(
        "Sale en lo que mandas: «Marc te manda este momento». Si lo dejas vacío, se usa el de la cuenta con la que has entrado (la de Google de la copia en Drive).",
        "It appears in what you send: “Marc sent you a moment”. Leave it empty to use the name of the account you signed in with (your Google account for Drive).",
    ) else t(
        "Sale en lo que mandas: «Marc te manda este momento». Si lo dejas vacío, el mensaje no lleva nombre.",
        "It appears in what you send: “Marc sent you a moment”. Leave it empty and the message goes without a name.",
    )

    // ——— Galería del móvil ———
    val galleryTitle get() = t("Galería del móvil", "Phone gallery")
    val saveToGallery get() = t("Guardar también en la galería lo que hagas con la cámara", "Also save what you shoot with the camera to the gallery")
    val saveToGalleryHint get() = t(
        "Las fotos y vídeos que hagas desde Tokimichi quedan también en el álbum «Tokimichi» de la galería, con su ubicación, para compartirlos desde cualquier app.",
        "Photos and videos you take in Tokimichi also go to the “Tokimichi” album in your gallery, with their location, so you can share them from any app.",
    )

    // ——— Ubicación del momento ———
    val momentPlace get() = t("Ubicación del momento", "Where it happened")
    val addPlace get() = t("Añadir ubicación", "Add a location")
    val placeHere get() = t("Donde estoy ahora", "Where I am now")
    val placeSearch get() = t("Buscar", "Search")
    val placeField get() = t("Busca un sitio", "Search for a place")
    val placeFieldHint get() = t("Nombre, dirección o enlace de Maps", "Name, address or Maps link")
    val placeSharedHint get() = t(
        "También puedes compartir un sitio desde Google Maps con Tokimichi.",
        "You can also share a place from Google Maps with Tokimichi.",
    )
    val placeLooking get() = t("Buscando el sitio…", "Finding the place…")
    val placeNotFound get() = t(
        "No he encontrado ese sitio. Prueba con otro nombre o con la dirección.",
        "I couldn't find that place. Try another name or the address.",
    )
    val placeHereFailed get() = t("No se ha podido saber dónde estás.", "Couldn't find where you are.")
    val placeArrived get() = t("Ubicación añadida al momento.", "Location added to the moment.")
    val ongoing get() = t("En curso", "Ongoing")
    val newExperience get() = t("Nueva experiencia", "New experience")
    val back get() = t("Atrás", "Back")
    val close get() = t("Cerrar", "Close")
    val addMoment get() = t("Añadir un momento", "Add a moment")
    val finishExperience get() = t("Finalizar", "Finish")
    val finishWhole get() = t("Finalizar la experiencia", "Finish the experience")
    val importLead get() = t("O sube lo que ya tienes en el móvil:", "Or upload what’s already on your phone:")
    val importVisualShort get() = t("Fotos y vídeos", "Photos and videos")
    val importAudioShort get() = t("Audios", "Audio")
    val createMovie get() = t("Crea tu película", "Make your movie")
    val createAlbum get() = t("Crea tu álbum", "Make your album")
    val seeMovie get() = t("Ver tu película", "Watch your movie")
    val seeAlbum get() = t("Ver tu álbum", "See your album")
    val comingSoon get() = t("Esto aún no está disponible.", "This isn’t available yet.")
    val noExperiences get() = t("Aún no has guardado ninguna experiencia. ¿Empezamos?", "You haven’t saved any experiences yet. Shall we start?")
    val kindQuestion get() = t("¿Qué vas a vivir?", "What are you about to live?")
    val whereFrom get() = t("¿Desde dónde sales?", "Where are you setting off from?")
    val goal get() = t("¿Qué te gustaría vivir?", "What are you hoping for?")
    val optional get() = t("Opcional", "Optional")
    val startExperience get() = t("Empezar", "Start")
    val momentQuestion get() = t("¿Qué ha pasado?", "What happened?")
    val momentHint get() = t("Cuéntalo como te salga", "Tell it however it comes out")
    val takePhoto get() = t("Foto", "Photo")
    val recordVideo get() = t("Vídeo", "Video")
    val recordVoice get() = t("Voz", "Voice")
    val fromGallery get() = t("Galería", "Gallery")
    fun copying(n: Int) = if (n == 1) t("Copiando 1 foto o vídeo…", "Copying 1 photo or video…")
        else t("Copiando $n fotos y vídeos…", "Copying $n photos and videos…")
    val importVisual get() = t("Subir fotos y vídeos", "Upload photos and videos")
    val importAudio get() = t("Subir audios", "Upload audio")
    fun importing(done: Int, total: Int) = t("Copiando $done de $total…", "Copying $done of $total…")
    fun imported(added: Int, failed: Int, undated: Int): String = buildString {
        when {
            added == 1 -> append(t("1 archivo añadido en su día.", "1 file added to its day."))
            added > 1 -> append(t("$added archivos añadidos, cada uno en su día.", "$added files added, each to its own day."))
        }
        if (undated == 1) append(t(" Uno no tenía fecha y ha quedado en hoy.", " One had no date, so it went to today."))
        if (undated > 1) append(t(" $undated no tenían fecha y han quedado en hoy.", " $undated had no date, so they went to today."))
        if (failed == 1) append(t(" Uno no se ha podido copiar.", " One couldn’t be copied."))
        if (failed > 1) append(t(" $failed no se han podido copiar.", " $failed couldn’t be copied."))
    }.trim()
    val recording get() = t("Grabando tu voz", "Recording your voice")
    val recordingPaused get() = t("Grabación en pausa", "Recording paused")
    val pause get() = t("Pausar", "Pause")
    val resume get() = t("Seguir grabando", "Keep recording")
    val finishRecording get() = t("Terminar y guardar", "Finish and save")
    val discard get() = t("Descartar", "Discard")
    val voiceNote get() = t("Reproducir tu voz", "Play your voice")
    val videoNote get() = t("Reproducir tu vídeo", "Play your video")
    val photoLabel get() = t("Foto", "Photo")
    val needMicrophone get() = t("Para grabar tu voz, permite el micrófono en los ajustes.", "To record your voice, allow the microphone in Settings.")
    val remove get() = t("Quitar", "Remove")
    val checkInsTitle get() = t("¿Cuántas veces al día te preguntamos?", "How many times a day should we ask?")
    val none get() = t("Ninguna", "None")
    val from get() = t("Desde las", "From")
    val until get() = t("hasta las", "until")
    val backup get() = t("Guardar una copia", "Save a copy")
    val backupDone get() = t("Copia guardada.", "Copy saved.")
    val backupFailed get() = t("No se pudo guardar la copia.", "Couldn’t save the copy.")
    val backupTitle get() = t("Copia en un archivo", "Copy to a file")
    val backupHint get() = t(
        "Guarda todas tus experiencias, con sus fotos, vídeos y audios, en un archivo que puedes llevarte a donde quieras.",
        "Saves all your experiences, with their photos, videos and audio, in a file you can keep wherever you like.",
    )
    val backupFileName get() = t("tokimichi-copia.zip", "tokimichi-backup.zip")
    val helpTitle get() = t("Si algo falla", "If something goes wrong")
    val sendLog get() = t("Enviar registro", "Send log")
    val sendLogHint get() = t(
        "Manda lo que ha pasado en la app para que se pueda arreglar: qué se hizo y qué falló. No lleva tus textos, fotos ni audios.",
        "Send what happened in the app so it can be fixed: what was done and what failed. It doesn’t include your texts, photos or audio.",
    )
    val logSubject get() = t("Registro de Tokimichi", "Tokimichi log")
    val crashTitle get() = t("Tokimichi se cerró de golpe", "Tokimichi closed unexpectedly")
    val crashBody get() = t(
        "La última vez la app se cerró sin querer. ¿Mandas el informe para que se pueda arreglar? Solo lleva lo que pasó en la app, no tus textos ni tus fotos.",
        "Last time the app closed by mistake. Will you send the report so it can be fixed? It only has what happened in the app, not your texts or photos.",
    )
    val crashSend get() = t("Enviar", "Send")
    val crashLater get() = t("Ahora no", "Not now")
    val driveTitle get() = t("Copia en Google Drive", "Google Drive backup")
    val driveOffHint get() = t(
        "Inicia sesión con Google y Tokimichi guardará cada día una copia de todo, fotos, vídeos y audios incluidos, en una carpeta «Tokimichi» de tu Google Drive. Las fotos van en WebP para que ocupe poco. Tokimichi solo puede ver los archivos que crea ella, nunca el resto de tu Drive.",
        "Sign in with Google and Tokimichi will save a copy of everything each day, photos, videos and audio included, to a “Tokimichi” folder in your Google Drive. Photos are stored as WebP so it takes little space. Tokimichi can only see the files it creates, never the rest of your Drive.",
    )
    val driveSignIn get() = t("Iniciar sesión con Google", "Sign in with Google")
    val driveConnecting get() = t("Conectando con Google…", "Connecting to Google…")
    val driveSignInFailed get() = t("No se pudo iniciar sesión con Google. Inténtalo de nuevo.", "Couldn’t sign in with Google. Please try again.")
    val driveNeedsSignIn get() = t("Google pide que vuelvas a iniciar sesión para seguir copiando.", "Google needs you to sign in again to keep backing up.")
    val driveCopyNow get() = t("Copiar ahora", "Back up now")
    val driveDisable get() = t("Cerrar sesión", "Sign out")
    fun driveOn(account: String) = t("Copiando en el Drive de $account.", "Backing up to $account’s Drive.")
    val driveCopying get() = t("Copiando…", "Backing up…")
    fun driveCopyingProgress(done: Int, total: Int) = t("Copiando… $done de $total archivos", "Backing up… $done of $total files")
    val driveNever get() = t("Aún no se ha hecho ninguna copia.", "No backup yet.")
    fun driveLast(whenText: String, files: String) = t("Última copia: $whenText · $files", "Last backup: $whenText · $files")
    fun files(n: Int) = if (n == 1) t("1 archivo", "1 file") else t("$n archivos", "$n files")
    val driveWriteFailed get() = t("La última copia no se pudo terminar. Se volverá a intentar cuando haya conexión.", "The last backup couldn’t finish. It will try again when there’s a connection.")
    val driveOffNote get() = t("Al cerrar sesión, lo copiado se queda en tu Drive.", "Signing out leaves the backup in your Drive.")
    fun checkForUpdates(version: String) = t("Buscar actualizaciones (v$version)", "Check for updates (v$version)")
    val checkingUpdates get() = t("Buscando…", "Checking…")
    val upToDate get() = t("Tienes la última versión.", "You have the latest version.")
    fun updateAvailable(version: String) = t("Tokimichi $version ya está aquí", "Tokimichi $version is here")
    val updateNow get() = t("Actualizar", "Update")
    fun updateDownloading(percent: Int) = t("Descargando… $percent %", "Downloading… $percent%")
    val updateVerifying get() = t("Comprobando el archivo…", "Checking the file…")
    val updatePermission get() = t("Deja que Tokimichi instale apps y vuelve aquí.", "Let Tokimichi install apps, then come back here.")
    val updateInstalling get() = t("Instalando. Tokimichi se reiniciará.", "Installing. Tokimichi will restart.")
    val updateNoConnection get() = t("Sin conexión.", "No connection.")
    val updateNoInfo get() = t("No se pudo leer la información de la versión.", "Couldn’t read the version info.")
    val updateNoDownload get() = t("No se pudo descargar la actualización.", "Couldn’t download the update.")
    val updateBadFile get() = t("El archivo descargado no era válido y se ha borrado.", "The downloaded file wasn’t valid, so it was deleted.")
    val updateNoInstall get() = t("No se pudo instalar.", "Couldn’t install.")
    val settings get() = t("Ajustes", "Settings")
    val updatesTitle get() = t("Actualizaciones", "Updates")
    val updatesManual get() = t("Esta versión no se actualiza sola.", "This version doesn’t update itself.")
    // Los grupos de Ajustes.
    val appearanceTitle get() = t("Apariencia", "Appearance")
    val mediaTitle get() = t("Fotos, vídeos y voz", "Photos, videos and voice")
    val backupsTitle get() = t("Copias de seguridad", "Backups")
    val aboutTitle get() = t("La app", "The app")
    val appearanceHint get() = t(
        "Automático sigue el modo claro u oscuro y el idioma del teléfono.",
        "Automatic follows your phone’s light or dark mode and its language.",
    )
    val themeTitle get() = t("Tema", "Theme")
    val themeSystem get() = t("Automático", "Automatic")
    val themeLight get() = t("Claro", "Light")
    val themeDark get() = t("Oscuro", "Dark")
    val themeHint get() = t("Automático sigue el modo claro u oscuro del teléfono.", "Automatic follows your phone’s light or dark mode.")
    val languageTitle get() = t("Idioma", "Language")
    val languageHint get() = t("Automático usa el idioma del teléfono.", "Automatic uses your phone’s language.")
    val edit get() = t("Editar", "Edit")
    val editMoment get() = t("Editar el momento", "Edit moment")
    val deleteMoment get() = t("Borrar este momento", "Delete this moment")
    val confirmDelete get() = t("¿Borrar este momento?", "Delete this moment?")
    val confirmDeleteBody get() = t("Se borrarán también sus fotos, vídeos y audios. No se puede deshacer.", "Its photos, videos and audio will be deleted too. This can’t be undone.")
    val delete get() = t("Borrar", "Delete")
    val cancel get() = t("Cancelar", "Cancel")
    fun experienceOptions(title: String) = t("Opciones de $title", "Options for $title")
    val editExperience get() = t("Editar la experiencia", "Edit experience")
    val startsOn get() = t("Empieza el", "Starts on")
    val endsOn get() = t("Termina el", "Ends on")
    val previousDay get() = t("Un día antes", "One day earlier")
    val nextDay get() = t("Un día después", "One day later")
    val daysWithMoments get() = t("Los días que ya tienen momentos se quedan dentro.", "Days that already have moments stay in.")
    fun confirmDeleteExperience(title: String) = t("¿Borrar «$title»?", "Delete “$title”?")
    val confirmDeleteExperienceBody get() = t(
        "Se borrarán todos sus momentos, con sus fotos, vídeos y audios. No se puede deshacer.",
        "All its moments will be deleted, with their photos, videos and audio. This can’t be undone.",
    )
    val experienceDeleted get() = t("Experiencia borrada.", "Experience deleted.")
    val time get() = t("Hora", "Time")
    val addToDay get() = t("Añadir a este día", "Add to this day")
    val addMore get() = t("Añadir algo más", "Add something else")
    val finishDay get() = t("Finalizar día", "Finish day")
    val dayFinished get() = t("Día terminado", "Day finished")
    val reopenToday get() = t("Reabrir hoy", "Reopen today")
    val dayFinishedMessage get() = t("Día guardado. Hoy no te preguntamos más.", "Day saved. No more questions today.")
    val startQuestion get() = t("¿Cuándo empieza?", "When does it start?")
    val endQuestion get() = t("¿Cuándo termina?", "When does it end?")
    val setEndDate get() = t("Poner fecha", "Set a date")
    val getReady get() = t("Dejarla preparada", "Get it ready")
    val untilFinished get() = t("Hasta que lo finalice", "Until I finish it")
    val checkInsSummaryNone get() = t("Avisos: ninguno", "Reminders: none")
    val checkInsTitleOnce get() = t("¿Cuántas veces te preguntamos?", "How many times should we ask?")
    fun checkInsSummary(n: Int, singleDay: Boolean) =
        if (singleDay) t("Avisos: $n", "Reminders: $n") else t("Avisos: $n al día", "Reminders: $n a day")
    val video get() = t("Vídeo", "Video")
    val playVideo get() = t("Reproducir el vídeo", "Play the video")
    fun position(index: Int, total: Int) = t("$index de $total", "$index of $total")
    val openMap get() = t("Ver en el mapa", "Show on the map")
    val sharePlace get() = t("Compartir", "Share")
    val noPlace get() = t("Sin ubicación guardada.", "No location saved.")
    val voicePlace get() = t("Dónde se grabó", "Where it was recorded")
    val placeTitle get() = t("Ubicación", "Location")
    val capturePlace get() = t("Guardar dónde haces cada foto, vídeo y nota de voz", "Save where you take each photo, video and voice note")
    val galleryNoPlace get() = t(
        "Android no da la ubicación de las fotos y vídeos de la galería.",
        "Android doesn’t share where gallery photos and videos were taken.",
    )
    fun capturePlaceHint(galleryKeepsPlace: Boolean) = t(
        "Para volver, o para explicar a alguien cómo llegar. " +
            "Si el móvil no te pregunta, dale permiso de ubicación a Tokimichi en sus ajustes" +
            (if (galleryKeepsPlace) "; las fotos de la galería ya traen la suya si el móvil la guardó." else "."),
        "To go back, or to tell someone how to get there. " +
            "If your phone doesn’t ask, allow location for Tokimichi in its settings" +
            (if (galleryKeepsPlace) "; gallery photos bring their own if the phone saved it." else "."),
    )
    val north get() = t("N", "N")
    val south get() = t("S", "S")
    val east get() = t("E", "E")
    val west get() = t("O", "W")
    val decimalSeparator get() = t(",", ".")
    val save get() = t("Guardar", "Save")
    val noMoments get() = t("Aún no hay nada guardado.", "Nothing saved yet.")
    val today get() = t("Hoy", "Today")
    val yesterday get() = t("Ayer", "Yesterday")
    val confirmFinish get() = t("¿Finalizar esta experiencia?", "Finish this experience?")
    val confirmFinishBody get() = t("Podrás seguir viendo todo lo que has guardado.", "You’ll still be able to see everything you’ve saved.")
    val keepGoing get() = t("Seguir", "Keep going")

    /** Las preguntas de los avisos: de mañana, de tarde y de noche. */
    val prompts get() = if (english) listOf(
        "What would you like to do today?",
        "What’s been the best moment so far?",
        "How are you feeling today?",
    ) else listOf(
        "¿Qué te gustaría vivir hoy?",
        "¿Cuál ha sido el mejor momento hasta ahora?",
        "¿Cómo te sientes hoy?",
    )
    val notificationChannel get() = t("Preguntas de tus experiencias", "Questions about your experiences")
    val notificationTell get() = t("Contar", "Tell it")
    val notificationNotToday get() = t("Hoy no", "Not today")

    fun day(n: Int) = t("Día $n", "Day $n")
    fun date(date: LocalDate) =
        if (english) "${months[date.monthNumber - 1]} ${date.dayOfMonth}"
        else "${date.dayOfMonth} de ${months[date.monthNumber - 1].lowercase()}"
    fun dateWithYear(date: LocalDate) = if (english) "${date(date)}, ${date.year}" else "${date(date)} de ${date.year}"
    private fun anyDate(date: LocalDate, today: LocalDate) = if (date.year == today.year) date(date) else dateWithYear(date)
    /** «Hoy, 11 de noviembre», «Mañana, …», «Ayer, …» o solo la fecha. */
    fun relativeDate(date: LocalDate, today: LocalDate): String {
        val near = when (date.toEpochDays() - today.toEpochDays()) {
            0 -> t("Hoy", "Today")
            1 -> t("Mañana", "Tomorrow")
            -1 -> t("Ayer", "Yesterday")
            else -> null
        }
        return if (near == null) anyDate(date, today) else "$near, ${anyDate(date, today)}"
    }
    /** Lo que dice una experiencia que aún no ha empezado. */
    fun startsOnDay(date: LocalDate, today: LocalDate) =
        if (date.toEpochDays() - today.toEpochDays() == 1) t("Empieza mañana", "Starts tomorrow")
        else t("Empieza el ${anyDate(date, today)}", "Starts on ${anyDate(date, today)}")
    fun moments(n: Int) = if (n == 1) t("1 momento", "1 moment") else t("$n momentos", "$n moments")
    fun days(n: Int) = if (n == 1) t("1 día", "1 day") else t("$n días", "$n days")

    fun kind(kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP -> t("Viaje", "Trip")
        ExperienceKind.EXCURSION -> t("Excursión", "Day trip")
        ExperienceKind.GETAWAY -> t("Escapada", "Getaway")
        ExperienceKind.BIRTHDAY -> t("Cumpleaños", "Birthday")
        ExperienceKind.PARTY -> t("Fiesta", "Party")
        ExperienceKind.MEETUP -> t("Quedada", "Get-together")
        ExperienceKind.FAMILY -> t("En familia", "Family")
        ExperienceKind.OTHER -> t("Otra cosa", "Something else")
    }

    /** El título de cada grupo en «Tus experiencias». */
    val all get() = t("Todas", "All")
    val whenTitle get() = t("Cuándo", "When")
    val add get() = t("Añadir", "Add")
    val placeShort get() = t("Ubicación", "Location")
    val removePlace get() = t("Quitar la ubicación", "Remove the location")
    val uploadFromPhone get() = t("Subir desde el móvil", "Upload from your phone")
    /** «Hoy llevas 3 momentos. La próxima pregunta llega sobre las 20:00.», con el número en negrita. */
    fun todaySummary(count: Int, nextAt: String?) = buildAnnotatedString {
        if (count == 0) {
            append(t("Hoy aún no has guardado nada.", "Nothing saved today yet."))
        } else {
            append(t("Hoy llevas ", "Today you have "))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(moments(count)) }
            append(".")
        }
        if (nextAt != null) append(t(" La próxima pregunta llega sobre las $nextAt.", " The next question comes around $nextAt."))
    }
    /** «Viaje, octubre»: en español el mes va en minúscula detrás de una coma. */
    fun kindAndMonth(kind: ExperienceKind, month: String) = t("${kind(kind)}, ${month.lowercase()}", "${kind(kind)}, $month")

    fun kindGroup(kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP -> t("Viajes", "Trips")
        ExperienceKind.EXCURSION -> t("Excursiones", "Day trips")
        ExperienceKind.GETAWAY -> t("Escapadas", "Getaways")
        ExperienceKind.BIRTHDAY -> t("Cumpleaños", "Birthdays")
        ExperienceKind.PARTY -> t("Fiestas", "Parties")
        ExperienceKind.MEETUP -> t("Quedadas", "Get-togethers")
        ExperienceKind.FAMILY -> t("Momentos en familia", "Family moments")
        ExperienceKind.OTHER -> t("Otras cosas", "Other things")
    }

    fun titleLabel(kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP, ExperienceKind.EXCURSION -> t("¿A dónde vas?", "Where are you going?")
        ExperienceKind.GETAWAY -> t("¿A dónde te escapas?", "Where are you escaping to?")
        ExperienceKind.BIRTHDAY -> t("¿De quién es el cumpleaños?", "Whose birthday is it?")
        ExperienceKind.PARTY -> t("¿Qué se celebra?", "What are you celebrating?")
        ExperienceKind.MEETUP -> t("¿Con quién quedas?", "Who are you meeting?")
        ExperienceKind.FAMILY -> t("¿Qué vais a hacer?", "What’s the family plan?")
        ExperienceKind.OTHER -> t("¿Cómo lo llamamos?", "What shall we call it?")
    }

    fun titleHint(kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP -> t("Japón, Madrid, Nueva York…", "Japan, Madrid, New York…")
        ExperienceKind.EXCURSION -> t("La montaña, una cala, un pueblo…", "The mountains, a beach, a village…")
        ExperienceKind.GETAWAY -> t("Un fin de semana en Lisboa…", "A weekend in Lisbon…")
        ExperienceKind.BIRTHDAY -> t("El mío, el de Ana…", "Mine, Ana’s…")
        ExperienceKind.PARTY -> t("Nochevieja, una boda, San Juan…", "New Year’s Eve, a wedding…")
        ExperienceKind.MEETUP -> t("Los amigos de siempre…", "My oldest friends…")
        ExperienceKind.FAMILY -> t("La comida del domingo, Navidad con los abuelos…", "Sunday lunch, Christmas at Grandma’s…")
        ExperienceKind.OTHER -> t("Mi primer concierto…", "My first concert…")
    }

    fun dayOf(n: Int, kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP -> t("Día $n de tu viaje", "Day $n of your trip")
        ExperienceKind.GETAWAY -> t("Día $n de tu escapada", "Day $n of your getaway")
        else -> day(n)
    }
    fun finishedSummary(month: String, days: Int, moments: Int) =
        "$month, ${days(days)}, ${moments(moments)}"

    val months get() = if (english) listOf(
        "January", "February", "March", "April", "May", "June", "July",
        "August", "September", "October", "November", "December",
    ) else listOf(
        "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio",
        "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
    )
}

/** Qué día es ahora. Calcularlo cuando se usa: la app puede pasar la noche abierta. */
fun currentDay(now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): LocalDate =
    PlaceTime.at(now, zone).local.date

/** El final del día de hoy: la fecha prevista de un evento de «solo hoy». */
fun endOfDay(now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): Instant =
    currentDay(now, zone).atTime(23, 59).toInstant(zone)

private fun Experience.dateOf(instant: Instant): LocalDate =
    instant.toLocalDateTime(TimeZone.of(startedTimeZone)).date

fun Experience.startDate(): LocalDate = dateOf(startedAt)

/** El último día, si ya ha terminado. */
fun Experience.endDate(): LocalDate? = completedAt?.let { dateOf(it) }

/** El último día previsto: un evento de «solo hoy» deja de avisar pasado ese día. Sin él, hasta que se finalice. */
fun Experience.plannedLastDay(): LocalDate? = plannedEndAt?.let { dateOf(it) }

/** En qué día de la experiencia cae una fecha: el primero es el 1. */
fun Experience.dayNumber(date: LocalDate): Int = date.toEpochDays() - startDate().toEpochDays() + 1

/** Días que lleva, o que duró, la experiencia. */
fun Experience.durationDays(now: Instant = Clock.System.now()): Int {
    val end = completedAt ?: now
    return (dateOf(end).toEpochDays() - startDate().toEpochDays() + 1).coerceAtLeast(1)
}

/** Preparada para otro día: aún no ha llegado su primer día. */
fun Experience.notStartedYet(today: LocalDate = currentDay()): Boolean =
    status == ExperienceStatus.IN_PROGRESS && startDate() > today

/** Lo que dura un rato se presenta por lo que es; lo de varios días, por el día en el que vas. */
fun Experience.progress(today: LocalDate = currentDay()): String = when {
    notStartedYet(today) -> T.startsOnDay(startDate(), today)
    kind.continuous -> T.kind(kind)
    else -> T.dayOf(durationDays(), kind)
}

/** Lo mismo, más corto, para la tarjeta de inicio. */
fun Experience.shortProgress(today: LocalDate = currentDay()): String = when {
    notStartedYet(today) -> T.startsOnDay(startDate(), today)
    // El tipo ya lo dice el título del grupo («Cumpleaños»…): aquí, solo que sigue en marcha.
    kind.continuous -> T.ongoing
    else -> T.day(durationDays())
}

fun Experience.startMonth(): String = T.months[startDate().monthNumber - 1]

data class ExperienceDay(val date: LocalDate, val moments: List<Moment>)

/**
 * Agrupa por la fecha que marcaba el reloj donde estabas, del día más reciente al más antiguo.
 * Dentro de cada día, en orden de reloj: la línea de tiempo baja de la mañana a la noche.
 * Un evento es un solo bloque, dure lo que dure: no respeta el horario de 24 horas.
 */
fun groupByDay(moments: List<Moment>, kind: ExperienceKind = ExperienceKind.TRIP): List<ExperienceDay> {
    val sorted = moments.sortedBy { it.time.instant }
    if (kind.continuous) {
        return if (sorted.isEmpty()) emptyList() else listOf(ExperienceDay(sorted.first().time.local.date, sorted))
    }
    return sorted.groupBy { it.time.local.date }
        .map { (date, list) -> ExperienceDay(date, list) }
        .sortedByDescending { it.date }
}

fun Experience.dayLabel(date: LocalDate, today: LocalDate): String = when {
    kind.continuous -> if (date == today) T.today else T.date(date)
    status == ExperienceStatus.COMPLETED -> T.day(dayNumber(date))
    date == today -> T.today
    date.toEpochDays() == today.toEpochDays() - 1 -> T.yesterday
    else -> T.day(dayNumber(date))
}

fun PlaceTime.clock(): String {
    val t = local.time
    return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}
