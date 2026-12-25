package org.vetalguru.moneylog.client

import java.time.LocalDate

/**
 * Which automatic copies of one device stay: the newest [LATEST]; the newest
 * of each of the last [DAYS] days; the newest of each month, for good; and
 * the one with the most records, so that a sudden loss on the device never
 * pushes the last full copy out.
 */
object Retention {
    const val LATEST = 10
    const val DAYS = 30L

    /** A copy by its name: its day, the time, the records in it (null in names before 0.4). */
    data class Copy(val name: String, val day: LocalDate, val stamp: String, val records: Int?)

    // Some versions of Android add an ending of their own, so whatever follows is fine.
    private val rest = Regex("""^((\d{4}-\d{2}-\d{2})-\d{6})(?:-n(\d+))?\.json.*$""")

    /** Null when [name] is not one of the copies that start with [prefix]. */
    fun parse(name: String, prefix: String): Copy? {
        val m = rest.matchEntire(name.removePrefix(prefix)) ?: return null
        val (stamp, date, records) = m.destructured
        val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
        return Copy(name, day, stamp, records.toIntOrNull())
    }

    /** The names among [copies] to keep on [today]. */
    fun keep(copies: List<Copy>, today: LocalDate): Set<String> {
        val newest = copies.sortedByDescending { it.stamp }
        val days = newest.filter { it.day >= today.minusDays(DAYS) }.distinctBy { it.day }
        val months = newest.distinctBy { it.day.withDayOfMonth(1) }
        val fullest = newest.filter { it.records != null }.maxByOrNull { it.records!! }
        return (newest.take(LATEST) + days + months + listOfNotNull(fullest)).mapTo(HashSet()) { it.name }
    }
}
