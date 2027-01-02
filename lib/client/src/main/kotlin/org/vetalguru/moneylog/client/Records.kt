package org.vetalguru.moneylog.client

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.vetalguru.moneylog.core.Acc
import org.vetalguru.moneylog.core.AccountRef
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Line
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType
import org.vetalguru.offlinesync.Stamp

/** The records as they travel and as they are stored: api/openapi.yaml. */
internal val wire = Json {
    encodeDefaults = false
    explicitNulls = false
    // A newer version of the app may have written more.
    ignoreUnknownKeys = true
}

@Serializable
enum class BookKind {
    @SerialName("personal")
    PERSONAL,

    @SerialName("family")
    FAMILY,
}

@Serializable
data class Book(val id: String, val kind: BookKind)

@Serializable
data class Record(
    val book: String,
    val kind: String,
    val id: String,
    val body: JsonObject,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("device_id") val deviceId: String,
    // Always written: the server wants it said.
    @kotlinx.serialization.EncodeDefault val deleted: Boolean = false,
) {
    val key get() = Key(book, kind, id)

    internal fun toLibrary() = org.vetalguru.offlinesync.Record(book, kind, id, body, Stamp(updatedAt, deviceId), deleted)
}

internal fun org.vetalguru.offlinesync.Record.toWire() = Record(space, kind, id, body, stamp.at, stamp.by, deleted)
internal fun org.vetalguru.offlinesync.Record.toItem() = Item.of(toWire())

typealias Key = org.vetalguru.offlinesync.Key

/** The name of a record as it travels. */
@Serializable
data class WireKey(val book: String, val kind: String, val id: String)

/** Kinds of records. A kind this version does not know is kept and synced, but not shown. */
object Kinds {
    const val TX = "tx"
    const val ACCOUNT = "account"
    const val CATEGORY = "category"
    const val PERSON = "person"
    const val SETTING = "setting"
    const val BANK = "bank"
    const val PLANNED = "planned"
    const val GOAL = "goal"
    const val SAVING = "saving"
    const val LOAN = "loan"
    const val PICTURE = "picture"
}

@Serializable
enum class AccountType {
    @SerialName("card")
    CARD,

    @SerialName("cash")
    CASH,

    @SerialName("deposit")
    DEPOSIT,

    @SerialName("bond")
    BOND,

    @SerialName("crypto")
    CRYPTO,

    @SerialName("other")
    OTHER,

    /** A debt to a bank or a shop: what is left of it stands below zero. */
    @SerialName("loan")
    LOAN,
}

data class Account(
    val id: String,
    val book: String,
    val name: String,
    val type: AccountType,
    val currency: Currency = Currency.BASE,
    val order: Int = 0,
    val closed: Boolean = false,
) {
    val ref get() = AccountRef(id, book, currency)
}

data class Category(
    val id: String,
    val book: String,
    val name: String,
    val income: Boolean = false,
    val parent: String? = null,
    val icon: String? = null,
    val order: Int = 0,
    val hidden: Boolean = false,
)

data class Person(val id: String, val name: String)

/**
 * A line of a bank's statement: what the bank knows of a purchase. It is
 * no operation until the person says what it was; [tx] is that operation.
 */
data class BankLine(
    /** Made of the bank's own id, so that every device makes the same one. */
    val id: String,
    /** The book of [account]. */
    val book: String,
    val account: String,
    /** When it happened, in milliseconds. */
    val at: Long,
    /** In the smallest units of the account's currency; below zero when paid. */
    val amount: Long,
    val description: String,
    /** What kind of shop it is, 0 when unknown. */
    val mcc: Int = 0,
    /** The money is only held yet: the sum may still change. */
    val hold: Boolean = false,
    val tx: String? = null,
    /** The person said that it needs no operation. */
    val skip: Boolean = false,
) {
    /** The bank told the day alone: [at] is its noon. */
    val isDayAlone: Boolean get() = at % SECOND == DAY_ALONE

    /** It came from a file that the person opened, not from the bank itself. */
    val isFromFile: Boolean get() = id.startsWith(FILE)

    companion object {
        private const val SECOND = 1000L

        /** How the id of a line from a file begins. */
        const val FILE = "file-"

        /** Banks count in seconds, so this part of one is free to say it. */
        const val DAY_ALONE = 1L
    }
}

/** How often a planned payment comes. */
@Serializable
enum class Every(val months: Long = 0, val days: Long = 0) {
    @SerialName("once")
    ONCE,

    @SerialName("week")
    WEEK(days = 7),

    @SerialName("month")
    MONTH(months = 1),

    @SerialName("quarter")
    QUARTER(months = 3),

    @SerialName("half_year")
    HALF_YEAR(months = 6),

    @SerialName("year")
    YEAR(months = 12),
}

/** An operation to come. The words of [mode] and [whose] are the screens' own. */
@Serializable
data class PlannedBody(
    val first: String,
    @kotlinx.serialization.EncodeDefault val every: Every = Every.ONCE,
    /** The last day that was dealt with and needs no operation. */
    val done: String? = null,
    /** No more after this day. */
    val last: String? = null,
    /** How many days before it to remind. */
    val remind: Int = 0,
    val mode: String,
    /** In the smallest units of the source's currency. */
    val amount: Long,
    /** The person's own part of a split receipt. */
    val own: Long = 0,
    val source: String? = null,
    val person: String? = null,
    val target: String? = null,
    val category: String? = null,
    val whose: String? = null,
    val party: String = "",
    val note: String = "",
)

data class Planned(val id: String, val body: PlannedBody)

/** A purchase to save for. */
@Serializable
data class GoalBody(
    val name: String,
    /** In the smallest units of [currency]. */
    val price: Long,
    @kotlinx.serialization.EncodeDefault val currency: Currency = Currency.BASE,
    /** The day it is wanted by. */
    val by: String? = null,
    /** What is meant to be put aside each month. */
    val monthly: Long? = null,
    /** The smaller, the more it matters. */
    val order: Int = 0,
    val link: String = "",
    /** The operation it was bought with; its savings are free again. */
    val bought: String? = null,
)

data class Goal(val id: String, val book: String, val body: GoalBody)

/**
 * Money put aside for a goal, or taken back when below zero. It moves
 * nothing: a mark on the money that lies on the accounts. Each is a record
 * of its own, so two devices with no network do not undo one another.
 */
@Serializable
data class SavingBody(val goal: String, val date: String, val amount: Long)

data class Saving(val id: String, val book: String, val body: SavingBody)

/** How the debt on an account of kind [AccountType.LOAN] is paid back; its id is the account's. */
@Serializable
data class LoanBody(
    /** Per cent a year, as it is typed: `12.5`. */
    val percent: String,
    /** `annuity` or `equal_parts`. */
    val kind: String,
    /** The day of the next payment when this was written; the others follow by months. */
    val next: String,
    /** The last payment's month is counted from [next]. Or [payment] is given. */
    val months: Int? = null,
    val payment: Long? = null,
    /** What was owed at first, to show how much is behind. */
    val total: Long? = null,
)

data class LoanPlan(val account: String, val body: LoanBody)

/** A small picture of a goal or a loan; its id is theirs. */
@Serializable
data class PictureBody(
    /** A JPEG with nothing but the picture in it, in Base64. */
    val jpeg: String,
)

data class Picture(val of: String, val body: PictureBody)

@Serializable
internal data class AccountBody(
    val name: String,
    val type: AccountType,
    val currency: Currency,
    val order: Int = 0,
    val closed: Boolean = false,
)

@Serializable
internal data class CategoryBody(
    val name: String,
    val side: String,
    val parent: String? = null,
    val icon: String? = null,
    val order: Int = 0,
    val hidden: Boolean = false,
)

@Serializable
internal data class PersonBody(val name: String)

@Serializable
internal data class SettingBody(val value: String)

@Serializable
internal data class BankBody(
    val account: String,
    val at: Long,
    val amount: Long,
    val description: String,
    val mcc: Int = 0,
    val hold: Boolean = false,
    val tx: String? = null,
    val skip: Boolean = false,
)

@Serializable
internal data class LineBody(val acc: String, val amount: Long, val currency: Currency, val value: Long)

@Serializable
internal data class TxBody(
    val type: String,
    val date: String,
    val party: String = "",
    val note: String = "",
    val payer: String = "",
    val pair: String? = null,
    val settles: String? = null,
    val lines: List<LineBody>,
)

internal fun Tx.body() = TxBody(
    type = type.name.lowercase(),
    date = date,
    party = party,
    note = note,
    payer = payer,
    pair = pair,
    settles = settles,
    lines = lines.map { LineBody(it.acc.key, it.amount, it.currency, it.value) },
)

/** Null for a type or an account name this version does not know. */
internal fun TxBody.toTx(id: String, book: String): Tx? {
    val t = TxType.entries.find { it.name.lowercase() == type } ?: return null
    if (lines.any { !Acc.isValid(it.acc) }) return null
    return Tx(
        id = id,
        book = book,
        type = t,
        date = date,
        lines = lines.map { Line(Acc(it.acc), it.amount, it.currency, it.value) },
        party = party,
        note = note,
        payer = payer,
        pair = pair,
        settles = settles,
    )
}
