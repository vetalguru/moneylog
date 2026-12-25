package org.vetalguru.moneylog

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.net.InetAddress
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import kotlinx.coroutines.delay
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.screens.AppModel
import org.vetalguru.moneylog.screens.Outside
import org.vetalguru.moneylog.ui.MoneylogApp
import org.vetalguru.moneylog.ui.Ui
import org.vetalguru.offlinesync.jdbc.JdbcDb

private const val SYNC_EVERY_MS = 60_000L

/** `--data DIR` keeps everything in another folder. */
fun main(args: Array<String>) {
    val at = args.indexOf("--data")
    val dir = if (at >= 0 && at + 1 < args.size) Path.of(args[at + 1]) else DataDir.default()
    // Two windows over one database would not see each other's changes.
    if (!DataDir.claim(dir)) {
        System.err.println("moneylog is open already")
        exitProcess(1)
    }
    val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "sync").apply { isDaemon = true } }
    val store = Store(JdbcDb.open(dir.resolve("moneylog.db").toFile()))
    val name = runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("computer")
    val host = DesktopHost()
    val model = AppModel(
        store,
        FilePrefs(dir.resolve("settings.properties")),
        worker,
        deviceName = name,
        folders = host,
        outside = Outside(later = { ms, f -> worker.schedule(f, ms, TimeUnit.MILLISECONDS) }),
    )
    val ui = Ui(model, host)
    val icon = DesktopHost::class.java.getResourceAsStream("/moneylog.png")?.use { BitmapPainter(it.readAllBytes().decodeToImageBitmap()) }
    application(exitProcessOnExit = false) {
        Window(
            onCloseRequest = ::exitApplication,
            title = "moneylog",
            icon = icon,
            state = rememberWindowState(width = 1280.dp, height = 820.dp, position = WindowPosition(Alignment.Center)),
        ) {
            host.owner = window
            LaunchedEffect(Unit) {
                while (true) {
                    ui.model.everyMinute()
                    delay(SYNC_EVERY_MS)
                }
            }
            MoneylogApp(ui)
        }
    }
    // The window is closed: what the last minute brought.
    model.copyNow()
    exitProcess(0)
}
