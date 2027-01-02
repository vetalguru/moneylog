package org.vetalguru.moneylog.screens

import java.time.Instant
import java.time.ZoneId
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.MonoJar

/** A jar at monobank is this account here. [titles]: a statement names the jar as it was called then. */
data class JarLink(val jar: String, val account: String, val titles: Set<String>)

/** Savings that the lines of a card fill and empty: "Поповнення «For a trip»", "Часткове зняття банки «For a trip»". */
class Jars(private val books: Books, private val links: List<JarLink>) {
    /** The account here of the jar that [l] is about; null when it is about none, or may be about several. */
    fun account(l: BankLine): Account? {
        if (links.isEmpty() || (Refunds.isShop(l.mcc) && !says(l))) return null
        val title = quoted.find(l.description)?.let { plain(it.groupValues[1]) } ?: return null
        val id = links.filter { j -> j.titles.any { plain(it) == title } }.map { it.account }.distinct().singleOrNull() ?: return null
        return books.account(id)?.takeIf { it.id != l.account && it.currency == books.account(l.account)?.currency }
    }

    private fun says(l: BankLine) = l.description.substringBefore('«').lowercase().let { before -> words.any { it in before } }

    /**
     * A jar account beside its jars. The bank tells only what is in them,
     * so what no waiting line explains is one sum.
     */
    fun check(a: Account, jars: List<MonoJar>, zone: ZoneId = ZoneId.systemDefault()): BankCheck? {
        val ids = links.filter { it.account == a.id }.map { it.jar }
        val own = jars.filter { it.id in ids }.ifEmpty { return null }
        val at = own.minOf { it.at } * MS
        val lines = books.bank.filter { account(it)?.id == a.id }
        // What went in after the bank was asked.
        val bank = own.sumOf { it.balance } - lines.filter { it.at > at }.sumOf { it.amount }
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val waiting = lines.filter { l -> !l.skip && l.tx?.let(books::operation).isNullOrEmpty() }
            .map { Difference(Why.WAITING, it.amount, day(it.at), it) }.sortedBy { it.date }
        val rest = books.balance(a) - bank - waiting.sumOf { it.sum }
        val day = day(maxOf(at, lines.maxOfOrNull { it.at } ?: 0))
        val all = if (rest == 0L) waiting else waiting + Difference(Why.JAR, rest, day)
        return BankCheck(books.balance(a), bank, 0, day, null, all, 0)
    }

    private companion object {
        val quoted = Regex("[«\"“„](.+)[»\"”]")
        val words = listOf("банк", "поповн", "пополн", "знят", "снят", "jar")
        const val MS = 1000L

        fun plain(title: String) = title.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }
}
