package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.TxType

/** Everything the screens say. A language that misses a word does not compile. */
@Suppress("TooManyFunctions")
interface Words {
    val locale: Locale

    val entry: String
    val operations: String
    val family: String
    val accounts: String
    val settings: String

    val expense: String
    val income: String
    val transfer: String
    val mine: String
    val shared: String
    val split: String
    val both: String
    val all: String
    val today: String
    val yesterday: String

    val record: String
    val saveChange: String
    val cancel: String
    val done: String
    val delete: String
    val undo: String
    val deleted: String
    val add: String
    val change: String
    val close: String

    val amount: String
    val category: String
    val whose: String
    val paidFrom: String
    val paid: String
    val note: String
    val date: String
    val from: String
    val to: String
    val give: String
    val receive: String
    val rate: String
    val myPart: String
    val familyPart: String
    val search: String
    val nothingYet: String
    val nothingFound: String

    val myCard: String
    val cash: String
    val commonCard: String
    val envelope: String
    val groceries: String
    val cafe: String
    val car: String
    val home: String
    val health: String
    val bills: String
    val clothes: String
    val hobby: String
    val children: String
    val gifts: String
    val travel: String
    val other: String
    val salary: String
    val interest: String
    val otherIncome: String

    val welcome: String
    val welcomeText: String
    val yourName: String
    val shareQuestion: String
    val shareHint: String
    val someoneElse: String
    val someoneHint: String
    val start: String
    val haveCopy: String
    val haveServer: String

    val opening: String
    val name: String
    val currency: String
    val kind: String
    val balanceNow: String
    val balanceHint: String
    val openingHint: String
    val startWrong: String
    val notRecorded: String
    val startWrongHint: String
    val fillBalances: String
    val fillBalancesText: String
    val otherDay: String
    val newAccount: String
    val closeAccount: String
    val reopenAccount: String
    val closedAccounts: String

    val nobodyOwes: String
    val nobodyOwesText: String
    val contributions: String
    val settle: String
    val passOn: String
    val giveBack: String
    val settleTooMuch: String
    val commonAccount: String
    val myAccount: String

    val server: String
    val serverText: String
    val address: String
    val login: String
    val password: String
    val connect: String
    val disconnect: String
    val disconnectText: String
    val syncNow: String
    val syncing: String
    val notConnected: String
    val signInAgain: String
    val serverUnreachable: String
    val wrongPassword: String
    val badAddress: String
    val httpsOnly: String
    val serverError: String
    val otherAccount: String

    // The folder
    val sameRecords: String
    val folder: String
    val folderText: String
    val folderAddress: String
    val folderAddressHint: String
    val folderUser: String
    val folderCode: String
    val folderCodeHint: String
    val codeForOthers: String
    val codeText: String
    val showCode: String
    val copyCode: String
    val codeCopied: String
    val folderDisconnectText: String

    val copy: String
    val copyText: String
    val saveCopy: String
    val loadCopy: String
    val copySaved: String
    val notACopy: String
    val exportTable: String
    val autoCopy: String
    val autoCopyText: String
    val pickFolder: String
    val stopCopies: String
    val copyFailed: String
    val haveFolder: String
    val folderEmpty: String
    val people: String
    val newPerson: String
    val categories: String
    val newCategory: String
    val hide: String
    val show: String
    val language: String
    val asInSystem: String
    val theme: String
    val light: String
    val dark: String
    val version: String

    // The budget
    val budget: String
    val limits: String
    val leftWord: String
    val plan: String
    val noLimits: String
    val noLimitsText: String
    val setLimits: String
    val barHint: String
    val withoutLimit: String
    val overPlan: String
    val fasterThanPlan: String
    val withinPlan: String
    val takeUsual: String
    val planHint: String
    val noLimit: String
    val limitForMonth: String

    val carryRest: String
    fun carried(sum: String): String

    // Rates
    val rates: String
    val nbuText: String
    val nbuStart: String
    val nbuStop: String
    val rateUnknown: String
    val rateNow: String
    fun allTogether(sum: String): String
    fun withoutRate(signs: String): String

    // Deposits and bonds
    val planInterest: String
    val percentAYear: String
    val taxPercent: String
    val startDay: String
    val endDay: String
    val howOften: String
    val atTheEnd: String
    val paidTo: String
    val returnMoney: String
    val noEnd: String
    fun eachPayment(sum: String): String
    fun lastTime(day: String): String

    // Charts
    val charts: String
    val byMonths: String
    val byMonthsHint: String
    val pace: String
    val paceHint: String
    val byCategories: String
    val byCategoriesHint: String
    val wealth: String
    val wealthHint: String
    val nothingSpent: String

    // Rates
    val ratesNow: String

    // Reminders
    val later: String
    val remindBefore: String
    val onTheDay: String
    val reminders: String
    val remindersText: String
    val showSum: String
    val hideSum: String
    val maybeRecorded: String
    val changePlanToo: String

    // Charts by period
    val quarter: String
    val allTime: String
    val yearBefore: String
    val yearAfter: String
    val byKind: String
    val tapCategory: String

    // The guide
    val guide: String
    val guideOpen: String
    val guideText: String
    val next: String
    val goBack: String
    val skipAll: String
    val startUsing: String
    val whatIsAccount: String
    val whatIsAccountText: String
    val whyAccounts: String
    val whyAccountsText: String
    val mineAndShared: String
    val mineAndSharedText: String
    val yourAccounts: String
    val yourAccountsText: String
    val startHint: String
    val sumNotSet: String
    val addAccount: String
    val addAccountText: String
    val credit: String
    val savings: String
    val dollars: String
    val euros: String
    val ownAccount: String
    val whatElse: String
    val whatElseText: String
    val aboutEntry: String
    val aboutOperations: String
    val aboutLimits: String
    val aboutPlan: String
    val aboutPayments: String
    val aboutCharts: String
    val aboutFamily: String
    val aboutBank: String
    val aboutCopies: String
    val aboutDevices: String
    val widget: String
    val aboutWidget: String
    fun ratesFrom(time: String): String
    fun rateProblem(p: RateProblem): String
    fun notTraded(codes: String): String
    fun daysBefore(days: Int): String
    fun planWas(sum: String): String
    fun stepOf(step: Int, all: Int): String

    // The year ahead
    val outlook: String
    val outlookNone: String
    val outlookRough: String
    val outlookFair: String
    val oneMonth: String
    val halfYear: String
    val asItGoes: String
    val withLimits: String
    val whereFrom: String
    val haveNow: String
    fun minusLoans(sum: String): String
    val toSettle: String
    val usualMonthIn: String
    val usualMonthOut: String
    val outlookHow: String
    val mostGoes: String
    val inAYear: String
    val whatIfLess: String
    val pickCategoryLess: String
    val lessPerMonth: String

    // Goals and loans
    val goals: String
    val noGoals: String
    val noGoalsText: String
    val newGoal: String
    val price: String
    val wantedBy: String
    val anyDay: String
    val putMonthly: String
    val optional: String
    val linkTo: String
    val putAside: String
    val takeBack: String
    val boughtIt: String
    val moreImportant: String
    val putAsideText: String
    val enoughNow: String
    val neverAtThisPace: String
    val lateForIt: String
    val alreadyBought: String
    val tooMuchBack: String
    val loans: String
    val newLoan: String
    val owedNow: String
    val owedNowHint: String
    val annuity: String
    val equalParts: String
    val knowTerm: String
    val knowPayment: String
    val monthsLeft: String
    val monthlyPayment: String
    val monthlyPart: String
    val nextPayment: String
    val endlessLoan: String
    val noTerms: String
    val paidOff: String
    val whatIfMore: String
    val moreMonthly: String
    val moreOnce: String
    val shorterTerm: String
    val smallerPayment: String
    val allPayments: String
    val loanText: String
    val payFrom: String
    val totalAtFirst: String
    val cardHint: String
    val ofItInterest: String
    val picture: String
    val fromGallery: String
    val takePhoto: String
    val noPicture: String
    val badPicture: String
    val aboutOutlook: String
    val aboutGoals: String
    val obligations: String
    fun willBe(day: String, sum: String): String
    fun between(low: String, high: String): String
    fun runsOut(day: String): String
    fun lessGives(half: String, year: String): String
    fun limitsGive(year: String): String
    fun yearly(sum: String): String
    fun savedOf(saved: String, price: String): String
    fun readyBy(day: String): String
    fun needed(sum: String, day: String): String
    fun freeMoney(free: String, reserved: String): String
    fun endsOn(day: String): String
    fun interestLeft(sum: String): String
    fun whatIfSooner(day: String, saved: String): String
    fun whatIfSmaller(sum: String, saved: String): String
    fun percentYear(percent: String): String
    fun purchaseThen(name: String, day: String): String

    /** What an account of this kind is for. */
    fun about(t: AccountType): String

    /** What the calculators say. */
    val count: CountWords
    val check: CheckWords
    val between: BetweenWords
    val jar: JarWords

    // The year
    val year: String
    val onlyThisMonth: String
    val fromThisMonth: String
    val total: String
    val yearHint: String
    fun yearLeft(sum: String): String
    fun yearShort(sum: String): String
    fun setAside(month: String, sum: String): String
    fun inAndOut(income: String, spending: String): String

    // Planned payments
    val payments: String
    val repeat: String
    val schedule: String
    val scheduled: String
    val noPayments: String
    val noPaymentsText: String
    val payNow: String
    val skipOnce: String
    val changePlan: String
    val deletePlan: String
    val tomorrow: String
    val sumUnknown: String
    fun every(e: Every): String
    fun recordAndRepeat(e: Every): String
    fun due(count: Int): String
    fun forecastLow(day: String, sum: String): String
    fun forecastShort(day: String, sum: String): String
    fun forecastPlain(now: String): String
    fun forecastFrom(now: String, perDay: String): String
    fun leftAfter(sum: String): String

    // monobank
    val sort: String
    val sortedAll: String
    val statement: String
    val statementText: String
    val statementPdf: String
    val statementUnknown: String
    val statementEmpty: String
    val pickFile: String
    val columnsUnknown: String
    val otherColumns: String
    val oneSum: String
    val twoSums: String
    val noSigns: String
    val foreignLeft: String
    val takeStatement: String
    val monobank: String
    val alreadyRecorded: String
    val sureText: String
    val sortLater: String
    val newestFirst: String
    val oldestFirst: String
    val oldestFirstText: String
    val whichOne: String
    val thisOne: String
    val anotherOne: String
    val otherwise: String
    val notNeeded: String
    val whatWasIt: String

    /** Money back for a purchase, beside [income]. */
    val refund: String
    val nothingShared: String

    /** Money that came in and was not earned, beside [income] and [refund]. */
    val notIncome: String
    val aboutNotIncome: String
    val otherGiver: String
    val fromWhom: String
    val joined: String
    val setAside: String
    val recorded: String
    val badToken: String
    val bankUnreachable: String
    val bankCatchingUp: String
    val bankPick: String
    val notUsed: String
    val pickAccount: String
    val tokenText: String
    val getToken: String
    val token: String
    val whichAccountHere: String
    val sinceWhen: String
    val startFrom: String
    val sinceEarlier: String
    val sinceLater: String
    val olderAndBalance: String
    val monthStart: String
    val threeMonths: String
    val stopUsing: String

    val csvHeader: List<String>

    fun type(t: TxType): String
    fun type(t: AccountType): String
    fun missing(m: Missing): String

    fun problem(p: FolderProblem): String

    fun problem(p: SyncProblem): String = when (p) {
        SyncProblem.UNREACHABLE -> serverUnreachable
        SyncProblem.SIGN_IN_AGAIN -> signInAgain
        SyncProblem.WRONG_PASSWORD -> wrongPassword
        SyncProblem.BAD_ADDRESS -> badAddress
        SyncProblem.HTTPS_ONLY -> httpsOnly
        SyncProblem.SERVER -> serverError
        SyncProblem.OTHER_ACCOUNT -> otherAccount
    }

    val willReturn: String
    val hasReturned: String
    fun willReturn(sum: String): String

    fun familyOwes(person: String): String
    fun pledged(person: String): String
    fun borrowed(person: String): String
    fun given(person: String): String

    fun spentOn(category: String, sum: String): String
    fun spentIn(month: String, sum: String): String
    fun familyReturns(sum: String): String
    fun familyReturnsTo(person: String, sum: String): String
    fun youReturn(sum: String): String
    fun shareOf(percent: Int, share: String, left: String): String
    fun shareFor(percent: Int): String
    fun sharedOut(share: String, left: String): String
    fun refundOf(what: String): String
    fun handedBy(person: String): String
    fun closesShare(sum: String): String
    fun closesDebt(sum: String): String
    val gift: String
    fun rateIs(rate: String, sign: String): String
    fun lastSync(time: String): String
    fun lastCopy(time: String): String
    fun waiting(count: Int): String
    fun loaded(count: Int): String
    fun sinceDay(day: String): String
    fun bankLoading(from: String, to: String, minutes: Int): String
    fun bankTakes(minutes: Int): String
    fun joinAll(count: Int): String
    fun joinedAll(count: Int): String
    fun statementFound(count: Int, from: String, to: String): String
    fun statementUnread(count: Int): String
    fun statementTaken(fresh: Int, known: Int): String
    fun toSort(count: Int): String
    fun leftOver(sum: String): String
    fun overspent(sum: String): String
    fun more(sum: String): String
    fun ofLimits(sum: String, month: String): String
    fun perDay(sum: String): String
    fun canSpend(sum: String): String
    fun spentOf(spent: String, limit: String): String
    fun unplanned(sum: String): String
    fun overIncome(sum: String): String
    fun planFrom(income: String, limits: String): String
    fun limitsAre(sum: String): String
    fun usually(sum: String): String
    fun leftOn(category: String, left: String, limit: String): String
    fun overOn(category: String, over: String): String

    /** `25 дек`, with the year when it is another one. */
    fun day(date: String, today: LocalDate = LocalDate.now()): String {
        val d = LocalDate.parse(date)
        return d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", locale)).replace(".", "")
    }

    /** [day], but close days by name. */
    fun nearDay(date: String, today: LocalDate = LocalDate.now()): String = when (LocalDate.parse(date)) {
        today -> this.today
        today.minusDays(1) -> yesterday
        today.plusDays(1) -> tomorrow
        else -> day(date, today)
    }

    /** `Декабрь`, with the year when it is another one. */
    fun month(month: String, today: LocalDate = LocalDate.now()): String {
        val d = LocalDate.parse("$month-01")
        val name = d.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
        return if (d.year == today.year) name else "$name ${d.year}"
    }

    /** [month] inside a sentence. */
    fun monthInside(month: String, today: LocalDate = LocalDate.now()): String = month(month, today).lowercase(locale)

    /** How a moment is written, such as `25.12 14:05`. */
    val clock: String get() = "dd.MM HH:mm"

    /** A number as people write it; [text] is `1 240,5`, as the keypad and the books make it. */
    fun number(text: String): String = text

    /** Back from what was typed into a field to what the keypad would have made. */
    fun typed(text: String): String = text

    /** A [number] with the sign of its currency. */
    fun signed(number: String, sign: String): String = "$number\u00A0$sign"

    fun money(minor: Long, currency: Currency = Currency.BASE): String = signed(number(Amounts.plain(minor, currency)), currency.sign)

    companion object {
        /** By their codes, each named in itself. */
        val languages = listOf("ru" to "Русский", "uk" to "Українська", "en" to "English")

        /** By a language code; what is not here reads English. */
        fun of(language: String): Words = when (language) {
            "ru" -> Russian
            "uk" -> Ukrainian
            else -> English
        }
    }
}

/** The name of who was asked. */
internal fun who(s: RateSource, bank: String, market: String) = if (s == RateSource.BANK) bank else market

/** The word for [n] things: 1 запись, 2 записи, 5 записей. */
@Suppress("MagicNumber") // The rule itself is about these numbers.
internal fun plural(n: Int, one: String, few: String, many: String): String {
    val word = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
    return "$n $word"
}
