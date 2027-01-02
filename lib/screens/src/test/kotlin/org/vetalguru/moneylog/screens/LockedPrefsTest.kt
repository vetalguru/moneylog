package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the tokens lie. The vault is made up: it turns the text round and signs it with its name. */
class LockedPrefsTest {
    private class Box(private val name: String, private val works: Boolean = true) : Vault {
        override fun lock(text: String) = if (works) name + text.reversed() else null
        override fun open(locked: String) = if (locked.startsWith(name)) locked.removePrefix(name).reversed() else null
    }

    private val file = MapPrefs()
    private fun lies(text: String) = file.map.values.any { text in it }

    @Test
    fun `a secret lies locked and reads as it was`() {
        val p = LockedPrefs(file, Box("a"))
        p["mono_token"] = "secret"
        p["language"] = "uk"
        assertEquals("secret" to "uk", p["mono_token"] to p["language"])
        assertFalse(lies("secret"))
        assertEquals("uk", file["language"])
        assertEquals("secret", LockedPrefs(file, Box("a"))["mono_token"])
        p["mono_token"] = null
        assertNull(p["mono_token"])
        assertFalse(lies("terces"))
    }

    @Test
    fun `one of an older version is locked at the start`() {
        file["mono_token"] = "secret"
        file["token"] = "server key"
        val p = LockedPrefs(file, Box("a"))
        assertEquals("secret" to "server key", p["mono_token"] to p["token"])
        assertFalse(lies("secret") || lies("server key"))
    }

    @Test
    fun `a key that is gone asks for the token again, one that never worked keeps it`() {
        LockedPrefs(file, Box("a"))["token"] = "secret"
        assertNull("another key", LockedPrefs(file, Box("b"))["token"])
        assertEquals("a start that failed loses nothing", "secret", LockedPrefs(file, Box("a"))["token"])
        val broken = LockedPrefs(file, Box("c", works = false))
        broken["mono_token"] = "other"
        assertEquals("other", LockedPrefs(file, Box("c", works = false))["mono_token"])
        assertEquals("and is locked when it can be", "other", LockedPrefs(file, Box("c"))["mono_token"])
        assertFalse(lies("other"))
    }

    @Test
    fun `every secret of the app is on the list`() {
        val at = Desk("phone")
        assertTrue(LockedPrefs.SECRETS.containsAll(listOf("mono_token", "token", "folder_password", "folder_code")))
        assertFalse(at.app.guarded)
        at.app.guarded = true
        assertTrue(Desk("phone", start = false, before = at).app.guarded)
    }
}
