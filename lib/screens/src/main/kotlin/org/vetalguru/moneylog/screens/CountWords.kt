package org.vetalguru.moneylog.screens

/** The words of the calculators, apart from the rest: there are many. */
interface CountWords {
    val calculators: String
    val calculatorsText: String
    val loanWord: String
    val depositWord: String
    val loanSum: String
    val inMonths: String
    val feeAtOnce: String
    val feeMonthly: String
    val insuranceYearly: String
    val overpay: String
    val payBack: String
    val realRate: String
    val realRateText: String
    val putSum: String
    val topUpMonthly: String
    val interestGoes: String
    val payoutMonthly: String
    val payoutAdded: String
    val bankTaxText: String
    val afterTax: String
    val ownMoney: String
    val yieldAfterTax: String
    val stateBonds: String
    val otherBonds: String
    val stateBondsText: String
    val otherBondsText: String
    val faceValue: String
    val bondPrice: String
    val howMany: String
    val couponRate: String
    val noCoupon: String
    val repaidOn: String
    val boughtOn: String
    val pickDay: String
    val brokerFee: String
    val payNowSum: String
    val comesBack: String
    val yieldToEnd: String
    val yieldText: String
    val countDays: String
    fun monthlyIs(sum: String): String
    fun monthlyFalls(first: String, last: String): String
    fun feesOfIt(sum: String): String
    fun taxOfIt(sum: String): String
    fun onHand(day: String, sum: String): String
    fun monthlyAbout(sum: String): String
    fun earned(sum: String, loss: Boolean = false): String
    fun accruedInside(sum: String): String
    fun simpleYield(percent: String): String
    fun holds(sum: String): String
}

internal object RussianCount : CountWords {
    override val calculators = "Калькуляторы"
    override val calculatorsText = "Прикинь кредит, вклад или облигации до того, как решишь. В учёт ничего не попадёт."
    override val loanWord = "Кредит"
    override val depositWord = "Вклад"
    override val loanSum = "Сколько взять"
    override val inMonths = "На сколько месяцев"
    override val feeAtOnce = "Комиссия сразу, от суммы"
    override val feeMonthly = "Комиссия каждый месяц, от суммы"
    override val insuranceYearly = "Страховка за год"
    override val overpay = "Переплата"
    override val payBack = "Всего отдать"
    override val realRate = "Реальная ставка в год"
    override val realRateText = "Со всеми комиссиями и страховкой. По ней и сравнивай предложения."
    override val putSum = "Сколько положить"
    override val topUpMonthly = "Добавлять каждый месяц"
    override val interestGoes = "Что делать с процентами"
    override val payoutMonthly = "Платить каждый месяц"
    override val payoutAdded = "Добавлять к вкладу"
    override val bankTaxText = "23% это 18% налога на доходы и 5% военного сбора. Их удержит сам банк."
    override val afterTax = "Проценты на руки"
    override val ownMoney = "Вложишь своих"
    override val yieldAfterTax = "Доходность в год после налога"
    override val stateBonds = "Государственные"
    override val otherBonds = "Другие"
    override val stateBondsText = "С ОВГЗ налогов нет."
    override val otherBondsText = "С купонов и дисконта возьмут 18% налога и 5% военного сбора."
    override val faceValue = "Номинал одной"
    override val bondPrice = "Цена одной сейчас"
    override val howMany = "Сколько штук"
    override val couponRate = "Купон, процентов в год"
    override val noCoupon = "Без купона"
    override val repaidOn = "Погашение"
    override val boughtOn = "Покупка"
    override val pickDay = "Выбрать дату"
    override val brokerFee = "Комиссия за покупку"
    override val payNowSum = "Заплатишь сейчас"
    override val comesBack = "Вернётся всего"
    override val yieldToEnd = "Доходность в год к погашению"
    override val yieldText = "Её можно сравнивать с доходностью вклада после налога."
    override val countDays = "Банк может считать дни немного иначе, поэтому точные суммы смотри в договоре."
    override fun monthlyIs(sum: String) = "Платёж $sum в месяц"
    override fun monthlyFalls(first: String, last: String) = "Платёж сначала $first, в конце $last"
    override fun feesOfIt(sum: String) = "из неё комиссии и страховка $sum"
    override fun taxOfIt(sum: String) = "налог $sum"
    override fun onHand(day: String, sum: String) = "К $day у тебя будет $sum"
    override fun monthlyAbout(sum: String) = "из них каждый месяц около $sum"
    override fun earned(sum: String, loss: Boolean) = if (loss) "Потеряешь $sum" else "Заработаешь $sum"
    override fun accruedInside(sum: String) = "из них накопленный купон $sum"
    override fun simpleYield(percent: String) = "простая, как в банке: $percent%"
    override fun holds(sum: String) = "на вкладе $sum"
}

internal object UkrainianCount : CountWords {
    override val calculators = "Калькулятори"
    override val calculatorsText = "Прикинь кредит, вклад чи облігації до того, як вирішиш. В облік нічого не потрапить."
    override val loanWord = "Кредит"
    override val depositWord = "Вклад"
    override val loanSum = "Скільки взяти"
    override val inMonths = "На скільки місяців"
    override val feeAtOnce = "Комісія одразу, від суми"
    override val feeMonthly = "Комісія щомісяця, від суми"
    override val insuranceYearly = "Страхування за рік"
    override val overpay = "Переплата"
    override val payBack = "Усього віддати"
    override val realRate = "Реальна ставка на рік"
    override val realRateText = "З усіма комісіями та страхуванням. За нею й порівнюй пропозиції."
    override val putSum = "Скільки покласти"
    override val topUpMonthly = "Додавати щомісяця"
    override val interestGoes = "Що робити з відсотками"
    override val payoutMonthly = "Платити щомісяця"
    override val payoutAdded = "Додавати до вкладу"
    override val bankTaxText = "23% це 18% податку на доходи та 5% військового збору. Їх утримає сам банк."
    override val afterTax = "Відсотки на руки"
    override val ownMoney = "Вкладеш своїх"
    override val yieldAfterTax = "Дохідність на рік після податку"
    override val stateBonds = "Державні"
    override val otherBonds = "Інші"
    override val stateBondsText = "З ОВДП податків немає."
    override val otherBondsText = "З купонів і дисконту візьмуть 18% податку та 5% військового збору."
    override val faceValue = "Номінал однієї"
    override val bondPrice = "Ціна однієї зараз"
    override val howMany = "Скільки штук"
    override val couponRate = "Купон, відсотків на рік"
    override val noCoupon = "Без купона"
    override val repaidOn = "Погашення"
    override val boughtOn = "Купівля"
    override val pickDay = "Вибрати дату"
    override val brokerFee = "Комісія за купівлю"
    override val payNowSum = "Заплатиш зараз"
    override val comesBack = "Повернеться всього"
    override val yieldToEnd = "Дохідність на рік до погашення"
    override val yieldText = "Її можна порівнювати з дохідністю вкладу після податку."
    override val countDays = "Банк може рахувати дні трохи інакше, тому точні суми дивись у договорі."
    override fun monthlyIs(sum: String) = "Платіж $sum на місяць"
    override fun monthlyFalls(first: String, last: String) = "Платіж спочатку $first, наприкінці $last"
    override fun feesOfIt(sum: String) = "з неї комісії та страхування $sum"
    override fun taxOfIt(sum: String) = "податок $sum"
    override fun onHand(day: String, sum: String) = "На $day матимеш $sum"
    override fun monthlyAbout(sum: String) = "з них щомісяця близько $sum"
    override fun earned(sum: String, loss: Boolean) = if (loss) "Втратиш $sum" else "Заробиш $sum"
    override fun accruedInside(sum: String) = "з них накопичений купон $sum"
    override fun simpleYield(percent: String) = "проста, як у банку: $percent%"
    override fun holds(sum: String) = "на вкладі $sum"
}

internal object EnglishCount : CountWords {
    override val calculators = "Calculators"
    override val calculatorsText = "Try a loan, a deposit or bonds before you decide. Nothing goes into your records."
    override val loanWord = "Loan"
    override val depositWord = "Deposit"
    override val loanSum = "How much to borrow"
    override val inMonths = "For how many months"
    override val feeAtOnce = "Fee at once, of the sum"
    override val feeMonthly = "Fee every month, of the sum"
    override val insuranceYearly = "Insurance for a year"
    override val overpay = "Extra cost"
    override val payBack = "To pay in all"
    override val realRate = "Real rate a year"
    override val realRateText = "With every fee and the insurance. Compare offers by this one."
    override val putSum = "How much to put"
    override val topUpMonthly = "Add every month"
    override val interestGoes = "What to do with the interest"
    override val payoutMonthly = "Pay every month"
    override val payoutAdded = "Add to the deposit"
    override val bankTaxText = "23% is 18% of income tax and 5% of the military levy. The bank keeps them itself."
    override val afterTax = "Interest after tax"
    override val ownMoney = "Your own money"
    override val yieldAfterTax = "Yield a year after tax"
    override val stateBonds = "Government"
    override val otherBonds = "Other"
    override val stateBondsText = "Ukrainian government bonds are free of tax."
    override val otherBondsText = "Coupons and the discount are taxed: 18% and the 5% military levy."
    override val faceValue = "Face value of one"
    override val bondPrice = "Price of one now"
    override val howMany = "How many"
    override val couponRate = "Coupon, per cent a year"
    override val noCoupon = "No coupon"
    override val repaidOn = "Paid back on"
    override val boughtOn = "Bought on"
    override val pickDay = "Pick a day"
    override val brokerFee = "Fee for the purchase"
    override val payNowSum = "You pay now"
    override val comesBack = "Comes back in all"
    override val yieldToEnd = "Yield to maturity"
    override val yieldText = "It compares with the yield of a deposit after tax."
    override val countDays = "A bank may count days a little differently, so see the contract for exact sums."
    override fun monthlyIs(sum: String) = "$sum a month"
    override fun monthlyFalls(first: String, last: String) = "$first at first, $last at the end"
    override fun feesOfIt(sum: String) = "$sum of it is fees and insurance"
    override fun taxOfIt(sum: String) = "tax $sum"
    override fun onHand(day: String, sum: String) = "By $day you have $sum"
    override fun monthlyAbout(sum: String) = "about $sum of it every month"
    override fun earned(sum: String, loss: Boolean) = if (loss) "You lose $sum" else "You earn $sum"
    override fun accruedInside(sum: String) = "$sum of it is the coupon run up so far"
    override fun simpleYield(percent: String) = "simple, as banks show it: $percent%"
    override fun holds(sum: String) = "the deposit holds $sum"
}
