package org.vetalguru.moneylog.screens

/** The words of sorting many lines: in which order, and all clear ones at once. */
interface ClearWords {
    val later: String
    val newestFirst: String
    val oldestFirst: String
    val oldestText: String
    val about: String
    val show: String
    val untick: String
    fun count(count: Int): String
    fun record(count: Int): String
    fun recorded(count: Int): String
    fun already(what: String): String
    fun andMore(count: Int): String
}

internal object RussianClear : ClearWords {
    override val later =
        "Ещё загружаются старые покупки. Переводы между своими счетами лучше разбирать, когда загрузятся оба счёта."
    override val newestFirst = "Сначала новые"
    override val oldestFirst = "Сначала старые"
    override val oldestText =
        "Если накопилось много, начни со старых: тогда доля в семью и возвраты посчитаются верно."
    override val about = "Переводы между своими счетами, покупки там, где раньше было одно и то же, и то, что уже записано."
    override val show = "Посмотреть и записать"
    override val untick = "Сними галочку там, где не так: эта операция останется в «Разобрать»."
    override fun count(count: Int) = "Понятных операций: $count"
    override fun record(count: Int) = "Записать $count"
    override fun recorded(count: Int) = "Записано: $count"
    override fun already(what: String) = "уже записано: $what"
    override fun andMore(count: Int) = "И ещё $count"
}

internal object UkrainianClear : ClearWords {
    override val later =
        "Ще завантажуються старі покупки. Перекази між своїми рахунками краще розбирати, коли завантажаться обидва."
    override val newestFirst = "Спершу нові"
    override val oldestFirst = "Спершу старі"
    override val oldestText =
        "Якщо назбиралося багато, почни зі старих: тоді частка в сім’ю й повернення порахуються правильно."
    override val about = "Перекази між своїми рахунками, покупки там, де раніше було те саме, і те, що вже записано."
    override val show = "Переглянути й записати"
    override val untick = "Зніми позначку там, де не так: ця операція залишиться в «Розібрати»."
    override fun count(count: Int) = "Зрозумілих операцій: $count"
    override fun record(count: Int) = "Записати $count"
    override fun recorded(count: Int) = "Записано: $count"
    override fun already(what: String) = "уже записано: $what"
    override fun andMore(count: Int) = "І ще $count"
}

internal object EnglishClear : ClearWords {
    override val later =
        "Older purchases are still loading. Sort transfers between your own accounts when both are here."
    override val newestFirst = "Newest first"
    override val oldestFirst = "Oldest first"
    override val oldestText =
        "When there are many, start with the oldest: then the family's share and what it repays come out right."
    override val about = "Transfers between your accounts, purchases where it was always the same, and what is saved already."
    override val show = "Look and save"
    override val untick = "Untick what is wrong: it stays to be sorted."
    override fun count(count: Int) = "Clear ones: $count"
    override fun record(count: Int) = "Save $count"
    override fun recorded(count: Int) = "Saved: $count"
    override fun already(what: String) = "saved already: $what"
    override fun andMore(count: Int) = "And $count more"
}
