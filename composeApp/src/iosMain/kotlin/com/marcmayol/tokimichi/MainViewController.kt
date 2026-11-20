package com.marcmayol.tokimichi

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.window.ComposeUIViewController
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.marcmayol.tokimichi.db.TokimichiDb
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationSignificantTimeChangeNotification
import platform.UIKit.UIViewController

/** Una sola base de datos y una sola plataforma para toda la app. */
private object Graph {
    val repository: Repository by lazy {
        val driver = NativeSqliteDriver(
            schema = TokimichiDb.Schema,
            name = "tokimichi.db",
            onConfiguration = { it.copy(extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true)) },
        )
        Repository(TokimichiDb(driver), IosMedia)
    }
    val platform: IosPlatform by lazy { IosPlatform(repository) }
}

/** Lo llama la app de Swift al arrancar, antes de pintar nada. */
@OptIn(kotlin.experimental.ExperimentalNativeApi::class)
fun startTokimichi() {
    AppLog.init(IosMedia.root.substringBeforeLast('/'))
    // Un error sin capturar cierra la app: antes queda apuntado para ofrecer el informe al volver.
    setUnhandledExceptionHook { error -> AppLog.crash(error) }
    AppLog.i("app", "Arranca ${IosPlatform.reportHeader()}")
    IosCheckIns.install()
    val repo = Graph.repository
    // Lo que una subida dejó a medias al cerrarse la app no tiene fila: es un huérfano.
    if (!IosImport.running) repo.sweepOrphans()
    Graph.platform.rescheduleCheckIns()
    val center = NSNotificationCenter.defaultCenter
    // Al cambiar de país o de hora, «las 21:00» es otro instante: hay que recalcular.
    center.addObserverForName(UIApplicationSignificantTimeChangeNotification, null, NSOperationQueue.mainQueue) { _ ->
        Graph.platform.rescheduleCheckIns()
    }
    // Si sales de la app, el audio no sigue sonando.
    center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, NSOperationQueue.mainQueue) { _ ->
        Graph.platform.stopPlayback()
    }
}

fun MainViewController(): UIViewController {
    val platform = Graph.platform
    // Las miniaturas de los vídeos: Coil en iOS no las saca solo.
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context).components { add(IosVideoFrameDecoder.Factory()) }.build()
    }
    val controller = ComposeUIViewController {
        // Para pruebas desde la terminal: SIMCTL_CHILD_TOKIMICHI_PANTALLA=settings abre esa pantalla encima de inicio.
        val start = NSProcessInfo.processInfo.environment["TOKIMICHI_PANTALLA"] as? String
        val state = rememberAppState(listOfNotNull("home", start))
        LaunchedEffect(Unit) { platform.applyInterfaceStyle() }
        val route = IosCheckIns.pendingRoute
        LaunchedEffect(route) {
            route?.let {
                state.openOver("experience|${it.split("|")[1]}", it)
                IosCheckIns.pendingRoute = null
            }
        }
        // Los textos no son estado de Compose: al cambiar de idioma se vuelve a pintar todo.
        key(platform.language) {
            App(state, Graph.repository, platform)
        }
    }
    platform.controller = controller
    return controller
}
