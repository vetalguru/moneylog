package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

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
        assertEquals(setOf(450_00L to Whose.SHARED, 95_00L to Whose.MINE), Operations.rows(computer.books).map { it.amount to it.whose }.toSet())
        computer.buy("120", party = "Computer")
        assertEquals(0, computer.app.sync.waiting)
    }
}
