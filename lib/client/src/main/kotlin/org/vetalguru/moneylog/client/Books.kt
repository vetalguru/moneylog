package org.vetalguru.moneylog.client

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import org.vetalguru.moneylog.core.Acc
import org.vetalguru.moneylog.core.Balances
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Tx

/** Both books as they stand, for reading only. */
class Books private constructor(
    /** The own book. Null before the start. Its id is also its owner's. */
    val mine: String?,
    val family: String?,
    val accounts: List<Account>,
    val categories: List<Category>,
    val people: List<Person>,
    /** Newest day first. */
    val operations: List<Tx>,
    private val beside: Beside,
) {
    /** What stands beside the operations. */
    private class Beside(
        val bank: List<BankLine>,
        val planned: List<Planned>,
        val settings: Map<Pair<String, String>, String>,
        val goals: List<Goal>,
        val savings: List<Saving>,
        val loans: Map<String, LoanPlan>,
        val pictures: Map<String, Picture>,
    )

    /** Lines of bank statements, newest first. */
    val bank: List<BankLine> get() = beside.bank

    /** Operations to come, of the person who keeps this book. */
    val planned: List<Planned> get() = beside.planned

    /** Purchases to save for, the most wanted first. */
    val goals: List<Goal> get() = beside.goals
    val savings: List<Saving> get() = beside.savings

    /** How the debt on this account is paid back, if that was said. */
    fun loan(account: String): LoanPlan? = beside.loans[account]

    fun picture(of: String): Picture? = beside.pictures[of]

    /** What the person said is on the accounts, by the opening or the correction that it made. */
    val said: Map<String, Said> by lazy {
        beside.settings.entries.filter { it.key.second.startsWith(Said.PREFIX) }
            .mapNotNull { (k, v) -> Said.parse(v)?.let { k.second.removePrefix(Said.PREFIX) to it } }.toMap()
    }

    val me: String get() = mine!!

    private val inBook = operations.groupBy { it.book }
    private val sums = inBook.mapValues { (book, txs) -> Balances.all(txs, book) }
    private val byId = operations.groupBy { it.id }

    fun operations(book: String): List<Tx> = inBook[book].orEmpty()

    /** All halves of an operation. */
    fun operation(id: String): List<Tx> = byId[id].orEmpty()

    fun account(id: String): Account? = accounts.find { it.id == id }
    fun category(book: String, id: String): Category? = categories.find { it.book == book && it.id == id }
    fun person(id: String): Person? = people.find { it.id == id }
    fun setting(book: String?, name: String): String? = beside.settings[(book ?: return null) to name]

    /** What an account holds, in its own currency. */
    fun balance(a: Account): Long = sums[a.book]?.get(a.ref.acc) ?: 0

    /** What is owed between a person and the family. */
    fun claim(kind: Claim, person: String): Long {
        val b = sums[family]?.get(Acc.claim(kind, person)) ?: 0
        return if (kind == Claim.BACK) -b else b
    }

    /** What is still to pass on from each income of a person, oldest first. */
    fun openPledges(person: String): Map<String, Long> = Balances.openPledges(operations(family ?: return emptyMap()), person)

    /** The per cent of an income that goes to the family. */
    val sharePercent: Int get() = setting(family, Settings.SHARE)?.toIntOrNull()?.takeIf { it in 0..Settings.MAX_SHARE } ?: 0

    companion object {
        // Down to the book, so that the two halves never change places.
        private val newestFirst = compareByDescending<Item> { (it.value as Tx).date }.thenByDescending { it.updatedAt }
            .thenBy { it.key.id }.thenBy { it.key.space }

        internal fun of(books: List<Book>, items: Collection<Item>): Books {
            fun id(k: BookKind) = books.find { it.kind == k }?.id
            return Books(
                mine = id(BookKind.PERSONAL),
                family = id(BookKind.FAMILY),
                accounts = items.mapNotNull { it.value as? Account }.sortedWith(compareBy({ it.order }, { it.name })),
                categories = items.mapNotNull { it.value as? Category }.sortedWith(compareBy({ it.order }, { it.name })),
                people = items.mapNotNull { it.value as? Person }.sortedBy { it.name },
                operations = items.filter { it.value is Tx }
                    .sortedWith(newestFirst)
                    .map { it.value as Tx },
                beside = Beside(
                    bank = items.mapNotNull { it.value as? BankLine }.sortedWith(compareByDescending<BankLine> { it.at }.thenBy { it.id }),
                    planned = items.filter { it.key.space == id(BookKind.PERSONAL) }.mapNotNull { it.value as? Planned }.sortedBy { it.id },
                    settings = items.filter { it.value is SettingBody }
                        .associate { (it.key.space to it.key.id) to (it.value as SettingBody).value },
                    goals = items.mapNotNull { it.value as? Goal }.sortedWith(compareBy({ it.body.order }, { it.id })),
                    savings = items.mapNotNull { it.value as? Saving }.sortedWith(compareBy({ it.body.date }, { it.id })),
                    loans = items.mapNotNull { it.value as? LoanPlan }.associateBy { it.account },
                    pictures = items.mapNotNull { it.value as? Picture }.associateBy { it.of },
                ),
            )
        }
    }
}

/**
 * A record as the screens need it: an [Account], a [Category], a [Person], a
 * [Tx], a [BankLine], a [Planned], a [Goal], a [Saving], a [LoanPlan], a
 * [Picture] or a setting.
 */
internal class Item(val key: Key, val updatedAt: Long, val value: Any) {
    companion object {
        /** Null for what is deleted and what this version does not know. */
        fun of(r: Record): Item? {
            if (r.deleted) return null
            val value: Any? = when (r.kind) {
                Kinds.ACCOUNT -> decode(AccountBody.serializer(), r.body)?.let {
                    Account(r.id, r.book, it.name, it.type, it.currency, it.order, it.closed)
                }

                Kinds.CATEGORY -> decode(CategoryBody.serializer(), r.body)?.let {
                    Category(r.id, r.book, it.name, it.side == "income", it.parent, it.icon, it.order, it.hidden)
                }

                Kinds.PERSON -> decode(PersonBody.serializer(), r.body)?.let { Person(r.id, it.name) }

                Kinds.TX -> decode(TxBody.serializer(), r.body)?.toTx(r.id, r.book)

                Kinds.BANK -> decode(BankBody.serializer(), r.body)?.let {
                    BankLine(r.id, r.book, it.account, it.at, it.amount, it.description, it.mcc, it.hold, it.tx, it.skip)
                }

                Kinds.PLANNED -> decode(PlannedBody.serializer(), r.body)?.let { Planned(r.id, it) }

                Kinds.GOAL -> decode(GoalBody.serializer(), r.body)?.let { Goal(r.id, r.book, it) }

                Kinds.SAVING -> decode(SavingBody.serializer(), r.body)?.let { Saving(r.id, r.book, it) }

                Kinds.LOAN -> decode(LoanBody.serializer(), r.body)?.let { LoanPlan(r.id, it) }

                Kinds.PICTURE -> decode(PictureBody.serializer(), r.body)?.let { Picture(r.id, it) }

                Kinds.SETTING -> decode(SettingBody.serializer(), r.body)

                else -> null
            }
            return value?.let { Item(r.key, r.updatedAt, it) }
        }

        private fun <T> decode(ser: KSerializer<T>, body: JsonObject): T? = try {
            wire.decodeFromJsonElement(ser, body)
        } catch (_: SerializationException) {
            null
        }
    }
}

/** Names of settings that sync. */
object Settings {
    /** In the family book: the per cent of an income that goes to the family. */
    const val SHARE = "share_percent"
    const val MAX_SHARE = 100

    /** The category of what a counted account differs by. */
    const val CORRECTIONS = "other"

    /** The server refuses a longer name. */
    const val MAX_NAME = 64
}

/** What a new user starts with, in their language. */
data class Starter(
    val me: String,
    val sharePercent: Int,
    /** Accounts and categories; `book` tells which one: [MINE] or [FAMILY]. */
    val accounts: List<Account>,
    val categories: List<Category>,
) {
    internal fun records(mine: String, family: String): List<Record> {
        fun book(b: String) = if (b == MINE) mine else family
        fun <T> r(b: String, kind: String, id: String, ser: KSerializer<T>, body: T) =
            Record(b, kind, id, wire.encodeToJsonElement(ser, body) as JsonObject, 0, "")
        return accounts.map {
            r(
                book(it.book),
                Kinds.ACCOUNT,
                it.id,
                AccountBody.serializer(),
                AccountBody(it.name, it.type, it.currency, it.order, it.closed),
            )
        } + categories.map {
            val side = if (it.income) "income" else "expense"
            r(
                book(it.book),
                Kinds.CATEGORY,
                it.id,
                CategoryBody.serializer(),
                CategoryBody(it.name, side, it.parent, it.icon, it.order, it.hidden),
            )
        } + r(family, Kinds.PERSON, mine, PersonBody.serializer(), PersonBody(me)) +
            r(family, Kinds.SETTING, Settings.SHARE, SettingBody.serializer(), SettingBody(sharePercent.toString()))
    }

    companion object {
        const val MINE = "mine"
        const val FAMILY = "family"
    }
}
