package com.polylingy.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DefaultWindowExceptionHandlerFactory
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.polylingy.client.CourseArchive
import com.polylingy.client.DbBackup
import com.polylingy.client.DesktopStorage
import com.polylingy.client.FileImageStore
import com.polylingy.client.GoogleBrowserSignIn
import com.polylingy.client.GoogleOAuthConfig
import com.polylingy.client.HttpAccountApi
import com.polylingy.client.HttpCatalogApi
import com.polylingy.client.HttpSyncServer
import com.polylingy.client.HttpImageFetcher
import io.github.oshai.kotlinlogging.KotlinLogging
import org.jetbrains.skia.Image

private val AppIcon = BitmapPainter(
    Image.makeFromEncoded(requireNotNull(Thread.currentThread().contextClassLoader.getResource("polylingy.png")).readBytes())
        .toComposeImageBitmap(),
)

/** Decodes PNG, JPEG, GIF, WebP and the rest that Skia knows. */
val SkiaImageDecoder = ImageDecoder { Image.makeFromEncoded(it).toComposeImageBitmap() }

/** The smallest window, in the same units as dp at 100 % scale. */
private const val MIN_WIDTH = 900
private const val MIN_HEIGHT = 640

/** The server the installed app talks to (docs/vm-deploy.md). */
private const val PUBLIC_SERVER = "https://polylingy.com"

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun main() {
    val dataDir = DesktopStorage.defaultDataDir()
    // Read by logback.xml; must be set before the first logger is created.
    System.setProperty("polylingy.logs", dataDir.resolve("logs").toString())
    val log = KotlinLogging.logger {}
    log.info { "Polylingy $APP_VERSION_LABEL starting, data in $dataDir" }
    Thread.setDefaultUncaughtExceptionHandler { thread, e ->
        if (isSelectionSortFailure(e)) {
            log.warn(e) { "Selection sort failed (a known fault of Compose), ignored" }
            return@setDefaultUncaughtExceptionHandler
        }
        log.error(e) { "Uncaught exception in thread ${thread.name}" }
        ErrorReport.report(e) // the window tells the user; the details are in the log
    }

    DbBackup.run(dataDir, mirror = DesktopStorage.backupMirror()) // before the database is opened and migrated
    // Without a database there is nothing to show a dialog in: say so in a plain system dialog and point at the backups.
    val storage = try {
        DesktopStorage.open(dataDir)
    } catch (e: Throwable) {
        log.error(e) { "The database in $dataDir couldn't be opened" }
        javax.swing.JOptionPane.showMessageDialog(
            null,
            "Polylingy can't open its data in\n$dataDir\n\n${e.message?.lineSequence()?.firstOrNull()?.take(200).orEmpty()}\n\n" +
                "Nothing was changed. Copies of the database are in the \"backups\" folder there: close this, copy the newest one over polylingy.db and start again.\n" +
                "The details are in logs\\polylingy.log.",
            "Polylingy",
            javax.swing.JOptionPane.ERROR_MESSAGE,
        )
        kotlin.system.exitProcess(1)
    }
    val images = FileImageStore(dataDir.resolve("images"))
    val fetcher = HttpImageFetcher()

    val saved = storage.setting(WINDOW_SETTING)?.let(Placement::parse)

    application {
      // Compose shows its own "Error" window for an exception of the window's events before our handler is asked: it is told to leave the known one alone.
      CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides TolerantExceptionHandlers(log)) {
        val windowState = rememberWindowState(
            placement = if (saved?.maximized == true) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = saved?.let { WindowPosition(it.x.dp, it.y.dp) } ?: WindowPosition.PlatformDefault,
            size = saved?.let { DpSize(it.width.dp, it.height.dp) } ?: DpSize(1000.dp, 720.dp),
        )
        Window(
            onCloseRequest = {
                log.info { "Polylingy closing" }
                Placement.of(windowState)?.let { storage.saveSetting(WINDOW_SETTING, it.toString()) }
                storage.close()
                exitApplication()
            },
            title = if (DesktopStorage.isInstalled()) "Polylingy" else "Polylingy (from sources)",
            icon = AppIcon,
            state = windowState,
        ) {
            // Below the minimum the cards and their progress no longer fit side by side; its units differ between
            // Windows and macOS, see minimumWindowSize. A window saved on a screen that is gone (another monitor
            // unplugged) would open where nobody can see it, and one saved on a bigger screen would not fit this one.
            LaunchedEffect(Unit) {
                if (!onSomeScreen(window.bounds)) {
                    log.info { "The saved window position ${window.bounds} is on no screen; centring the window" }
                    window.setLocationRelativeTo(null)
                }
            }
            LaunchedEffect(Unit) {
                val config = window.graphicsConfiguration
                val scale = config.defaultTransform.scaleX
                val insets = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(config)
                val screen = config.bounds
                val usable = java.awt.Rectangle(
                    screen.x + insets.left, screen.y + insets.top,
                    screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom,
                )
                window.minimumSize = minimumWindowSize(MIN_WIDTH, MIN_HEIGHT, scale, isMacOS(), usable)
                log.info { "Window minimum size ${window.minimumSize.width}×${window.minimumSize.height} (${MIN_WIDTH}×$MIN_HEIGHT at scale $scale), screen free area $usable" }
                if (windowState.placement == WindowPlacement.Floating) fittedWindowBounds(window.bounds, usable)?.let {
                    log.info { "The window ${window.bounds} is bigger than the screen; fitting it to $it" }
                    window.bounds = it
                }
            }
            val container = remember {
                DesktopSound.warmUp()
                // A run from the sources talks to a server on this computer unless told otherwise (-Dpolylingy.server=…); the installed app talks to the public one.
                val server = System.getProperty("polylingy.server")?.takeIf { it.isNotBlank() } ?: if (DesktopStorage.isInstalled()) PUBLIC_SERVER else "http://localhost:8080"
                // Google's sign-in is offered when the app has a Google client (system property, environment or google-oauth.json in the data folder).
                val googleSignIn = GoogleOAuthConfig.find(dataDir)?.let { config ->
                    GoogleBrowserSignIn(config, openBrowser = { url -> java.awt.Desktop.getDesktop().browse(java.net.URI(url)) })
                }
                val container = if (server == null) AppContainer(storage, images, fetcher, CourseArchive, SkiaImageDecoder, sound = DesktopSound)
                else AppContainer(storage, images, fetcher, CourseArchive, SkiaImageDecoder, sound = DesktopSound, accountApi = HttpAccountApi(server), serverFor = { HttpSyncServer(server, it) }, catalogApi = HttpCatalogApi(server), aiApi = com.polylingy.client.HttpAiApi(server), googleSignIn = googleSignIn, coverStore = com.polylingy.client.FileCoverStore(dataDir.resolve("covers")))
                if (server != null) container.accountController.start()
                container
            }
            App(container, DesktopText, selectionMenu = DesktopSelectionMenu, onOpenLogs = { openFolder(dataDir.resolve("logs")) }, buildNote = if (DesktopStorage.isInstalled()) null else "from sources", devSignIn = System.getProperty("polylingy.devSignIn") == "true")
        }
      }
    }
}

private const val WINDOW_SETTING = "window"

/** Where the window was when the app was closed, in dp: `x,y,width,height,maximized`. */
private data class Placement(val x: Int, val y: Int, val width: Int, val height: Int, val maximized: Boolean) {
    override fun toString() = "$x,$y,$width,$height,${if (maximized) 1 else 0}"

    companion object {
        fun parse(text: String): Placement? = runCatching {
            val p = text.split(',')
            Placement(p[0].toInt(), p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4] == "1").takeIf { it.width >= MIN_WIDTH && it.height >= MIN_HEIGHT }
        }.getOrNull()

        fun of(state: WindowState): Placement? {
            if (state.isMinimized) return null
            val position = state.position
            val x = if (position.isSpecified) position.x.value.toInt() else return null
            return Placement(x, position.y.value.toInt(), state.size.width.value.toInt(), state.size.height.value.toInt(), state.placement == WindowPlacement.Maximized)
        }
    }
}

/** True when at least a corner of the window is on one of the screens, enough to be found and dragged. */
private fun onSomeScreen(bounds: java.awt.Rectangle): Boolean {
    val grab = java.awt.Rectangle(bounds.x, bounds.y, minOf(bounds.width, 200), minOf(bounds.height, 60))
    return java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { it.defaultConfiguration.bounds.intersects(grab) }
}

private fun openFolder(folder: java.nio.file.Path) {
    runCatching { java.awt.Desktop.getDesktop().open(folder.toFile()) }
        .onFailure { KotlinLogging.logger {}.warn(it) { "Couldn't open $folder" } }
}

/**
 * A known fault of Compose: starting a selection on a long page sorts its text pieces by place, and the sort can fail with
 * "Comparison method violates its general contract" (the comparison is not transitive for columns of different heights).
 * Nothing is lost (the click just selects nothing), so the learner is not bothered with a dialog.
 */
private fun isSelectionSortFailure(e: Throwable) =
    e is IllegalArgumentException && e.message?.startsWith("Comparison method violates") == true && e.stackTrace.any { it.className.endsWith("SelectionRegistrarImpl") }

/** Compose's own handler of a window shows a dialog; for the known fault it only writes to the log. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private class TolerantExceptionHandlers(private val log: io.github.oshai.kotlinlogging.KLogger) : WindowExceptionHandlerFactory {
    override fun exceptionHandler(window: java.awt.Window) = WindowExceptionHandler { e ->
        if (isSelectionSortFailure(e)) log.warn(e) { "Selection sort failed (a known fault of Compose), ignored" }
        else DefaultWindowExceptionHandlerFactory.exceptionHandler(window).onException(e)
    }
}
