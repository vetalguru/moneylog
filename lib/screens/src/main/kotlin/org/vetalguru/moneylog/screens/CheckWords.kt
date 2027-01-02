package org.vetalguru.moneylog.screens

/** The words of the comparison with the bank. */
interface CheckWords {
    val compare: String
    val here: String
    val agrees: String
    val noBalance: String
    val sort: String
    fun there(day: String): String
    fun lent(sum: String): String
    fun differs(sum: String): String
    fun by(sum: String, more: Boolean): String
    fun since(day: String): String
    fun from(day: String): String
    fun held(count: Int): String
    fun other(bank: String, here: String): String
    fun andMore(count: Int): String
    fun why(w: Why): String

    /** What it may come from; empty when that is plain. */
    fun hint(w: Why): String
}

internal object RussianCheck : CheckWords {
    override val compare = "Сверить с monobank"
    override val here = "В moneylog"
    override val agrees = "Остаток сходится с банком."
    override val noBalance =
        "monobank ещё не прислал остаток. Подожди минуту с открытым приложением."
    override val sort = "Разобрать"
    override fun there(day: String) = "В monobank, $day"
    override fun lent(sum: String) = "Кредитный лимит $sum сюда не входит: это деньги банка."
    override fun differs(sum: String) = "с банком расходится на $sum"
    override fun by(sum: String, more: Boolean) = if (more) "В moneylog на $sum больше" else "В moneylog на $sum меньше"
    override fun since(day: String) = "Расходится с $day."
    override fun from(day: String) = "Операции сверены с $day."
    override fun held(count: Int) = "Ещё не списано окончательно: $count. Такие суммы могут измениться."
    override fun other(bank: String, here: String) = "в банке $bank, здесь $here"
    override fun andMore(count: Int) = "И ещё $count"

    override fun why(w: Why) = when (w) {
        Why.WAITING -> "Ждут в «Разобрать»"
        Why.SKIPPED -> "Отложены кнопкой «Не нужно»"
        Why.SUM -> "Записаны с другой суммой"
        Why.NOT_IN_BANK -> "Записаны, а в выписке их нет"
        Why.GAP -> "Остаток банка изменился без операции в выписке"
        Why.START -> "Разница была уже в этот день"
        Why.JAR -> "Остальное"
    }

    override fun hint(w: Why) = when (w) {
        Why.NOT_IN_BANK -> "Возможно, записано дважды или не на тот счёт."
        Why.GAP -> "Так бывает, если банк отменил платёж или прислал не всё."
        Why.START -> "Остаток ввели с ошибкой, или раньше что-то не записано. Поправить его можно в счёте."
        Why.JAR -> "О банке monobank сообщает только остаток: проценты, пополнения от других людей и прежние суммы сюда не приходят."
        else -> ""
    }
}

internal object UkrainianCheck : CheckWords {
    override val compare = "Звірити з monobank"
    override val here = "У moneylog"
    override val agrees = "Залишок збігається з банком."
    override val noBalance =
        "monobank ще не надіслав залишок. Зачекай хвилину з відкритим застосунком."
    override val sort = "Розібрати"
    override fun there(day: String) = "У monobank, $day"
    override fun lent(sum: String) = "Кредитний ліміт $sum сюди не входить: це гроші банку."
    override fun differs(sum: String) = "з банком розбіжність $sum"
    override fun by(sum: String, more: Boolean) = if (more) "У moneylog на $sum більше" else "У moneylog на $sum менше"
    override fun since(day: String) = "Розбіжність із $day."
    override fun from(day: String) = "Операції звірено з $day."
    override fun held(count: Int) = "Ще не списано остаточно: $count. Такі суми можуть змінитися."
    override fun other(bank: String, here: String) = "у банку $bank, тут $here"
    override fun andMore(count: Int) = "І ще $count"

    override fun why(w: Why) = when (w) {
        Why.WAITING -> "Чекають у «Розібрати»"
        Why.SKIPPED -> "Відкладені кнопкою «Не потрібно»"
        Why.SUM -> "Записані з іншою сумою"
        Why.NOT_IN_BANK -> "Записані, а у виписці їх немає"
        Why.GAP -> "Залишок банку змінився без операції у виписці"
        Why.START -> "Різниця була вже цього дня"
        Why.JAR -> "Решта"
    }

    override fun hint(w: Why) = when (w) {
        Why.NOT_IN_BANK -> "Можливо, записано двічі або не на той рахунок."
        Why.GAP -> "Так буває, якщо банк скасував платіж або надіслав не все."
        Why.START -> "Залишок ввели з помилкою, або раніше щось не записано. Виправити його можна в рахунку."
        Why.JAR -> "Про банку monobank повідомляє лише залишок: відсотки, поповнення від інших людей і попередні суми сюди не надходять."
        else -> ""
    }
}

internal object EnglishCheck : CheckWords {
    override val compare = "Compare with monobank"
    override val here = "In moneylog"
    override val agrees = "The balance agrees with the bank."
    override val noBalance =
        "monobank has not sent the balance yet. Keep the app open for a minute."
    override val sort = "Sort"
    override fun there(day: String) = "In monobank, $day"
    override fun lent(sum: String) = "The credit limit of $sum is not in it: it is the bank's money."
    override fun differs(sum: String) = "$sum off the bank"
    override fun by(sum: String, more: Boolean) = if (more) "$sum more in moneylog" else "$sum less in moneylog"
    override fun since(day: String) = "They differ since $day."
    override fun from(day: String) = "Compared since $day."
    override fun held(count: Int) = "Not settled yet: $count. These sums may still change."
    override fun other(bank: String, here: String) = "at the bank $bank, here $here"
    override fun andMore(count: Int) = "And $count more"

    override fun why(w: Why) = when (w) {
        Why.WAITING -> "Waiting to be sorted"
        Why.SKIPPED -> "Skipped"
        Why.SUM -> "Saved with another sum"
        Why.NOT_IN_BANK -> "Saved, but not in the statement"
        Why.GAP -> "The bank's balance moved with nothing in the statement"
        Why.START -> "They differed on that day already"
        Why.JAR -> "The rest"
    }

    override fun hint(w: Why) = when (w) {
        Why.NOT_IN_BANK -> "Perhaps saved twice or to another account."
        Why.GAP -> "It happens when the bank cancels a payment or has not sent everything."
        Why.START -> "The balance was typed wrong, or something before it is missing. You can correct it in the account."
        Why.JAR -> "Of a jar monobank tells only the balance: interest, what others put in and earlier sums do not come here."
        else -> ""
    }
}
