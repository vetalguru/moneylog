package org.vetalguru.moneylog.client

import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder

/**
 * The real server with an empty database, for one test. Runs when
 * MONEYLOG_SERVER_BIN names the server's binary; CI always sets it.
 */
class TestServer : ExternalResource() {
    private val dir = TemporaryFolder()
    private val binary = System.getenv("MONEYLOG_SERVER_BIN").orEmpty()
    private var process: Process? = null
    private val log get() = File(dir.root, "server.log")

    val url = "http://127.0.0.1:${ServerSocket(0).use { it.localPort }}"

    override fun before() {
        assumeTrue("MONEYLOG_SERVER_BIN is not set", binary.isNotEmpty())
        dir.create()
        addUser("alex")
        addUser("-household-id", "1", "sam")
        start()
    }

    override fun after() {
        stop()
        dir.delete()
    }

    private fun command(vararg args: String) = ProcessBuilder(binary, *args).apply {
        environment()["MONEYLOG_DATA"] = File(dir.root, "data").path
        environment()["MONEYLOG_BACKUP_TIME"] = "off"
        environment()["MONEYLOG_ADDR"] = url.removePrefix("http://")
        redirectError(ProcessBuilder.Redirect.appendTo(log))
    }

    fun addUser(vararg args: String) {
        val p = command("adduser", *args).start()
        p.outputStream.use { it.write("$PASSWORD\n".toByteArray()) }
        check(p.waitFor(WAIT_SECONDS, TimeUnit.SECONDS) && p.exitValue() == 0) { log.readText() }
    }

    fun start() {
        process = command().start()
        repeat(TRIES) {
            if (runCatching { ApiClient(url).version() }.isSuccess) return
            Thread.sleep(PAUSE_MS)
        }
        error("the server did not start: " + log.readText())
    }

    fun stop() {
        process?.destroy()
        process?.waitFor(WAIT_SECONDS, TimeUnit.SECONDS)
    }

    companion object {
        /** Of every user here; made up. */
        const val PASSWORD = "correct-horse"
        private const val WAIT_SECONDS = 20L
        private const val TRIES = 100
        private const val PAUSE_MS = 50L
    }
}
