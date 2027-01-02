package org.vetalguru.moneylog.screens

/** The words of recording all clear lines at once. */
interface ClearWords {
    val about: String
    val show: String
    val untick: String
    fun count(count: Int): String
    fun record(count: Int): String
    fun recorded(count: Int): String
    fun already(what: String): String
}

internal object RussianClear : ClearWords {
    override val about = "Переводы между своими счетами, покупки там, где раньше было одно и то же, и то, что уже записано."
    override val show = "Посмотреть и записать"
    override val untick = "Сними галочку там, где не так: эта операция останется в «Разобрать»."
    override fun count(count: Int) = "Понятных операций: $count"
    override fun record(count: Int) = "Записать $count"
    override fun recorded(count: Int) = "Записано: $count"
    override fun already(what: String) = "уже записано: $what"
}

internal object UkrainianClear : ClearWords {
    override val about = "Перекази між своїми рахунками, покупки там, де раніше було те саме, і те, що вже записано."
    override val show = "Переглянути й записати"
    override val untick = "Зніми позначку там, де не так: ця операція залишиться в «Розібрати»."
    override fun count(count: Int) = "Зрозумілих операцій: $count"
    override fun record(count: Int) = "Записати $count"
    override fun recorded(count: Int) = "Записано: $count"
    override fun already(what: String) = "уже записано: $what"
}

internal object EnglishClear : ClearWords {
    override val about = "Transfers between your accounts, purchases where it was always the same, and what is saved already."
    override val show = "Look and save"
    override val untick = "Untick what is wrong: it stays to be sorted."
    override fun count(count: Int) = "Clear ones: $count"
    override fun record(count: Int) = "Save $count"
    override fun recorded(count: Int) = "Saved: $count"
    override fun already(what: String) = "saved already: $what"
}
