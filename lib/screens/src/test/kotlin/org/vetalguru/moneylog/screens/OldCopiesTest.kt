package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.vetalguru.moneylog.client.Backup
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency

/**
 * Copies that the released versions wrote, of a made-up life with every kind
 * of record, and what those versions counted from them. A new version has to
 * read them whole and count the same.
 */
class OldCopiesTest {
    private fun file(name: String) = javaClass.getResource("/copies/$name")!!.readBytes()

    /** A phone where the old app was removed and this one is told of the folder. */
    private fun moved(version: String): Desk {
        val folder = object : BackupFolder {
            val made = HashMap<String, ByteArray>()
            override fun list() = listOf(BackupFolder.Entry("moneylog-auto-old1-2026-12-23-042640-n82.json.gz", 1)) + made.keys.map { BackupFolder.Entry(it, 2) }
            override fun read(name: String) = made[name] ?: file("$version.json.gz")
            override fun write(name: String, bytes: ByteArray) = made.set(name, bytes)
            override fun delete(name: String) = Unit
        }
        val folders = object : Folders {
            override fun open(id: String) = folder
            override fun label(id: String) = id
        }
        val d = Desk("new", start = false, folders = folders)
        d.app.pickFolder("copies")
        assertFalse(d.app.isNew)
        return d
    }

    private fun check(version: String): Desk {
        val d = moved(version)
        assertEquals(file("$version.txt").decodeToString(), says(d.app))
        // Not only what is shown: each record as it was, the deleted ones too.
        val old = Backup.parse(file("$version.json.gz"))!!.records.associateBy { Triple(it.book, it.kind, it.id) }
        val new = d.store.backup().records.associateBy { Triple(it.book, it.kind, it.id) }
        assertEquals(old.keys, new.keys)
        for ((k, r) in old) assertEquals("$k", r.body to r.deleted, new.getValue(k).let { it.body to it.deleted })
        val before = d.balance("my-card")
        d.buy("10")
        assertEquals("and it goes on from there", before - 10_00, d.balance("my-card"))
        return d
    }

    @Test
    fun `a copy of 0_5_0`() {
        check("0.5.0")
    }

    @Test
    fun `a copy of 0_6_0, with a statement that was read there`() {
        val d = check("0.6.0")
        val s = Statement.of(javaClass.getResource("/statements/privat.xlsx")!!.readBytes())
        val taken = d.app.statements.take(s, mapOf(s.cards.first() to d.books.account("my-card")!!))
        assertEquals("the same file again brings nothing", 0 to 4, taken.fresh to taken.known)
    }

    /** All that the app counts from the records, a line for each. */
    private fun says(app: AppModel): String = buildString {
        val b = app.books
        for (a in b.accounts) appendLine("account ${a.id} | ${a.name} | ${a.type} ${a.currency} closed=${a.closed} | ${b.balance(a)}")
        for (p in b.people) appendLine("person ${p.name} back ${b.claim(Claim.BACK, p.id)} pledge ${b.claim(Claim.PLEDGE, p.id)} open ${b.openPledges(p.id)}")
        appendLine("share ${b.sharePercent}")
        for (t in b.operations) appendLine("operation ${t.date} ${t.type} ${t.party} | ${t.note} | ${t.lines.joinToString { "${it.acc.key} ${it.amount} ${it.currency} ${it.value}" }}")
        for (m in listOf("2026-10", "2026-11", "2026-12", "2027-01")) {
            for (s in listOf(Scope.MINE, Scope.SHARED)) appendLine("spent $m $s ${Operations.spentByCategory(b, s, m).toSortedMap()}")
            for (shared in listOf(false, true)) appendLine("budget $m $shared limit ${Budget(b, shared, m).limit("groceries")} carried ${Budget(b, shared, m).carried("groceries")}")
        }
        for (x in app.coming.payments.next) appendLine("payment ${x.date} ${x.planned.body.mode} ${x.planned.body.amount} ${x.planned.body.party}")
        for (l in Loans.all(b, DAY)) appendLine("loan ${l.account.name} owed ${l.owed} of ${l.total} ends ${l.end} interest ${l.interest}")
        for (g in b.goals) appendLine("goal ${g.body} saved ${b.savings.filter { it.body.goal == g.id }.sumOf { it.body.amount }} picture ${b.picture(g.id)?.body?.jpeg}")
        for (x in b.bank) appendLine("bank ${x.id} ${x.at} ${x.amount} ${x.description} skip=${x.skip} sorted=${x.tx != null}")
        appendLine("to sort ${Inbox(b).count}")
        appendLine("dollar ${Rates(b).of(Currency.USD)}")
    }
}
