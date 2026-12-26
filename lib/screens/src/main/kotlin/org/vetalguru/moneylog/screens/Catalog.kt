package org.vetalguru.moneylog.screens

import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Category
import org.vetalguru.moneylog.client.Starter
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency

/**
 * Categories and accounts as the screens offer them. A category stands in
 * both books under one id, so that "groceries" of the family and of a
 * person are one word on the screen and two sums in the books.
 */
object Catalog {
    fun categories(books: Books, income: Boolean, hidden: Boolean = false): List<Category> =
        books.categories.filter { it.income == income && (hidden || !it.hidden) }.distinctBy { it.id }

    fun name(books: Books, category: String): String = books.categories.find { it.id == category }?.name ?: category

    /** Saves a new or changed category into both books. */
    fun save(store: Store, id: String, name: String, income: Boolean, icon: String?, hidden: Boolean = false) {
        val before = store.books.categories.filter { it.id == id }
        val order = before.firstOrNull()?.order ?: ((store.books.categories.maxOfOrNull { it.order } ?: 0) + 1)
        for (book in listOfNotNull(store.books.mine, store.books.family)) {
            store.save(Category(id, book, name, income, icon = icon, order = order, hidden = hidden))
        }
    }

    /** Accounts in use, mine first. */
    fun accounts(books: Books): List<Account> = books.accounts.filterNot { it.closed }.sortedBy { it.book != books.mine }

    /** Where an income can come to: a loan with a payment plan is spent already, a credit card is not. */
    fun sources(books: Books): List<Account> = accounts(books).filterNot { it.type == AccountType.LOAN && books.loan(it.id) != null }

    /**
     * What a purchase is paid from. A family does not pay, someone of it
     * does: common money only goes to the one who paid. So these are my own.
     */
    fun paying(books: Books): List<Account> = sources(books).filter { it.book == books.mine }

    /** The same for [e], with the common account that it was recorded from before. */
    fun paying(books: Books, e: Entry): List<Account> =
        paying(books) + listOfNotNull(e.sourceAccount(books)?.takeIf { it.book != books.mine && !e.paidByFamily(books) })

    /** What a new user starts with. All of it can be renamed and hidden. */
    fun starter(w: Words, me: String, sharePercent: Int): Starter {
        val mine = Starter.MINE
        val family = Starter.FAMILY
        val accounts = listOf(
            Account("my-card", mine, w.myCard, AccountType.CARD, order = 1),
            Account("my-cash", mine, w.cash, AccountType.CASH, order = 2),
            Account("common-card", family, w.commonCard, AccountType.CARD, order = 1),
            Account("envelope-uah", family, "${w.envelope} ₴", AccountType.CASH, order = 2),
            Account("envelope-usd", family, "${w.envelope} $", AccountType.CASH, Currency.USD, order = 3),
            Account("envelope-eur", family, "${w.envelope} €", AccountType.CASH, Currency.EUR, order = 4),
        )
        val spending = listOf(
            "groceries" to w.groceries,
            "cafe" to w.cafe,
            "car" to w.car,
            "home" to w.home,
            "health" to w.health,
            "bills" to w.bills,
            "clothes" to w.clothes,
            "hobby" to w.hobby,
            "children" to w.children,
            "gifts" to w.gifts,
            "travel" to w.travel,
            "other" to w.other,
        )
        val income = listOf("salary" to w.salary, "interest" to w.interest, "other-income" to w.otherIncome)
        val categories = listOf(mine, family).flatMap { b ->
            spending.mapIndexed { i, (id, name) -> Category(id, b, name, icon = id, order = i + 1) } +
                income.mapIndexed { i, (id, name) -> Category(id, b, name, income = true, icon = id, order = i + 1) }
        }
        return Starter(me, sharePercent, accounts, categories)
    }
}
