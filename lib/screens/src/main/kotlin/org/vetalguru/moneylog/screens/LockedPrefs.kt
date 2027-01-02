package org.vetalguru.moneylog.screens

import java.util.concurrent.ConcurrentHashMap

/** Locks a text with a key that this device keeps for itself and never shows. */
interface Vault {
    /** Null when the device cannot. */
    fun lock(text: String): String?

    /** Null when it was locked with another key, or is broken. */
    fun open(locked: String): String?
}

/**
 * Settings of which the secrets lie locked in [plain]. One that an older
 * version left open is locked at the start.
 */
class LockedPrefs(private val plain: Prefs, private val vault: Vault, private val secrets: Set<String> = SECRETS) : Prefs {
    // Opening one asks the system each time, and the screens read them often.
    private val opened = ConcurrentHashMap<String, String>()

    init {
        for (key in secrets) {
            val open = plain[key]
            if (open != null) set(key, open) else plain[key + LOCKED]?.let(vault::open)?.let { opened[key] = it }
        }
    }

    override fun get(key: String): String? = if (key in secrets) opened[key] else plain[key]

    override fun set(key: String, value: String?) {
        if (key !in secrets) {
            plain[key] = value
            return
        }
        if (value == null) opened.remove(key) else opened[key] = value
        // A device whose keys do not work keeps it as before rather than lose it.
        val locked = value?.let(vault::lock)?.takeIf { vault.open(it) == value }
        plain[key + LOCKED] = locked
        plain[key] = value.takeIf { locked == null }
    }

    companion object {
        private const val LOCKED = ".locked"

        /** The tokens of monobank and of the server, and the password and the code of a folder. */
        val SECRETS = setOf("mono_token", "token", "folder_password", "folder_code", "folder_new_code")
    }
}
