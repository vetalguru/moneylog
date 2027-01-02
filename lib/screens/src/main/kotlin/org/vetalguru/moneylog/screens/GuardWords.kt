package org.vetalguru.moneylog.screens

/** The words of the lock on the app. */
interface GuardWords {
    val title: String
    val about: String
    val on: String
    val off: String
    val noLock: String
    val closed: String
    val open: String

    /** Over the system's own question. */
    val ask: String
}

internal object RussianGuard : GuardWords {
    override val title = "Вход по отпечатку"
    override val about = "При открытии и после минуты в фоне приложение спросит отпечаток, лицо или код телефона."
    override val on = "Включить"
    override val off = "Выключить"
    override val noLock = "Сначала задай блокировку экрана в настройках телефона."
    override val closed = "moneylog закрыт"
    override val open = "Открыть"
    override val ask = "Открыть moneylog"
}

internal object UkrainianGuard : GuardWords {
    override val title = "Вхід за відбитком"
    override val about = "Під час відкриття й після хвилини у фоні застосунок запитає відбиток, обличчя або код телефона."
    override val on = "Увімкнути"
    override val off = "Вимкнути"
    override val noLock = "Спершу задай блокування екрана в налаштуваннях телефона."
    override val closed = "moneylog закрито"
    override val open = "Відкрити"
    override val ask = "Відкрити moneylog"
}

internal object EnglishGuard : GuardWords {
    override val title = "Unlock with a fingerprint"
    override val about = "When opened, and after a minute in the background, the app asks for a fingerprint, a face or the phone's PIN."
    override val on = "Turn on"
    override val off = "Turn off"
    override val noLock = "First set a screen lock in the phone's settings."
    override val closed = "moneylog is locked"
    override val open = "Open"
    override val ask = "Open moneylog"
}
