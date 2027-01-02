package org.vetalguru.moneylog.screens

/** The words of monobank's jars. */
interface JarWords {
    val jars: String
    val about: String
    val makeNew: String
    val ofMine: String
    val ofFamily: String
    fun holds(sum: String): String
    fun isHere(account: String, sum: String): String
}

internal object RussianJars : JarWords {
    override val jars = "Банки"
    override val about =
        "Свяжи банку со счётом здесь, и её пополнение и снятие будут предлагаться как перевод. Счёт может быть твой или семьи."
    override val makeNew = "Завести новый счёт с остатком банки:"
    override val ofMine = "Мой"
    override val ofFamily = "Семьи"
    override fun holds(sum: String) = "В банке $sum"
    override fun isHere(account: String, sum: String) = "$account, в банке $sum"
}

internal object UkrainianJars : JarWords {
    override val jars = "Банки"
    override val about =
        "Пов’яжи банку з рахунком тут, і її поповнення та зняття пропонуватимуться як переказ. Рахунок може бути твій або сім’ї."
    override val makeNew = "Завести новий рахунок із залишком банки:"
    override val ofMine = "Мій"
    override val ofFamily = "Сім’ї"
    override fun holds(sum: String) = "У банці $sum"
    override fun isHere(account: String, sum: String) = "$account, у банці $sum"
}

internal object EnglishJars : JarWords {
    override val jars = "Jars"
    override val about =
        "Link a jar to an account here, and what goes into it and out of it will be offered as a transfer. The account may be yours or the family's."
    override val makeNew = "Make a new account with what is in the jar:"
    override val ofMine = "Mine"
    override val ofFamily = "The family's"
    override fun holds(sum: String) = "$sum in the jar"
    override fun isHere(account: String, sum: String) = "$account, $sum in the jar"
}
