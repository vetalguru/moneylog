package org.vetalguru.moneylog.screens

import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency

/** The steps after the first start; each can be passed by. */
enum class GuideStep { ABOUT, ACCOUNTS, MORE }

/** An account to start from: its name, currency and sum are the person's to change. */
data class ReadyAccount(val name: String, val type: AccountType, val currency: Currency = Currency.BASE)

/**
 * The guide of the first start: what an account is, what is on each of
 * them already, and what else there is. The step is kept, so the guide goes
 * on after the app was closed. Settings open it again; nothing recorded
 * changes by that.
 */
class GuideModel(private val store: Store, private val prefs: Prefs, private val changed: () -> Unit) {
    var step: GuideStep?
        get() = prefs[STEP]?.let { v -> GuideStep.entries.find { it.name == v } }
        private set(value) {
            prefs[STEP] = value?.name
            changed()
        }

    fun open() {
        step = GuideStep.entries.first()
    }

    /** After the last step it closes. */
    fun next() {
        step = step?.let { GuideStep.entries.getOrNull(it.ordinal + 1) }
    }

    /** False before the first step: there is nowhere to go. */
    fun back(): Boolean {
        val before = step?.let { GuideStep.entries.getOrNull(it.ordinal - 1) } ?: return false
        step = before
        return true
    }

    fun close() {
        step = null
    }

    /** Accounts that many people have. */
    fun ready(w: Words): List<ReadyAccount> = listOf(
        ReadyAccount(w.type(AccountType.CARD), AccountType.CARD),
        ReadyAccount(w.credit, AccountType.CARD),
        ReadyAccount(w.cash, AccountType.CASH),
        ReadyAccount(w.dollars, AccountType.CASH, Currency.USD),
        ReadyAccount(w.euros, AccountType.CASH, Currency.EUR),
        ReadyAccount(w.savings, AccountType.OTHER),
        ReadyAccount(w.type(AccountType.DEPOSIT), AccountType.DEPOSIT),
        ReadyAccount(w.type(AccountType.BOND), AccountType.BOND),
        ReadyAccount(w.type(AccountType.LOAN), AccountType.LOAN),
        ReadyAccount(COIN, AccountType.CRYPTO, Currency.BTC),
        ReadyAccount("Ethereum", AccountType.CRYPTO, Currency.ETH),
        ReadyAccount(Currency.USDT.name, AccountType.CRYPTO, Currency.USDT),
        ReadyAccount("", AccountType.OTHER),
    )

    /** [ready] in a book, to be looked over before it is saved. */
    fun make(ready: ReadyAccount, book: String): Account {
        val order = (store.books.accounts.filter { it.book == book }.maxOfOrNull { it.order } ?: 0) + 1
        return Account(store.newOperationId(), book, ready.name, ready.type, ready.currency, order = order)
    }

    private companion object {
        const val STEP = "guide"
        const val COIN = "Bitcoin"
    }
}
