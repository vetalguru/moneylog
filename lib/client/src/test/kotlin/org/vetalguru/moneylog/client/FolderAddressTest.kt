package org.vetalguru.moneylog.client

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.vetalguru.moneylog.client.FolderAddress.Disk
import org.vetalguru.moneylog.client.FolderAddress.Smb
import org.vetalguru.moneylog.client.FolderAddress.WebDav

class FolderAddressTest {
    @Test
    fun `the kind is seen from the address`() {
        val here = File(".").absoluteFile.path
        val cases = mapOf(
            "https://nas.example:5006/dav/money/" to WebDav("https://nas.example:5006/dav/money"),
            "http://192.168.1.5/dav" to WebDav("http://192.168.1.5/dav"),
            "//NAS/home/money" to Smb("nas", "home", "money"),
            """\\nas\home""" to Smb("nas", "home", ""),
            " smb://192.168.1.5/home/a/b/ " to Smb("192.168.1.5", "home", "a/b"),
            here to Disk(here),
        )
        assertEquals(cases, cases.keys.associateWith { FolderAddress.parse(it) })
        for (a in cases.values) assertEquals("as it is kept", a, FolderAddress.parse(a.text))
    }

    @Test
    fun `what is no address, and what would send a password in the open`() {
        val bad = listOf("", "nas", "//nas", "smb://nas", "ftp://nas/x", "http://example.com/dav", "//example.com/share", "//me@nas/share", "/no/such/folder")
        for (s in bad) assertNull(s, FolderAddress.parse(s))
    }
}
