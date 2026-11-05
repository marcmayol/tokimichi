package com.marcmayol.tokimichi

import android.app.Application
import com.marcm.actualizador.Actualizador
import com.marcm.actualizador.ActualizadorConfig
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.marcmayol.tokimichi.db.TokimichiDb
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import java.util.concurrent.TimeUnit

/** Una sola base de datos para la app y para los avisos. */
object Graph {
    @Volatile private var repo: Repository? = null
    @Volatile private var media: AndroidMediaStore? = null

    @Volatile private var updater: Actualizador? = null

    /** Fuera de Play Store: consulta un manifiesto estático y compara por versionCode. */
    fun updater(context: Context): Actualizador = synchronized(this) {
        updater ?: Actualizador(
            context.applicationContext as Application,
            ActualizadorConfig(UPDATES_URL, BuildConfig.VERSION_CODE),
        ).also { updater = it }
    }

    private const val UPDATES_URL = "https://marcmayol.com/tokimichi-releases/updates.json"

    fun media(context: Context): AndroidMediaStore = synchronized(this) {
        media ?: AndroidMediaStore(context.applicationContext).also { media = it }
    }

    fun repository(context: Context): Repository = synchronized(this) {
        repo ?: run {
            val driver = AndroidSqliteDriver(
                TokimichiDb.Schema, context.applicationContext, "tokimichi.db",
                callback = object : AndroidSqliteDriver.Callback(TokimichiDb.Schema) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }
                },
            )
            Repository(TokimichiDb(driver), media(context)).also { repo = it }
        }
    }
}

/** El idioma de la app: el del sistema o el elegido para Tokimichi en los ajustes de Android. */
fun useAppLanguage(context: Context) {
    T.useLanguage(context.resources.configuration.locales[0].language)
}

object CheckInScheduler {
    private const val WORK = "siguiente_aviso"
    const val CHANNEL = "avisos"
    const val NOTIFICATION_ID = 1
    const val EXTRA_EXPERIENCE = "experience"
    const val EXTRA_PROMPT = "prompt"

    /** WorkManager sobrevive a los reinicios y no necesita el permiso de alarmas exactas. */
    fun reschedule(context: Context) {
        val manager = WorkManager.getInstance(context)
        val now = Clock.System.now()
        val next = Graph.repository(context).nextCheckIn(now, TimeZone.currentSystemDefault())
        if (next == null) {
            manager.cancelUniqueWork(WORK)
            return
        }
        val request = OneTimeWorkRequestBuilder<CheckInWorker>()
            .setInitialDelay((next.at - now).inWholeSeconds.coerceAtLeast(1), TimeUnit.SECONDS)
            .setInputData(workDataOf(EXTRA_EXPERIENCE to next.experienceId, EXTRA_PROMPT to next.prompt))
            .build()
        manager.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    fun createChannel(context: Context) {
        useAppLanguage(context)
        val channel = NotificationChannel(CHANNEL, T.notificationChannel, NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun show(context: Context, experienceId: String, prompt: Int) {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        createChannel(context)
        val experience = Graph.repository(context).experience(experienceId) ?: return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_EXPERIENCE, experienceId)
                putExtra(EXTRA_PROMPT, prompt)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notToday = PendingIntent.getBroadcast(
            context, 1, Intent(context, DismissReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(experience.title)
            .setContentText(CHECK_IN_PROMPTS.getOrElse(prompt) { CHECK_IN_PROMPTS.last() })
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, T.notificationTell, open)
            .addAction(0, T.notificationNotToday, notToday)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}

class CheckInWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val experienceId = inputData.getString(CheckInScheduler.EXTRA_EXPERIENCE)
        val prompt = inputData.getInt(CheckInScheduler.EXTRA_PROMPT, CHECK_IN_PROMPTS.lastIndex)
        // Se comprueba otra vez: la experiencia pudo terminar después de programar este aviso.
        val repo = Graph.repository(applicationContext)
        if (experienceId != null && repo.experience(experienceId)?.status == ExperienceStatus.IN_PROGRESS && repo.checkIn(experienceId)?.enabled == true) {
            CheckInScheduler.show(applicationContext, experienceId, prompt)
        }
        CheckInScheduler.reschedule(applicationContext)
        return Result.success()
    }
}

/** «Hoy no»: quita el aviso y ya está. Sin rachas ni reproches. */
class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NotificationManagerCompat.from(context).cancel(CheckInScheduler.NOTIFICATION_ID)
    }
}

/** Al cambiar de país o de hora, «las 21:00» es otro instante: hay que recalcular. */
class TimeChangedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        CheckInScheduler.reschedule(context)
    }
}
