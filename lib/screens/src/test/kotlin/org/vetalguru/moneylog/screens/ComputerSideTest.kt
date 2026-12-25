package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.vetalguru.moneylog.core.TxType

/** The computer's part of .github/scripts/e2e-phone.py; skipped anywhere else. */
class ComputerSideTest {
    @Test
    fun `it has what the phone recorded and records its own`() {
        val url = System.getenv("MONEYLOG_E2E_URL").orEmpty()
        assumeTrue("only with a phone", url.isNotEmpty())
        val computer = Desk("computer-${System.nanoTime()}", start = false)
        computer.clock = System.currentTimeMillis()
        computer.app.connect(url, "alex", "ci-password-1")
        assertNull(computer.app.sync.problem)
        assertEquals(setOf(450_00L to Whose.SHARED, 95_00L to Whose.MINE), Operations.rows(computer.books).filter { it.type != TxType.OPENING }.map { it.amount to it.whose }.toSet())
        computer.buy("120", party = "Computer")
        assertEquals(0, computer.app.sync.waiting)
    }

    @Test
    fun `the same through a folder, with no server`() {
        val address = System.getenv("MONEYLOG_E2E_FOLDER").orEmpty()
        assumeTrue("only with a phone", address.isNotEmpty())
        val laptop = Desk("laptop-${System.nanoTime()}", start = false)
        laptop.clock = System.currentTimeMillis()
        laptop.app.folder.connect(address, "sync", "sync-password", System.getenv("MONEYLOG_E2E_CODE"))
        assertNull(laptop.app.folder.state.problem)
        assertEquals(setOf(450_00L, 95_00L, 120_00L), Operations.rows(laptop.books).filter { it.type != TxType.OPENING }.map { it.amount }.toSet())
        laptop.buy("130", party = "Laptop")
        assertEquals(0, laptop.app.folder.state.waiting)
    }
}
