package org.vetalguru.moneylog

import java.io.File
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties
import org.vetalguru.moneylog.screens.Prefs

/** Where the records live on a computer. */
object DataDir {
    private var lock: FileLock? = null

    /** `%APPDATA%\moneylog`, or `~/.local/share/moneylog`. */
    fun default(env: (String) -> String? = System::getenv, home: String = System.getProperty("user.home")): Path {
        val appData = env("APPDATA")
        val xdg = env("XDG_DATA_HOME")
        return when {
            File.separatorChar == '\\' && !appData.isNullOrEmpty() -> Path.of(appData, "moneylog")
            !xdg.isNullOrEmpty() -> Path.of(xdg, "moneylog")
            else -> Path.of(home, ".local", "share", "moneylog")
        }
    }

    /** Makes the folder, closed to others, and holds it. False when another window does. */
    fun claim(dir: Path): Boolean {
        Files.createDirectories(dir)
        dir.onlyOwner("rwx------")
        val channel = FileChannel.open(dir.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        lock = channel.tryLock()
        return lock != null
    }
}

/** Windows keeps %APPDATA% to its user anyway. */
private fun Path.onlyOwner(mode: String) {
    if ("posix" in fileSystem.supportedFileAttributeViews()) Files.setPosixFilePermissions(this, PosixFilePermissions.fromString(mode))
}

/** This device's settings and the server's key, in a file only its owner reads. */
class FilePrefs(private val file: Path) : Prefs {
    private val values = Properties().apply { if (Files.exists(file)) Files.newBufferedReader(file).use(::load) }

    @Synchronized
    override fun get(key: String): String? = values.getProperty(key)

    @Synchronized
    override fun set(key: String, value: String?) {
        if (value == null) values.remove(key) else values.setProperty(key, value)
        // Written beside and moved over: a power cut leaves the old file whole.
        val next = file.resolveSibling("${file.fileName}.new")
        Files.newBufferedWriter(next).use { values.store(it, null) }
        next.onlyOwner("rw-------")
        Files.move(next, file, StandardCopyOption.REPLACE_EXISTING)
    }
}
