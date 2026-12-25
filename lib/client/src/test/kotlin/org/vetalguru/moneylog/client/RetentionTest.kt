package org.vetalguru.moneylog.client

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionTest {
    private val today = LocalDate.of(2032, 1, 15)
    private fun copy(day: LocalDate, time: String, n: Int) = Retention.parse("moneylog-auto-1a2b3c4d-$day-$time-n$n.json.gz", PREFIX)!!

    @Test
    fun `five years of copies stay by the day, the month and the last ten`() {
        val all = (0L until 5 * 365).flatMap { ago ->
            val day = today.minusDays(ago)
            listOf(copy(day, "090000", 5000 - ago.toInt()), copy(day, "210000", 5001 - ago.toInt()))
        }
        // Copy by copy, as they come.
        var kept = emptyList<Retention.Copy>()
        for (c in all.sortedBy { it.stamp }) {
            kept = kept + c
            val names = Retention.keep(kept, c.day)
            kept = kept.filter { it.name in names }
        }
        assertEquals("the last days", 5, kept.count { it.stamp.endsWith("090000") })
        assertTrue((0L..30L).all { ago -> kept.any { it.day == today.minusDays(ago) } })
        assertEquals("every month", 61, kept.map { it.day.withDayOfMonth(1) }.distinct().size)
        assertEquals(10 + 26 + 59, kept.size)
    }

    @Test
    fun `the fullest copy outlives a loss`() {
        val full = copy(today.minusDays(3), "080000", 900)
        val later = (10..40).map { copy(today, "1200$it", 3) } + copy(today.minusDays(3), "220000", 2)
        assertTrue(full.name in Retention.keep(later + full, today))
    }

    @Test
    fun `reads names of every version and leaves the rest alone`() {
        assertNull(Retention.parse("moneylog-auto-1a2b3c4d-2027-01-15-120000.json", PREFIX)!!.records)
        assertEquals(12, Retention.parse("moneylog-auto-1a2b3c4d-2027-01-15-120000-n12.json.gz.json", PREFIX)!!.records)
        for (s in listOf("moneylog-2027-01-15.json", "photo.jpg", "moneylog-auto-1a2b3c4d-2027-13-15-120000.json")) assertNull(Retention.parse(s, PREFIX))
    }

    @Test
    fun `a packed copy reads back and a cut one is no copy`() {
        val copy = Device("phone").apply { buy(shared = 100) }.store.backup()
        val file = copy.toGzip()
        assertEquals(copy, Backup.parse(file))
        assertEquals(copy, Backup.parse(copy.toJson().toByteArray()))
        assertNull(Backup.parse(file.copyOf(file.size / 2)))
        assertNull(Backup.parse(ByteArray(0)))
    }

    private companion object {
        const val PREFIX = "moneylog-auto-1a2b3c4d-"
    }
}
