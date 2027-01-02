package org.vetalguru.moneylog.screens

/** The words of what passes between a person and the family. */
interface BetweenWords {
    val share: String
    val returning: String
    val setOffText: String
    val setOffDone: String

    /** The name of that operation in the list. */
    val setOffName: String
    val earlyGifts: String
    val isShare: String
    val countedAsShare: String

    /** [settled] is null when the family owed nothing. */
    fun handedOver(settled: String?, held: String): String
    fun returned(sum: String, share: String?): String
    fun setOff(sum: String): String
}

internal object RussianBetween : BetweenWords {
    override val share = "Доля с дохода"
    override val returning = "Возврат семье"
    override val setOffText = "Семья должна тебе, а у тебя есть её деньги. Можно зачесть одно другим."
    override val setOffDone = "Зачтено"
    override val setOffName = "Зачёт с семьёй"
    override val earlyGifts =
        "Эти переводы в семью записаны раньше дохода и считаются подарком. Если это была доля, отметь."
    override val isShare = "Это доля"
    override val countedAsShare = "Записано как доля"

    override fun handedOver(settled: String?, held: String) = if (settled == null) {
        "Это деньги семьи у тебя: $held. Их можно вернуть или потратить на семью"
    } else {
        "Семья вернёт тебе $settled. Ещё $held останутся деньгами семьи у тебя"
    }

    override fun returned(sum: String, share: String?) =
        if (share == null) "Вернёшь семье $sum" else "Вернёшь семье $sum, и ещё доля с дохода: $share"
    override fun setOff(sum: String) = "Зачесть $sum"
}

internal object UkrainianBetween : BetweenWords {
    override val share = "Частка з доходу"
    override val returning = "Повернення сім’ї"
    override val setOffText = "Сім’я винна тобі, а в тебе є її гроші. Можна зарахувати одне за інше."
    override val setOffDone = "Зараховано"
    override val setOffName = "Залік із сім’єю"
    override val earlyGifts =
        "Ці перекази в сім’ю записані раніше за дохід і вважаються подарунком. Якщо це була частка, познач."
    override val isShare = "Це частка"
    override val countedAsShare = "Записано як частку"

    override fun handedOver(settled: String?, held: String) = if (settled == null) {
        "Це гроші сім’ї в тебе: $held. Їх можна повернути або витратити на сім’ю"
    } else {
        "Сім’я поверне тобі $settled. Ще $held залишаться грошима сім’ї в тебе"
    }

    override fun returned(sum: String, share: String?) =
        if (share == null) "Повернеш сім’ї $sum" else "Повернеш сім’ї $sum, і ще частка з доходу: $share"
    override fun setOff(sum: String) = "Зарахувати $sum"
}

internal object EnglishBetween : BetweenWords {
    override val share = "Share of an income"
    override val returning = "Return to the family"
    override val setOffText = "The family owes you, and you hold some of its money. One can be set off against the other."
    override val setOffDone = "Set off"
    override val setOffName = "Set off with the family"
    override val earlyGifts =
        "These transfers to the family were saved before the income and count as gifts. If one was its share, say so."
    override val isShare = "It is the share"
    override val countedAsShare = "Saved as the share"

    override fun handedOver(settled: String?, held: String) = if (settled == null) {
        "This is the family's money in your hands: $held. Return it or spend it on the family"
    } else {
        "The family pays you back $settled. Another $held stays its money in your hands"
    }

    override fun returned(sum: String, share: String?) =
        if (share == null) "You return $sum to the family" else "You return $sum to the family, and the share of an income: $share"
    override fun setOff(sum: String) = "Set off $sum"
}
