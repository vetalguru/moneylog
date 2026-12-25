package org.vetalguru.moneylog.client

import java.io.File

/**
 * Where the shared folder is, as a person writes it: `https://nas/dav/money`
 * for WebDAV, `//nas/share/money` (also with `\` or `smb:`) for a network
 * folder, or a folder of this computer. The kind is seen from the address.
 */
sealed interface FolderAddress {
    /** How to show it, and how to keep it. */
    val text: String

    data class WebDav(val url: String) : FolderAddress {
        override val text get() = url

        /** The password goes unencrypted; [ServerUrl] lets that be only at home. */
        val plain get() = url.startsWith("http:")
    }

    data class Smb(val host: String, val share: String, val path: String) : FolderAddress {
        override val text get() = "//$host/$share" + if (path.isEmpty()) "" else "/$path"
    }

    data class Disk(val path: String) : FolderAddress {
        override val text get() = path
    }

    companion object {
        /** Null when [input] is no address, or is an unencrypted one outside the home network. */
        fun parse(input: String): FolderAddress? {
            val s = input.trim()
            val slashes = s.replace('\\', '/')
            return when {
                slashes.startsWith("smb:", ignoreCase = true) -> smb(slashes.drop("smb:".length))
                slashes.startsWith("//") -> smb(slashes)
                "://" in s -> (ServerUrl.parse(s) as? ServerUrl.Result.Ok)?.let { WebDav(it.url) }
                else -> File(s).takeIf { s.isNotEmpty() && it.isAbsolute && it.isDirectory }?.let { Disk(s) }
            }
        }

        private fun smb(s: String): Smb? {
            val parts = s.split('/').filter { it.isNotBlank() }
            val host = parts.firstOrNull()?.takeIf { h -> h.none { it.isWhitespace() || it in "@:" } } ?: return null
            // SMB is not for the open internet.
            if (parts.size < 2 || !ServerUrl.isHomeNetwork(host)) return null
            return Smb(host.lowercase(), parts[1], parts.drop(2).joinToString("/"))
        }
    }
}
