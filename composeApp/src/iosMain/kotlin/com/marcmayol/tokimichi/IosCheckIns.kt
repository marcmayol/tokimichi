package com.marcmayol.tokimichi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionForeground
import platform.UserNotifications.UNNotificationActionOptions
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationCategoryOptionNone
import platform.UserNotifications.UNNotificationDefaultActionIdentifier
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/**
 * Los avisos en iOS. Aquí la app no puede despertarse a la hora del aviso para mirar si sigue tocando,
 * así que se dejan programados los siguientes (hasta [MAX_PENDING]) y se rehacen cada vez que cambia algo
 * o se abre la app.
 */
object IosCheckIns {
    private const val CATEGORY = "checkin"
    private const val ACTION_TELL = "tell"
    private const val ACTION_NOT_TODAY = "not_today"
    private const val KEY_EXPERIENCE = "experience"
    private const val KEY_PROMPT = "prompt"
    private const val MAX_PENDING = 30

    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    /** Ruta que hay que abrir porque se ha tocado un aviso. La recoge la pantalla principal. */
    var pendingRoute by mutableStateOf<String?>(null)

    private val delegate = object : NSObject(), UNUserNotificationCenterDelegateProtocol {
        // Con la app abierta también se enseña: si no, el aviso se perdería sin que nadie lo viera.
        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            willPresentNotification: UNNotification,
            withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
        ) {
            withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound)
        }

        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            didReceiveNotificationResponse: UNNotificationResponse,
            withCompletionHandler: () -> Unit,
        ) {
            val action = didReceiveNotificationResponse.actionIdentifier
            if (action == ACTION_TELL || action == UNNotificationDefaultActionIdentifier) {
                val info = didReceiveNotificationResponse.notification.request.content.userInfo
                val experience = info[KEY_EXPERIENCE] as? String
                val prompt = (info[KEY_PROMPT] as? Number)?.toInt() ?: CHECK_IN_PROMPTS.lastIndex
                if (experience != null) pendingRoute = "moment|$experience|$prompt"
            }
            withCompletionHandler()
        }
    }

    /** Antes de que termine de arrancar la app: si se abrió tocando un aviso, iOS lo entrega en ese momento. */
    fun install() {
        center.delegate = delegate
        registerCategory()
    }

    private fun registerCategory() {
        val tell = UNNotificationAction.actionWithIdentifier(ACTION_TELL, T.notificationTell, UNNotificationActionOptionForeground)
        val notToday = UNNotificationAction.actionWithIdentifier(ACTION_NOT_TODAY, T.notificationNotToday, 0uL)
        val category = UNNotificationCategory.categoryWithIdentifier(
            CATEGORY, listOf(tell, notToday), emptyList<String>(), UNNotificationCategoryOptionNone,
        )
        center.setNotificationCategories(setOf(category))
    }

    fun requestPermission() {
        center.requestAuthorizationWithOptions(
            UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
        ) { _, _ -> }
    }

    fun reschedule(repo: Repository) {
        // Los textos de los botones van en el idioma de la app, que puede haber cambiado.
        registerCategory()
        center.removeAllPendingNotificationRequests()
        val zone = TimeZone.currentSystemDefault()
        val now = Clock.System.now()
        var from = now
        var scheduled = 0
        run {
            repeat(MAX_PENDING) { index ->
                val next = repo.nextCheckIn(from, zone) ?: return@run
                val experience = repo.experience(next.experienceId) ?: return@run
                val content = UNMutableNotificationContent().apply {
                    setTitle(experience.title)
                    setBody(CHECK_IN_PROMPTS.getOrElse(next.prompt) { CHECK_IN_PROMPTS.last() })
                    setSound(UNNotificationSound.defaultSound)
                    setCategoryIdentifier(CATEGORY)
                    setUserInfo(mapOf(KEY_EXPERIENCE to next.experienceId, KEY_PROMPT to next.prompt))
                    // Agrupados: en la pantalla de bloqueo salen juntos, no como una lista de avisos sueltos.
                    setThreadIdentifier(CATEGORY)
                }
                val seconds = (next.at - now).inWholeSeconds.coerceAtLeast(1).toDouble()
                val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds, false)
                center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier("aviso-$index", content, trigger), null)
                from = next.at
                scheduled++
            }
        }
        AppLog.i("avisos", "Avisos programados: $scheduled")
    }
}
