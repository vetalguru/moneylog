package org.vetalguru.moneylog.ui

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.sun.net.httpserver.HttpServer
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Goal
import org.vetalguru.moneylog.client.GoalBody
import org.vetalguru.moneylog.client.LoanBody
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Part
import org.vetalguru.moneylog.core.Payer
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType
import org.vetalguru.moneylog.screens.Accounts
import org.vetalguru.moneylog.screens.AppModel
import org.vetalguru.moneylog.screens.Budget
import org.vetalguru.moneylog.screens.Came
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Count
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.Goals
import org.vetalguru.moneylog.screens.Guess
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.Operations
import org.vetalguru.moneylog.screens.Outside
import org.vetalguru.moneylog.screens.Prefs
import org.vetalguru.moneylog.screens.ReadyAccount
import org.vetalguru.moneylog.screens.Scope
import org.vetalguru.moneylog.screens.Source
import org.vetalguru.moneylog.screens.Whose
import org.vetalguru.moneylog.screens.Why
import org.vetalguru.moneylog.screens.Words
import org.vetalguru.offlinesync.jdbc.JdbcDb

/** The screens as a person sees them, with made-up people and sums. */
@OptIn(ExperimentalTestApi::class)
class ScreensTest {
    private val prefs = object : Prefs {
        val map = HashMap<String, String?>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String?) {
            map[key] = value
        }
    }
    private var toOpen = "not a copy".toByteArray()
    private val copies = HashMap<String, ByteArray>()
    private var saved: Pair<String, String>? = null
    private var copied: String? = null

    // Hills under the sun: made here, so it is nobody's.
    private val photo: ByteArray = BufferedImage(640, 420, BufferedImage.TYPE_INT_RGB).let { image ->
        val g = image.createGraphics()
        for (y in 0 until image.height) {
            g.color = Color(90 + y / 4, 150 + y / 6, 230 - y / 8)
            g.fillRect(0, y, image.width, 1)
        }
        g.color = Color(255, 214, 90)
        g.fillOval(440, 60, 90, 90)
        g.color = Color(60, 130, 90)
        g.fillOval(-120, 260, 560, 400)
        g.color = Color(40, 105, 75)
        g.fillOval(240, 290, 640, 400)
        g.dispose()
        ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
    }

    // What the phone answers when the app asks who holds it; null while it has no lock of its own.
    private var holder: Boolean? = true
    private val host = object : Host {
        override val guard = object : Guard {
            override val ready get() = holder != null
            override fun ask(title: String, done: (Boolean) -> Unit) = done(holder!!)
        }
        override val isPhone = true
        override val version = "0.0.0"
        override val language = "ru"
        override fun saveFile(name: String, text: String, done: (Boolean) -> Unit) {
            saved = name to text
            done(true)
        }
        override fun openFile(done: (ByteArray) -> Unit) = done(toOpen)
        override fun copySecret(text: String) {
            copied = text
        }
        override fun allowReminders() = Unit
        override fun pickPicture(camera: Boolean, done: (ByteArray?) -> Unit) = done(photo)
        override fun picture(jpeg: ByteArray) = ImageIO.read(jpeg.inputStream())?.toComposeImageBitmap()
        override fun pickFolder(done: (String) -> Unit) = done("copies")
        override fun label(id: String) = "Документы/$id"
        override fun open(id: String) = object : BackupFolder {
            override fun list() = copies.keys.map { BackupFolder.Entry(it, 0) }
            override fun read(name: String) = copies.getValue(name)
            override fun write(name: String, bytes: ByteArray) = copies.set(name, bytes)
            override fun delete(name: String) {
                copies.remove(name)
            }
        }
    }

    // Nobody is there until a test puts a made-up bank here.
    private var bank = "http://127.0.0.1:9"

    // How long ago what is done now is done.
    private var ago = 0L
    private val store = Store(JdbcDb.inMemory(), now = { System.currentTimeMillis() - ago })
    private val model =
        AppModel(store, prefs, background = { it.run() }, folders = host, outside = Outside(mono = { Mono(it, bank) }))

    private fun started(): Ui {
        model.start(Words.of(model.language ?: "ru"), "Alex", 40, "Maria")
        model.guide.close()
        fun put(
            sum: String,
            category: String,
            whose: Whose,
            from: Source,
            party: String = "",
            own: String = "",
            mode: Mode = Mode.EXPENSE,
            days: Long = 0,
        ) {
            val e =
                Entry(
                    LocalDate.now().minusDays(days).toString(),
                    mode,
                    sum,
                    own,
                    category = category,
                    whose = whose,
                    source = from,
                    party = party,
                )
            checkNotNull(model.record(e))
        }
        val card = Source.From("my-card")
        val maria = Source.Someone(model.books.people.single { it.name == "Maria" }.id)
        put("32000", "salary", Whose.MINE, card, mode = Mode.INCOME, days = 9)
        // Of this month on its first days too: a limit counts it.
        put("1450", "car", Whose.MINE, card, "Заправка", days = minOf(2, LocalDate.now().dayOfMonth - 1L))
        put("630", "health", Whose.SHARED, maria, "Аптека", days = 1)
        fromCommon(742_00, "groceries", LocalDate.now().minusDays(1), "Рынок")
        put("95", "cafe", Whose.MINE, Source.From("my-cash"), "Кофе")
        put("1240", "groceries", Whose.SPLIT, card, "Супермаркет", own = "380")
        return Ui(model, host)
    }

    /** Straight from the common card, as versions up to 0.5 recorded it. */
    private fun fromCommon(sum: Long, category: String, day: LocalDate, party: String = "") {
        val card = Payer.Common(model.books.account("common-card")!!.ref)
        val facts = Facts(model.store.newOperationId(), day.toString(), party)
        model.store.save(model.store.rules().expense(facts, card, listOf(Part(category, sum, shared = true))))
    }

    private fun ComposeUiTest.shot(name: String) {
        waitForIdle()
        val dir = File(System.getProperty("moneylog.screenshots") ?: return).apply { mkdirs() }
        ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", File(dir, "$name.png"))
    }

    private fun phone(test: ComposeUiTest.(Ui) -> Unit) = runDesktopComposeUiTest(width = 390, height = 844) {
        val ui = started()
        setContent { MoneylogApp(ui) }
        test(ui)
    }

    @Test
    fun `the first start asks for a name, and the guide helps with the accounts`() = runDesktopComposeUiTest(width = 390, height = 844) {
        val ui = Ui(model, host)
        setContent { MoneylogApp(ui) }
        onNodeWithText("Начнём").assertIsDisplayed()
        shot("phone-welcome")
        onAllNodes(hasSetTextAction()).onFirst().performTextInput("Alex")
        onNodeWithText("Начать").performScrollTo().performClick()
        assertFalse(ui.isNew)
        onNodeWithText("Что такое счёт").assertIsDisplayed()
        onNodeWithText("Дальше").performScrollTo().performClick()
        onNodeWithText("Моя карта").performScrollTo().performClick()
        onNodeWithText("ни доход, ни трата", substring = true).assertExists()
        onAllNodes(hasSetTextAction()).onLast().performTextInput("5000")
        shot("phone-guide-account")
        onNodeWithText("Сохранить").performScrollTo().performClick()
        waitForIdle()
        assertEquals(5000_00L, ui.books.balance(ui.books.account("my-card")!!))
        assertEquals("no income", 0L, model.coming.charts(shared = false).bars.single().income)
        // A ready one: its name and kind are filled in.
        onNodeWithText("Bitcoin").performScrollTo().performClick()
        onAllNodes(hasSetTextAction())[1].performTextInput("0.01234567")
        onAllNodes(hasSetTextAction())[2].performTextInput("4000000")
        shot("phone-guide-coin")
        onNodeWithText("Сохранить").performScrollTo().performClick()
        waitForIdle()
        val coin = ui.books.accounts.single { it.name == "Bitcoin" }
        assertEquals(1_234_567L, ui.books.balance(coin))
        assertEquals(AccountType.CRYPTO, coin.type)
        onNodeWithText("Дальше").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Что ещё умеет программа").assertIsDisplayed()
        onNodeWithText("Платежи").performScrollTo().performClick()
        waitForIdle()
        assertEquals(null, ui.guide)
        assertEquals(BudgetPart.PAYMENTS, ui.budgetPart)
        // It opens again from the settings, and can be passed by.
        ui.go(Tab.SETTINGS)
        onNodeWithText("Открыть мастер настройки").performScrollTo().performClick()
        onNodeWithText("Пропустить всё").performScrollTo().performClick()
        waitForIdle()
        assertEquals(null, ui.guide)
        assertEquals(5000_00L, ui.books.balance(ui.books.account("my-card")!!))
    }

    @Test
    fun `a payment is confirmed with the sum that was really paid`() = phone { ui ->
        val today = LocalDate.now()
        val rent = Entry(today.plusDays(1).toString(), Mode.EXPENSE, "450", category = "home", whose = Whose.MINE, source = Source.From("my-card"))
        model.record(rent.copy(every = Every.MONTH))
        val p = model.books.planned.single()
        model.store.save(p.copy(body = p.body.copy(first = today.toString())))
        ui.goPayments()
        val before = model.books.operations.size
        onNodeWithText("Оплачено").performScrollTo().performClick()
        waitForIdle()
        assertEquals("nothing yet", before, model.books.operations.size)
        shot("phone-confirm")
        for (k in listOf("5", "0", "0")) onNodeWithText(k).performClick()
        onAllNodesWithText("Записать").onLast().performClick()
        waitForIdle()
        onNodeWithText("Записано. В плане остаётся 450\u00a0₴.").assertIsDisplayed()
        assertEquals(500_00L, Operations.rows(model.books, query = "Дом").first().amount)
        onNodeWithText("Изменить и план").performClick()
        waitForIdle()
        assertEquals(500_00L, model.books.planned.single().body.amount)
    }

    /** Pictures of charts with little and with much to show, for people to look at. */
    @Test
    fun `charts of a month and of two years`() {
        for (months in listOf(0L, 24L)) {
            val own = ScreensTest()
            own.charts(months)
        }
    }

    private fun charts(months: Long) {
        started()
        val usd = Entry(LocalDate.now().minusMonths(months).toString(), Mode.INCOME, "2000", category = "salary", source = Source.From("envelope-usd"), rate = "40")
        checkNotNull(model.record(usd))
        for (n in 1L..months) {
            val day = LocalDate.now().minusMonths(n).toString()
            fun put(sum: Long, category: String, mode: Mode = Mode.EXPENSE, whose: Whose = Whose.MINE, from: String = "my-card") = checkNotNull(model.record(Entry(day, mode, "$sum", category = category, whose = whose, source = Source.From(from))))
            put(31_000 + n % 5 * 900, "salary", Mode.INCOME)
            put(6_000 + n % 7 * 450, "groceries")
            put(3_500 + n % 4 * 800, "home")
            put(1_200 + n % 6 * 300, "cafe")
            if (n % 6 == 0L) put(14_000, "travel")
            fromCommon((4_000 + n % 3 * 500) * 100, "bills", LocalDate.now().minusMonths(n))
        }
        val name = if (months == 0L) "month" else "years"
        for ((theme, width) in listOf("light" to 360, "dark" to 360, "light" to 1280, "dark" to 1280)) {
            runDesktopComposeUiTest(width = width, height = if (width == 360) 2600 else 1900) {
                model.theme = theme
                val own = Ui(model, host)
                own.goPart(BudgetPart.CHARTS)
                setContent { MoneylogApp(own) }
                shot("charts-$name-$width-$theme")
                if (theme == "light") assertEquals(emptyList<String>(), cut())
                if (theme == "light" && width == 360) {
                    onNodeWithText("Всё время").performClick()
                    shot("charts-$name-all")
                    onNodeWithText("Авто").performClick()
                    waitForIdle()
                    assertEquals(Tab.OPERATIONS to "Авто", own.tab to own.query)
                    onNodeWithText("Заправка").assertIsDisplayed()
                }
            }
        }
    }

    /** Pictures of what is ahead, what is saved for and what is owed, in every language. */
    @Test
    fun `the outlook, the goals and the loans`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().ahead(language)
    }

    /** Five months of a made-up life, two things to save for and a loan. */
    private fun aLife() {
        val today = LocalDate.now()
        val store = model.store
        for (n in 1L..5) {
            val day = today.minusMonths(n).toString()
            fun put(sum: Long, category: String, mode: Mode = Mode.EXPENSE) = checkNotNull(model.record(Entry(day, mode, "$sum", category = category, whose = Whose.MINE, source = Source.From("my-card"))))
            put(40_000, "salary", Mode.INCOME)
            put(7_000 + n * 300, "groceries")
            put(3_000 + n * 250, "cafe")
            put(2_500, "bills")
        }
        val bike = Goal("bike", store.books.mine!!, GoalBody("Велосипед", 28_000_00, by = today.plusMonths(4).toString(), monthly = 3_000_00))
        val trip = Goal("trip", store.books.mine!!, GoalBody("Горы", 1_200_00, Currency.USD, order = 1))
        store.save(bike)
        store.save(trip)
        store.setPicture(store.books.mine!!, bike.id, photo)
        Goals.put(store, bike, 9_500_00, today)
        val laptop = model.guide.make(ReadyAccount("Ноутбук", AccountType.LOAN), store.books.mine!!)
        val terms = LoanBody("18.5", "annuity", today.plusDays(9).toString(), months = 14, total = 48_000_00)
        model.saveLoan(laptop, 36_000_00, terms, Source.From("my-card"))
        store.setPicture(store.books.mine!!, laptop.id, photo)
    }

    private fun ahead(language: String) {
        model.language = language
        started()
        aLife()
        val today = LocalDate.now()
        val w = Words.of(language)
        for ((theme, width) in listOf("light" to 360, "dark" to 360, "light" to 1280)) {
            runDesktopComposeUiTest(width = width, height = if (width == 360) 3000 else 1700) {
                model.theme = theme
                val own = Ui(model, host)
                own.goPart(BudgetPart.OUTLOOK)
                setContent { MoneylogApp(own) }
                shot("outlook-$language-$width-$theme")
                if (theme == "light") assertEquals(emptyList<String>(), cut())
                own.goPart(BudgetPart.GOALS)
                waitForIdle()
                shot("goals-$language-$width-$theme")
                if (theme == "light") assertEquals(emptyList<String>(), cut())
                if (theme != "light" || width != 360) return@runDesktopComposeUiTest
                onNodeWithText(w.whatIfMore).performScrollTo().performClick()
                onNodeWithText(w.allPayments).performScrollTo().performClick()
                waitForIdle()
                shot("loan-$language-payments")
                assertEquals(emptyList<String>(), cut())
                onAllNodesWithText(w.change).onLast().performScrollTo().performClick()
                waitForIdle()
                shot("loan-$language-change")
                assertEquals(emptyList<String>(), cut())
                onNodeWithText(w.saveChange).performScrollTo().performClick()
                waitForIdle()
                assertEquals("nothing is doubled", 1, model.books.planned.size)
                assertEquals(-36_000_00L, model.books.balance(model.books.accounts.single { it.type == AccountType.LOAN }))

                onAllNodesWithText(w.boughtIt).onFirst().performScrollTo().performClick()
                waitForIdle()
                shot("goal-$language-bought")
                onAllNodesWithText(Catalog.name(model.books, "home")).onLast().performClick()
                onAllNodesWithText(w.record).onLast().performClick()
                waitForIdle()
                assertEquals(28_000_00L, Operations.rows(model.books).first().amount)
                assertEquals(1, Goals(model.books, false, today).bought.size)
            }
        }
    }

    @Test
    fun `the calculators count and record nothing`() {
        for (language in listOf("ru", "uk", "en")) for (width in listOf(360, 1280)) ScreensTest().calculators(language, width)
    }

    private fun calculators(language: String, width: Int) = runDesktopComposeUiTest(width = width, height = 1900) {
        model.language = language
        started()
        val w = Words.of(language)
        val before = model.books
        val today = LocalDate.now()
        val ui = Ui(model, host)
        setContent { MoneylogApp(ui) }
        fun type(label: String, text: String) = onNodeWithContentDescription(label).performScrollTo().performTextReplacement(text)
        fun shows(text: String) = onNodeWithText(text, substring = true).performScrollTo().assertIsDisplayed()
        ui.go(Tab.ACCOUNTS)
        onNodeWithText(w.count.calculators).performScrollTo().performClick()
        waitForIdle()
        type(w.count.putSum, "100000")
        type(w.percentAYear, "14")
        onNodeWithText(w.count.payoutAdded).performScrollTo().performClick()
        type(w.count.topUpMonthly, "5000")
        whole("count-$language-$width-deposit")
        val deposit = ui.depositDraft.offer(today)!!
        shows(w.money(deposit.total))
        shows(w.count.taxOfIt(w.money(deposit.taxed)))

        onNodeWithText(w.count.loanWord).performScrollTo().performClick()
        type(w.count.loanSum, "50000")
        type(w.percentAYear, "0")
        type(w.count.feeMonthly, "2")
        whole("count-$language-$width-loan")
        assertEquals(12_000_00L, ui.loanDraft.offer(today)!!.cost)
        shows(w.count.feesOfIt(w.money(12_000_00)))
        onNodeWithText(w.equalParts).performScrollTo().performClick()
        type(w.percentAYear, "30")
        onNodeWithText(w.allPayments).performScrollTo().performClick()
        whole("count-$language-$width-loan-payments")

        onNodeWithText(w.type(AccountType.BOND)).performScrollTo().performClick()
        type(w.count.bondPrice, "1024")
        type(w.count.howMany, "10")
        type(w.count.couponRate, "16")
        onNodeWithText(w.count.pickDay).performScrollTo().performClick()
        onNodeWithText("${today.year + 2}").performClick()
        whole("count-$language-$width-day")
        onNodeWithText("15").performClick()
        waitForIdle()
        val bond = ui.bondDraft.offer(today)!!
        assertEquals(today.year + 2 to 15, bond.end.year to bond.end.dayOfMonth)
        shows(w.count.earned(w.money(bond.gain)))
        onNodeWithText(w.allPayments).performScrollTo().performClick()
        whole("count-$language-$width-bonds")
        onNodeWithText(w.count.otherBonds).performScrollTo().performClick()
        shows(w.count.otherBondsText)
        assertTrue(ui.bondDraft.offer(today)!!.gain < bond.gain)

        assertSame("nothing goes into the books", before, model.books)
        assertTrue(ui.back())
        waitForIdle()
        assertEquals(null, ui.counting)
        ui.counting = Count.BONDS
        waitForIdle()
        shows(w.money(ui.bondDraft.offer(today)!!.paid))
    }

    @Test
    fun `a loan is typed as what is owed`() = phone { ui ->
        ui.go(Tab.ACCOUNTS)
        onAllNodesWithText("Новый счёт").onFirst().performScrollTo().performClick()
        onNodeWithText("Кредит").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Сколько осталось отдать").assertIsDisplayed()
        onAllNodes(hasSetTextAction())[0].performTextReplacement("Холодильник")
        onAllNodes(hasSetTextAction())[1].performTextInput("12000")
        // Neither a term nor a payment: a sum kept by hand.
        onNodeWithText("Сохранить").performScrollTo().performClick()
        waitForIdle()
        val loan = ui.books.accounts.single { it.type == AccountType.LOAN }
        assertEquals("Холодильник" to -12_000_00L, loan.name to ui.books.balance(loan))
        onNodeWithText("Холодильник").performScrollTo().performClick()
        waitForIdle()
        shot("phone-loan-again")
        onNodeWithText("Сколько осталось отдать").assertIsDisplayed()
    }

    @Test
    fun `a purchase takes a sum, a category and one more tap`() = phone { ui ->
        shot("phone-entry-empty")
        for (k in listOf("4", "5", "0")) onNodeWithText(k).performClick()
        onNodeWithText("Продукты").performClick()
        onNodeWithText("Семейное").performClick()
        onNodeWithText("Моя карта").performClick()
        shot("phone-entry")
        val before = ui.books.claim(Claim.BACK, ui.books.me)
        onNodeWithText("Записать, семья вернёт 450\u00A0₴").performClick()
        waitForIdle()
        assertEquals(before + 450_00, ui.books.claim(Claim.BACK, ui.books.me))
        onNodeWithText("Введи сумму").assertIsDisplayed()
    }

    @Test
    fun `a receipt is split and an income shared`() = phone { ui ->
        for (k in listOf("1", "5", "00")) onNodeWithText(k).performClick()
        onNodeWithText("Продукты").performClick()
        onNodeWithText("Разделить").performClick()
        for (k in listOf("4", "00")) onNodeWithText(k).performClick()
        shot("phone-split")
        onNodeWithText("Записать, семья вернёт 1\u00A0100\u00A0₴").assertIsDisplayed()
        onNodeWithText("Доход").performClick()
        onNodeWithText("Зарплата").performClick()
        shot("phone-income")
        onNodeWithText("Семье 600\u00A0₴, тебе 900\u00A0₴").assertIsDisplayed()
        onNodeWithText("Перевод").performClick()
        shot("phone-transfer")
        assertEquals(Mode.TRANSFER, ui.entry.mode)
    }

    @Test
    fun `someone pays for the family, not a common account`() = phone { ui ->
        val common = ui.words.commonCard
        onNodeWithText("Моя карта").assertExists()
        onNodeWithText("Maria").assertExists()
        onNodeWithText(common).assertDoesNotExist()
        onNodeWithText("Доход").performClick()
        onNodeWithText(common).assertExists()
        onNodeWithText("Перевод").performClick()
        onAllNodesWithText(common).onFirst().performClick()
        onNodeWithText("Расход").performClick()
        waitForIdle()
        assertEquals(Source.From("my-card"), ui.entry.source)
        // An old purchase from it opens as it was.
        onNodeWithText("Операции").performClick()
        onNodeWithText("Рынок").performClick()
        waitForIdle()
        onNodeWithText(common).assertExists()
        shot("phone-old-common")
    }

    /** My list with what the family gives back, and a balance that does not match, in every language. */
    @Test
    fun `family purchases in my list`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().returns(language)
    }

    private fun returns(language: String) {
        model.language = language
        started()
        val w = Words.of(language)
        val today = LocalDate.now().toString()
        Accounts.count(model.store, model.books.account("my-card")!!, 40_000_00, Rate.BASE, today)
        model.record(Entry(today, amount = "2400", category = "children", whose = Whose.SHARED, source = Source.From("my-card")))
        for ((theme, width) in listOf("light" to 360, "dark" to 360, "light" to 1280)) {
            runDesktopComposeUiTest(width = width, height = 900) {
                model.theme = theme
                val own = Ui(model, host)
                own.scope = Scope.MINE
                own.go(Tab.OPERATIONS)
                setContent { MoneylogApp(own) }
                waitForIdle()
                onNodeWithText(w.willReturn).assertIsDisplayed()
                shot("mine-$language-$width-$theme")
                assertEquals(emptyList<String>(), cut().filter { it.startsWith(w.willReturn) })
                if (theme != "light" || width != 360) return@runDesktopComposeUiTest
                assertEquals(emptyList<String>(), cut())
                own.go(Tab.ACCOUNTS)
                waitForIdle()
                onNodeWithText(w.myCard).performClick()
                onAllNodes(hasSetTextAction()).onLast().performTextReplacement("40000")
                onNodeWithText(w.startWrong).performScrollTo().performClick()
                waitForIdle()
                shot("balance-$language")
                assertEquals(emptyList<String>(), cut())
                onNodeWithText(w.saveChange).performScrollTo().performClick()
                waitForIdle()
                assertEquals(40_000_00L, model.books.balance(model.books.account("my-card")!!))
                assertEquals(0, model.books.operations.count { it.type == TxType.ADJUSTMENT })
            }
        }
    }

    /** A file of a bank, read and with columns that nobody knows, in every language. */
    @Test
    fun `purchases from a file`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().statement(language)
    }

    private fun statement(language: String) {
        model.language = language
        started()
        val w = Words.of(language)
        val day = LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        runDesktopComposeUiTest(width = 360, height = 1500) {
            val ui = Ui(model, host)
            ui.go(Tab.SETTINGS)
            setContent { MoneylogApp(ui) }
            fun choose(file: String) {
                toOpen = file.toByteArray()
                onNodeWithText(w.pickFile).performScrollTo().performClick()
                waitForIdle()
            }
            choose("%PDF-1.7")
            onNodeWithText(w.statementPdf).performScrollTo().assertIsDisplayed()
            shot("statement-$language-pdf")
            choose("Коли;Скільки;Де\n$day;-5;Shop\n")
            onNodeWithText(w.columnsUnknown).assertIsDisplayed()
            shot("statement-$language-columns")
            assertEquals(emptyList<String>(), cut())
            onAllNodesWithText("Коли")[0].performScrollTo().performClick()
            onAllNodesWithText("Скільки")[1].performScrollTo().performClick()
            onAllNodesWithText("Де")[2].performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Shop").assertIsDisplayed()
            ui.go(Tab.OPERATIONS)
            waitForIdle()
            ui.go(Tab.SETTINGS)
            waitForIdle()
            choose(
                "Дата;Картка;Опис операції;Сума в валюті картки;Валюта картки\n" +
                    "$day 09:12:41;5168 **** **** 1111;Ромашка;-234,56;UAH\n$day 08:00:00;5168 **** **** 1111;Кава;-95,00;UAH\n" +
                    "$day 07:00:00;5168 **** **** 1111;Alex;2000,00;UAH\n",
            )
            onAllNodesWithText(w.myCard).onLast().performScrollTo().performClick()
            waitForIdle()
            shot("statement-$language-read")
            assertEquals(emptyList<String>(), cut())
            onNodeWithText(w.takeStatement).performScrollTo().performClick()
            waitForIdle()
            assertEquals(3, ui.inbox.size)
            assertTrue(ui.sorting)
            onNodeWithText("Ромашка").assertIsDisplayed()
            onNodeWithText(w.undo).performClick()
            waitForIdle()
            assertEquals(0, ui.inbox.size)
        }
    }

    @Test
    fun `the other tabs`() = phone { ui ->
        onNodeWithText("Операции").performClick()
        onNodeWithText("Супермаркет").assertIsDisplayed()
        shot("phone-operations")
        onNodeWithText("Супермаркет").performClick()
        shot("phone-change")
        onNodeWithText("Удалить").performClick()
        waitForIdle()
        assertEquals(0, ui.books.operations.count { it.party == "Супермаркет" })
        onNodeWithText("Вернуть").performClick()
        waitForIdle()
        assertEquals(2, ui.books.operations.count { it.party == "Супермаркет" })
        onNodeWithText("Семья").performClick()
        shot("phone-family")
        onNodeWithText("Семья должна: Maria").assertIsDisplayed()
        onAllNodesWithText("Компенсировать").onFirst().performClick()
        shot("phone-settle")
        onAllNodesWithText("Компенсировать").onLast().performClick()
        waitForIdle()
        assertEquals(0L, ui.books.claim(Claim.BACK, ui.books.me))
        assertEquals(630_00L, ui.books.claim(Claim.BACK, ui.books.people.single { it.name == "Maria" }.id))
        onAllNodesWithText("Счета").onLast().performClick()
        shot("phone-accounts")
        onNodeWithContentDescription("Настройки").performClick()
        shot("phone-settings")
        onNodeWithText("Сохранить копию").performScrollTo().performClick()
        assertEquals(ui.model.copyText().length, saved!!.second.length)
        onNodeWithText("Выбрать папку").performScrollTo().performClick()
        onNodeWithText("Документы/copies").assertIsDisplayed()
        assertEquals(1, copies.size)
        shot("phone-copies")
        onNodeWithText("Загрузить копию").performScrollTo().performClick()
        onNodeWithText("Это не копия moneylog").assertIsDisplayed()
    }

    @Test
    fun `a limit is set in the plan and seen while typing`() = phone { ui ->
        onNodeWithText("Бюджет").performClick()
        onNodeWithText("Лимитов пока нет").assertIsDisplayed()
        onNodeWithText("Поставить лимиты").performClick()
        for (c in listOf("Кафе", "Авто", "Хобби")) onNodeWithContentDescription("$c +").performScrollTo().performClick()
        onNodeWithContentDescription("Авто +").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("План").performScrollTo()
        shot("phone-plan")
        onNodeWithText("Лимиты").performScrollTo().performClick()
        shot("phone-limits")
        // 1 450 went to the car against 1 100.
        onNodeWithText("Перерасход 350\u00A0₴").assertIsDisplayed()
        onNodeWithText("Ещё 905\u00A0₴").assertIsDisplayed()
        onNodeWithText("Ввод").performClick()
        for (k in listOf("1", "0", "0")) onNodeWithText(k).performClick()
        onNodeWithText("Кафе").performClick()
        onNodeWithText("Моё").performClick()
        onNodeWithText("Кафе: ещё 805\u00A0₴ из 1\u00A0000\u00A0₴").assertIsDisplayed()
        shot("phone-entry-limit")
    }

    @Test
    fun `yesterday's purchase, balances at the start and a compensation on another day`() = phone { ui ->
        for (k in listOf("9", "0")) onAllNodesWithText(k).onLast().performClick()
        onNodeWithText("Кафе").performClick()
        onNodeWithText("Моё").performClick()
        onNodeWithText("Сегодня").performClick()
        shot("phone-day")
        onNodeWithText("Вчера").performClick()
        onNodeWithText("Записать").performClick()
        waitForIdle()
        val yesterday = LocalDate.now().minusDays(1).toString()
        assertEquals(yesterday, ui.books.operations.single { t -> t.lines.any { it.amount == -90_00L } }.date)

        onAllNodesWithText("Счета").onLast().performClick()
        onNodeWithText("Впиши, сколько сейчас на счетах").assertIsDisplayed()
        onNodeWithText("Моя карта").performClick()
        onAllNodes(hasSetTextAction()).onLast().performTextReplacement("10000")
        shot("phone-balance")
        onNodeWithText("Сохранить").performScrollTo().performClick()
        waitForIdle()
        assertEquals(10_000_00L, ui.books.balance(ui.books.account("my-card")!!))
        onNodeWithText("Впиши, сколько сейчас на счетах").assertDoesNotExist()
    }

    @Test
    fun `a payment is planned, waits for its day and is recorded when it is confirmed`() = phone { ui ->
        for (k in listOf("2", "9", "9")) onNodeWithText(k).performClick()
        onNodeWithText("Дом").performClick()
        onNodeWithText("Моё").performClick()
        onNodeWithText("Сегодня").performClick()
        onNodeWithText("Каждый месяц").performClick()
        shot("phone-repeat")
        onAllNodesWithText("Сегодня").onLast().performClick()
        val before = ui.books.operations.size
        onNodeWithText("Записать и повторять каждый месяц").performClick()
        waitForIdle()
        assertEquals(before + 1, ui.books.operations.size)

        // A month later.
        val p = ui.books.planned.single()
        model.store.save(p.copy(body = p.body.copy(first = LocalDate.now().toString(), done = null)))
        onNodeWithText("Операции").performClick()
        onNodeWithText("1 платёж ждёт").performClick()
        shot("phone-payments")
        onNodeWithText("Оплачено").performClick()
        onAllNodesWithText("Записать").onLast().performClick()
        waitForIdle()
        assertEquals(before + 2, ui.books.operations.size)
        onNodeWithText("Вернуть").performClick()
        waitForIdle()
        assertEquals(before + 1, ui.books.operations.size)

        onAllNodesWithText("Дом").onFirst().performClick()
        shot("phone-payment")
        onAllNodesWithText("Оплачено").onLast().performClick()
        onAllNodesWithText("Записать").onLast().assertIsDisplayed()
        onNodeWithText("Закрыть").performClick()
        onAllNodesWithText("Дом").onFirst().performClick()
        onNodeWithText("Удалить план").performScrollTo().performClick()
        waitForIdle()
        assertTrue(ui.books.planned.isEmpty())
        onNodeWithText("Пока ничего не запланировано").assertIsDisplayed()
    }

    @Test
    fun `limits on a computer`() = runDesktopComposeUiTest(width = 1280, height = 820) {
        val ui = started()
        val month = LocalDate.now().toString().take(7)
        Budget.set(model.store, true, "groceries", month, 1_500_00)
        Budget.set(model.store, true, "health", month, 2_000_00)
        setContent { MoneylogApp(ui) }
        onNodeWithText("Осталось: семейное").assertIsDisplayed()
        // 742 and the family's 860 of the split receipt.
        onNodeWithText("\u2212102\u00A0₴").assertIsDisplayed()
        shot("desktop-operations-limits")
        onNodeWithText("Бюджет").performClick()
        onAllNodesWithText("Семейное").onLast().performClick()
        shot("desktop-budget")
        onNodeWithText("Ещё 1\u00A0370\u00A0₴").assertIsDisplayed()
    }

    // What the bank would tell: a purchase typed by hand before, a known shop, a new one, a cash machine.
    private fun line(id: String, amount: Long, words: String, mcc: Int = 0, days: Int = 0): BankLine {
        val at = System.currentTimeMillis() - days * 86_400_000L - id.length * 1000
        return BankLine(id, model.books.me, "my-card", at, amount, words, mcc)
    }

    private fun Ui.fromBank() {
        model.store.addBank(
            listOf(
                line("a", -1_240_00, "Супермаркет 24", 5411),
                line("bb", -1_520_00, "Заправка 7", 5541),
                line("ccc", -289_00, "Новое место", 5999, days = 1),
                line("dddd", -2_000_00, "Банкомат", 6011, days = 1),
            ),
        )
    }

    @Test
    fun `purchases from the bank are sorted with taps`() = phone { ui ->
        ui.fromBank()
        onNodeWithText("Операции").performClick()
        shot("phone-operations-bank")
        onNodeWithText("Разобрать 4 покупки из банка").performClick()
        shot("phone-inbox")
        onNodeWithText("Это она").performClick()
        onNodeWithText("Авто, моё").performClick()
        onNodeWithText("Моя карта → Наличные").performScrollTo().performClick()
        waitForIdle()
        assertEquals(1, ui.inbox.size)
        shot("phone-inbox-recorded")
        assertEquals(29_310_00L - 1_520_00 - 2_000_00, ui.books.balance(ui.books.account("my-card")!!))
        onNodeWithText("Вернуть").performClick()
        waitForIdle()
        assertEquals(2, ui.inbox.size)
        onNodeWithText("Что это было?").performScrollTo().performClick()
        shot("phone-inbox-new")
        onNodeWithText("Дом").performClick()
        onNodeWithText("Записать").performClick()
        waitForIdle()
        assertEquals(listOf("Банкомат"), ui.inbox.map { it.line.description })
        onNodeWithText("Не нужно").performClick()
        onNodeWithText("Всё разобрано.").assertIsDisplayed()
    }

    /** On the person's phone it lay over the buttons of the last purchase in sight. */
    @Test
    fun `what was recorded is said beside the buttons and not over them`() = phone { ui ->
        model.store.addBank((1..9).map { line("x$it", -100_00L * it, "Место $it", 5814) })
        ui.go(Tab.OPERATIONS)
        ui.sorting = true
        onAllNodesWithText("Кафе, моё").onFirst().performClick()
        waitForIdle()
        shot("phone-notice")
        val notice = onNodeWithText("Записано").getBoundsInRoot()
        for (text in listOf("Не нужно", "Иначе", "Кафе, моё")) {
            val all = onAllNodesWithText(text)
            for (i in all.fetchSemanticsNodes().indices) assertTrue(text, all[i].getBoundsInRoot().bottom <= notice.top)
        }
        assertTrue(onAllNodesWithText("Операции").onLast().getBoundsInRoot().top >= notice.bottom)
    }

    @Test
    fun `a cancelled purchase and an income that is not shared`() = phone { ui ->
        model.store.addBank(
            listOf(line("aa", -5_034_00, "Топливо", 5541), line("b", 1_023_58, "Скасування. Топливо", 5541), line("ccc", 800_00, "Друг", 4829)),
        )
        ui.go(Tab.OPERATIONS)
        ui.sorting = true
        shot("phone-inbox-refund")
        val month = LocalDate.now().toString().take(7)
        val car = Operations.spent(ui.books, Scope.MINE, month, "car")
        onNodeWithText("Авто, моё").performScrollTo().performClick()
        onNodeWithText("Возврат: Авто, моё").performScrollTo().performClick()
        waitForIdle()
        assertEquals(car + 4_010_42, Operations.spent(ui.books, Scope.MINE, month, "car"))
        onNodeWithText("Что это было?").performClick()
        onNodeWithText("Другой").performClick()
        val before = ui.books.claim(Claim.PLEDGE, ui.books.me)
        onNodeWithText("Доля в семью 40%").performScrollTo().assertIsOn()
        shot("phone-income-shared")
        onNodeWithText("Доля в семью 40%").performClick()
        onNodeWithText("Доля в семью 40%").assertIsOff()
        shot("phone-income-mine")
        onNodeWithText("Записать").performClick()
        waitForIdle()
        assertEquals(before, ui.books.claim(Claim.PLEDGE, ui.books.me))
        assertTrue(ui.inbox.isEmpty())
        ui.go(Tab.ENTRY)
        onNodeWithText("Доход").performClick()
        onNodeWithText("Возврат покупки").performClick()
        shot("phone-refund")
    }

    @Test
    fun `money from someone of the family is no income`() = phone { ui ->
        model.store.addBank(listOf(line("a", 5_000_00, "Від: Марія", 4829)))
        val income = Budget(ui.books, false, LocalDate.now().toString().take(7)).usualIncome
        val card = ui.books.balance(ui.books.account("my-card")!!)
        ui.go(Tab.OPERATIONS)
        ui.sorting = true
        onNodeWithText("Что это было?").performClick()
        onNodeWithText("Не доход").performClick()
        onNodeWithText("Доля в семью 40%").assertDoesNotExist()
        onNodeWithText("Maria").performScrollTo().performClick()
        shot("phone-handed")
        onNodeWithText("Записать").performClick()
        waitForIdle()
        assertEquals(card + 5_000_00, ui.books.balance(ui.books.account("my-card")!!))
        assertEquals(income, Budget(ui.books, false, LocalDate.now().toString().take(7)).usualIncome)
        ui.sorting = false
        shot("phone-handed-list")
        onNodeWithText("Не доход, Maria, Моя карта", substring = true).assertIsDisplayed()
        // The next one from her waits with the answer.
        model.store.addBank(listOf(line("bb", 700_00, "Від: Марія", 4829)))
        ui.sorting = true
        onNodeWithText("Не доход: Maria").performClick()
        waitForIdle()
        assertTrue(ui.inbox.isEmpty())
    }

    @Test
    fun `purchases from the bank on a computer`() = runDesktopComposeUiTest(width = 1280, height = 820) {
        val ui = started()
        ui.fromBank()
        setContent { MoneylogApp(ui) }
        onNodeWithText("Разобрать: 4").performClick()
        shot("desktop-inbox")
        onNodeWithText("Это она").assertIsDisplayed()
        onNodeWithText("Операции").performClick()
        onNodeWithText("Это она").assertDoesNotExist()
    }

    @Test
    fun `a computer shows the table and records from one line`() = runDesktopComposeUiTest(width = 1280, height = 820) {
        val ui = started()
        setContent { MoneylogApp(ui) }
        onNodeWithText("Супермаркет").assertIsDisplayed()
        shot("desktop-operations")
        onAllNodes(hasSetTextAction()).fetchSemanticsNodes().let { assertEquals(3, it.size) }
        ui.entry = ui.entry.copy(amount = "95", category = "cafe", whose = Whose.MINE)
        onNodeWithText("Записать").performClick()
        waitForIdle()
        assertEquals(2, ui.books.operations.count { t -> t.lines.any { it.amount == 95_00L } })
        onAllNodes(hasContentDescription("Доход, Перевод")).onFirst().performClick()
        shot("desktop-full-entry")
    }

    @Test
    fun `dark and Ukrainian`() = phone { ui ->
        ui.model.theme = "dark"
        ui.model.language = "uk"
        onNodeWithText("Введи суму").assertIsDisplayed()
        shot("phone-dark-uk")
    }

    /** Every text on the screen that was cut short, or runs out of its place. */
    private fun ComposeUiTest.cut(): List<String> {
        waitForIdle()
        return onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { n ->
                val found = mutableListOf<TextLayoutResult>()
                n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
                val t = found.firstOrNull() ?: return@mapNotNull null
                // hasVisualOverflow says yes to a rounded pixel too.
                val wide = (0 until t.lineCount).any { t.isLineEllipsized(it) || t.getLineRight(it) - t.getLineLeft(it) > t.size.width + 1 }
                val high = t.multiParagraph.didExceedMaxLines || t.multiParagraph.height > t.size.height + 1
                t.layoutInput.text.text.takeIf { wide || high }
            }
    }

    /** [fits], and no word goes on in the next line. */
    private fun ComposeUiTest.whole(name: String) {
        fits(name)
        val broken = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { n ->
                val found = mutableListOf<TextLayoutResult>()
                n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
                val t = found.firstOrNull() ?: return@mapNotNull null
                val text = t.layoutInput.text.text
                text.takeIf { (0 until t.lineCount - 1).any { line -> t.getLineEnd(line).let { text[it - 1].isLetter() && text[it].isLetter() } } }
            }
        assertEquals("$name: broken", emptyList<String>(), broken)
    }

    /** The first day of monobank's purchases: any day, now and later, in every language. */
    @Test
    fun `monobank from a chosen day`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().bankSince(language)
    }

    private fun bankSince(language: String) = madeUpBank { bankSince(Words.of(language).also { model.language = language }, language) }

    /** A line of the made-up bank: how many hours ago, how much, and the shop. */
    private class Told(val hours: Int, val amount: Long, val shop: String, val mcc: Int = 5411)

    /** monobank with one card, which has [lines] on it, and [limit] of the bank's own money. */
    private fun madeUpBank(lines: List<Told> = emptyList(), opening: Long = 0, limit: Long = 0, jars: String = "[]", test: () -> Unit) {
        val now = System.currentTimeMillis() / 1000
        var sum = opening + limit
        val told = lines.sortedByDescending { it.hours }.mapIndexed { i, l ->
            sum += l.amount
            val at = now - l.hours * 3600
            at to """{"id":"l$i","time":$at,"description":"${l.shop}","mcc":${l.mcc},"amount":${l.amount},"balance":$sum}"""
        }
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/personal/") { x ->
            val text = if ("client-info" in x.requestURI.path) {
                """{"accounts":[{"id":"a","type":"black","currencyCode":980,"maskedPan":["444111******1234"],"balance":$sum,"creditLimit":$limit}],"jars":$jars}"""
            } else {
                val (from, to) = x.requestURI.path.split('/').takeLast(2).map { it.toLong() }
                told.filter { it.first in from..to }.asReversed().joinToString(",", "[", "]") { it.second }
            }.toByteArray()
            x.sendResponseHeaders(200, text.size.toLong())
            x.responseBody.use { it.write(text) }
        }
        http.start()
        try {
            bank = "http://127.0.0.1:${http.address.port}"
            test()
        } finally {
            http.stop(0)
        }
    }

    /** With the lock on nothing is shown before the phone's own question is answered. */
    @Test
    fun `the app behind the phone's lock`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().locked(language)
    }

    private fun locked(language: String) = runDesktopComposeUiTest(width = 360, height = 760) {
        val w = Words.of(language).also { model.language = language }
        val ui = started()
        setContent { MoneylogApp(ui) }
        ui.go(Tab.SETTINGS)
        holder = false
        onNodeWithText(w.guard.on).performScrollTo().performClick()
        assertFalse("someone else", model.guarded)
        holder = true
        onNodeWithText(w.guard.on).performClick()
        onNodeWithText(w.guard.off).assertIsDisplayed()
        fits("phone-$language-guard")

        // The next start, in other hands first.
        val next = Ui(model, host)
        assertTrue(next.locked)
        holder = false
        next.unlock()
        assertTrue(next.locked)
        ui.lock()
        waitForIdle()
        onNodeWithText(w.guard.closed).assertIsDisplayed()
        onNodeWithText(w.settings).assertDoesNotExist()
        fits("phone-$language-locked")
        holder = true
        onNodeWithText(w.guard.open).performClick()
        onNodeWithText(w.guard.off).performScrollTo().performClick()
        assertFalse(model.guarded)
        // A phone with no lock of its own cannot ask.
        model.guarded = true
        holder = null
        Ui(model, host).let {
            it.unlock()
            assertFalse(it.locked)
        }
    }

    /** Clear lines are shown first, one is left out, the rest is recorded with one button and can be taken back. */
    @Test
    fun `clear lines all at once`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().clear(language)
    }

    private fun clear(language: String) {
        val lines = (1..6).map { Told(it * 20, -(300_00L + it * 1234), "Супермаркет") } +
            listOf(Told(30, -95_00, "Кофейня", 5814), Told(55, -12_000_00, "Ноутбуки", 5732), Told(9, 20_000_00, "Зарплата", 4829))
        madeUpBank(lines, opening = 90_000_00) { clear(Words.of(language).also { model.language = language }, language) }
    }

    private fun clear(w: Words, language: String) = runDesktopComposeUiTest(width = 360, height = 1900) {
        started()
        // Of a split receipt nobody knows; the last ones there were shared.
        for (sum in listOf("410", "385", "502")) {
            val e = Entry(LocalDate.now().toString(), Mode.EXPENSE, sum, category = "groceries", whose = Whose.SHARED, source = Source.From("my-card"))
            checkNotNull(model.record(e.copy(party = "Супермаркет")))
        }
        model.bank.connect("made up")
        model.bank.link("a", "my-card", System.currentTimeMillis() / 1000 - 200 * 3600)
        val ui = Ui(model, host)
        setContent { MoneylogApp(ui) }
        ui.go(Tab.OPERATIONS)
        ui.sorting = true
        assertEquals(9, ui.inbox.size)
        onNodeWithText(w.clear.count(6)).assertIsDisplayed()
        fits("bank-$language-clear")
        onNodeWithText(w.clear.show).performClick()
        onNodeWithText(w.clear.record(6)).assertIsDisplayed()
        fits("bank-$language-clear-list")
        onAllNodesWithText("Супермаркет").onFirst().performClick()
        val before = model.books.operations.size
        onNodeWithText(w.clear.record(5)).performClick()
        waitForIdle()
        assertEquals(4, ui.inbox.size)
        onNodeWithText(w.clear.recorded(5)).assertIsDisplayed()
        onNodeWithText(w.undo).performClick()
        waitForIdle()
        assertEquals(9 to before, ui.inbox.size to model.books.operations.size)
    }

    /** Jars of savings: one becomes a new account of the family, and what the card puts in is a transfer to it. */
    @Test
    fun `the bank's jars`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().jars(language)
    }

    private fun jars(language: String) {
        val jars = """[{"id":"j1","title":"На отпуск","currencyCode":980,"balance":1250000,"goal":5000000},
            {"id":"j2","title":"Ремонт","currencyCode":980,"balance":830050}]"""
        val lines = listOf(Told(20, -500_00, "Поповнення «Ремонт»", 4829), Told(5, 900_00, "Часткове зняття банки «Ремонт»", 4829))
        madeUpBank(lines, opening = 30_000_00, jars = jars) { jars(Words.of(language).also { model.language = language }, language) }
    }

    private fun jars(w: Words, language: String) = runDesktopComposeUiTest(width = 360, height = 1900) {
        model.start(w, "Alex", 40, "Maria")
        model.guide.close()
        model.bank.connect("made up")
        model.bank.link("a", "my-card", System.currentTimeMillis() / 1000 - 70 * 3600)
        val ui = Ui(model, host)
        setContent { MoneylogApp(ui) }
        ui.go(Tab.SETTINGS)
        onNodeWithText(w.jar.holds(w.money(8300_50, Currency.BASE))).performScrollTo().assertIsDisplayed()
        onAllNodesWithText(w.pickAccount).onLast().performScrollTo().performClick()
        fits("bank-$language-jar")
        onNodeWithText(w.jar.ofFamily).performScrollTo().performClick()
        waitForIdle()
        val made = model.books.accounts.single { it.name == "Ремонт" }
        assertEquals(model.books.family to 8300_50L, made.book to model.books.balance(made))
        onNodeWithText(w.jar.isHere("Ремонт", w.money(8300_50, Currency.BASE))).performScrollTo().assertIsDisplayed()
        fits("bank-$language-jars")
        ui.go(Tab.OPERATIONS)
        ui.sorting = true
        // More than the family owes: it stays its money, and the card says so.
        onNodeWithText("Ремонт → ${w.myCard}").assertIsDisplayed()
        onNodeWithText(w.between.handedOver(null, w.money(900_00, Currency.BASE))).assertIsDisplayed()
        onNodeWithText("${w.myCard} → Ремонт").assertIsDisplayed()
        fits("bank-$language-jar-sort")
        onNodeWithText("Ремонт → ${w.myCard}").performClick()
        waitForIdle()
        assertEquals(900_00L, model.books.claim(Claim.BORROW, model.books.me))
        assertEquals("they were in that sum", 8300_50L, model.books.balance(made))
        ui.go(Tab.FAMILY)
        fits("bank-$language-held")
    }

    /** What is here and what is at the bank, and where the difference comes from. */
    @Test
    fun `a balance beside the bank's`() {
        for (language in listOf("ru", "uk", "en")) ScreensTest().compared(language)
    }

    private fun compared(language: String) {
        val lines = listOf(
            Told(50, -1240_00, "Супермаркет"),
            Told(30, -320_50, "Заправка", 5541),
            Told(28, -450_00, "Аптека", 5912),
            Told(3, -89_00, "Кофе", 5814),
        )
        madeUpBank(lines, opening = 29_800_00, limit = 10_000_00) { compared(Words.of(language).also { model.language = language }, language) }
    }

    private fun compared(w: Words, language: String) = runDesktopComposeUiTest(width = 360, height = 1900) {
        ago = 60 * 3_600_000L
        model.start(w, "Alex", 40, "Maria")
        model.guide.close()
        Accounts.count(model.store, model.books.account("my-card")!!, 30_000_00, Rate.BASE, LocalDate.now().minusDays(3).toString())
        ago = 0
        model.bank.connect("made up")
        model.bank.link("a", "my-card", System.currentTimeMillis() / 1000 - 70 * 3600)
        val ui = Ui(model, host)
        fun line(shop: String) = ui.inbox.single { it.line.description == shop }
        ui.recordFromBank((line("Супермаркет").guess as Guess.New).entry)
        ui.recordFromBank((line("Заправка").guess as Guess.New).entry)
        val fuel = Entry.of(model.books.operations.single { it.party == "Заправка" }.let { model.books.operation(it.id) }, model.books)!!
        checkNotNull(model.record(fuel.copy(amount = "300")))
        model.skip(line("Аптека").line)
        ui.notice = null
        setContent { MoneylogApp(ui) }

        ui.go(Tab.ACCOUNTS)
        val check = model.check(model.books.account("my-card")!!)!!
        assertEquals(200_00L + 20_50 + 450_00 + 89_00, check.by)
        onNodeWithText(w.check.differs(w.money(check.afterSorting, Currency.BASE)), substring = true).assertIsDisplayed()
        fits("bank-$language-differs")
        onAllNodesWithText(w.myCard).onFirst().performClick()
        onNodeWithText(w.check.compare).performScrollTo().performClick()
        onNodeWithText(w.check.by(w.money(check.by, Currency.BASE), more = true)).assertIsDisplayed()
        for (why in listOf(Why.WAITING, Why.SKIPPED, Why.SUM, Why.START)) onNodeWithText(w.check.why(why)).assertIsDisplayed()
        onNodeWithText(w.check.lent(w.money(10_000_00, Currency.BASE))).assertIsDisplayed()
        fits("bank-$language-check")
        val before = model.books.operations
        onNodeWithText(w.check.sort).performScrollTo().performClick()
        waitForIdle()
        assertTrue(ui.sorting)
        assertSame("looking changes nothing", before, model.books.operations)
    }

    private fun bankSince(w: Words, language: String) = runDesktopComposeUiTest(width = 360, height = 1900) {
        started()
        Accounts.count(model.store, model.books.account("my-card")!!, 30_000_00, Rate.BASE, LocalDate.now().toString())
        model.bank.connect("made up")
        val ui = Ui(model, host)
        setContent { MoneylogApp(ui) }
        ui.go(Tab.SETTINGS)
        val today = LocalDate.now()
        fun first() = java.time.Instant.ofEpochSecond(model.bank.state.links.single().since).atZone(ZoneId.systemDefault()).toLocalDate()
        onNodeWithText(w.pickAccount).performScrollTo().performClick()
        onAllNodesWithText(w.myCard).onLast().performScrollTo().performClick()
        fits("bank-$language-new")
        onNodeWithText(w.done).performScrollTo().performClick()
        waitForIdle()
        assertEquals(today.withDayOfMonth(1), first())

        // Another day for an account that is connected: months back in the calendar.
        onNodeWithText(w.change).performScrollTo().performClick()
        fun near() = onAllNodesWithText(w.yesterday).fetchSemanticsNodes().size + onAllNodesWithText(w.today).fetchSemanticsNodes().size
        val near = near()
        onNodeWithText(w.nearDay(today.withDayOfMonth(1).toString())).performScrollTo().performClick()
        // A statement begins on any day: yesterday is no likelier than another.
        assertEquals(near, near())
        repeat(5) { onNodeWithContentDescription("‹").performClick() }
        fits("bank-$language-day")
        onNodeWithText("20").performClick()
        val day = today.minusMonths(5).withDayOfMonth(20)
        waitForIdle()
        onNodeWithText(w.sinceEarlier).performScrollTo().assertIsDisplayed()
        onNodeWithText(w.olderAndBalance).performScrollTo().assertIsDisplayed()
        fits("bank-$language-earlier")
        onNodeWithText(w.done).performScrollTo().performClick()
        waitForIdle()
        assertEquals(day, first())
        onNodeWithText(w.sinceDay(w.day(day.toString())), substring = true).performScrollTo().assertIsDisplayed()
        fits("bank-$language-loading")

        // Opening it and tapping Done changes nothing, and a later day takes nothing away.
        val link = model.bank.state.links.single()
        assertTrue(link.isLoading)
        onNodeWithText(w.change).performScrollTo().performClick()
        onNodeWithText(w.done).performScrollTo().performClick()
        waitForIdle()
        assertEquals(link, model.bank.state.links.single())
        onNodeWithText(w.change).performScrollTo().performClick()
        onNodeWithText(w.today).performScrollTo().performClick()
        waitForIdle()
        onNodeWithText(w.sinceLater).performScrollTo().assertIsDisplayed()
    }

    private fun ComposeUiTest.fits(name: String) {
        shot(name)
        assertEquals("$name: cut", emptyList<String>(), cut())
    }

    private fun guide(w: Words, language: String) {
        runDesktopComposeUiTest(width = 360, height = 2600) {
            started()
            val ui = Ui(model, host)
            setContent { MoneylogApp(ui) }
            model.guide.open()
            fits("phone-$language-guide-1")
            onNodeWithText(w.next).performClick()
            fits("phone-$language-guide-2")
            onNodeWithText(w.euros).performClick()
            fits("phone-$language-guide-euros")
            onNodeWithText(w.saveChange).performScrollTo().performClick()
            onNodeWithText(w.next).performClick()
            fits("phone-$language-guide-3")
            onNodeWithText(w.startUsing).performClick()
            waitForIdle()
            assertEquals(null, ui.guide)
        }
    }

    private fun every(language: String) {
        model.language = language
        val w = Words.of(language)
        runDesktopComposeUiTest(width = 360, height = 760) {
            val ui = Ui(model, host)
            setContent { MoneylogApp(ui) }
            fits("phone-$language-welcome")
        }
        val own = ScreensTest()
        own.model.language = language
        own.guide(w, language)
        runDesktopComposeUiTest(width = 360, height = 760) {
            val ui = started()
            setContent { MoneylogApp(ui) }
            fits("phone-$language-entry")
            ui.entry = ui.entry.copy(amount = "12345,5", category = "cafe", whose = Whose.SHARED)
            fits("phone-$language-shared")
            ui.entry = ui.entry.copy(own = "100,5", whose = Whose.SPLIT)
            fits("phone-$language-split")
            ui.entry = Entry(ui.entry.date, Mode.INCOME, "12345,5", category = "salary", source = Source.From("my-card"))
            fits("phone-$language-income")
            ui.entry = ui.entry.copy(sharing = false)
            fits("phone-$language-income-mine")
            ui.entry = ui.entry.asCame(Came.REFUND).copy(category = "car")
            fits("phone-$language-refund")
            ui.entry = ui.entry.asCame(Came.HANDED)
            fits("phone-$language-handed")
            ui.entry = Entry(ui.entry.date, Mode.TRANSFER, "4400", source = Source.From("my-card"), target = "envelope-usd", received = "100")
            fits("phone-$language-transfer")
            ui.go(Tab.OPERATIONS)
            shot("phone-$language-operations")
            ui.go(Tab.FAMILY)
            fits("phone-$language-family")
            val usd = Source.From("envelope-usd")
            checkNotNull(model.record(Entry(LocalDate.now().toString(), Mode.INCOME, "100", category = "salary", source = usd, rate = "41,5")))
            ui.go(Tab.ACCOUNTS)
            fits("phone-$language-accounts")
            onNodeWithText(w.myCard).performClick()
            fits("phone-$language-account")
            onNodeWithText(w.closeAccount).performClick()
            model.store.save(Account("savings", ui.books.me, "Savings", AccountType.DEPOSIT, order = 9))
            checkNotNull(model.record(Entry(ui.entry.date, Mode.TRANSFER, "100000", source = Source.From("my-cash"), target = "savings")))
            onNodeWithText("Savings").performClick()
            onNodeWithText(w.planInterest).performScrollTo().performClick()
            onAllNodes(hasSetTextAction()).onFirst().performTextInput("14")
            fits("phone-$language-interest")
            onNodeWithText(w.schedule).performScrollTo().performClick()
            waitForIdle()
            assertEquals(2, ui.books.planned.size)
        }
    }

    @Test
    fun `everything fits in Russian`() = every("ru")

    @Test
    fun `everything fits in Ukrainian`() = every("uk")

    @Test
    fun `everything fits in English`() = every("en")

    @Test
    fun `the budget and the settings fit in every language`() {
        for ((code, _) in Words.languages) {
            val own = ScreensTest()
            own.model.language = code
            own.settings(code)
        }
    }

    private fun settings(language: String) {
        runDesktopComposeUiTest(width = 360, height = 5200) {
            val ui = started()
            for ((c, sum) in listOf("cafe" to 1_000_00L, "car" to 1_100_00L)) Budget.set(model.store, false, c, YearMonth.now().toString(), sum)
            setContent { MoneylogApp(ui) }
            ui.go(Tab.SETTINGS)
            fits("phone-$language-settings")
            ui.go(Tab.BUDGET)
            fits("phone-$language-limits")
            onNodeWithText(Words.of(language).plan).performClick()
            fits("phone-$language-plan")
            onNodeWithText(Words.of(language).year).performClick()
            fits("phone-$language-year")
            val today = LocalDate.now()
            val rent = Entry(today.plusDays(3).toString(), Mode.EXPENSE, "14500", category = "home", source = Source.From("my-card"))
            model.record(rent.copy(whose = Whose.MINE, every = Every.QUARTER))
            model.record(rent.copy(whose = Whose.MINE, amount = "299", party = "Internet"))
            val due = model.books.planned.first { it.body.party.isNotEmpty() }
            model.store.save(due.copy(body = due.body.copy(first = today.minusDays(1).toString())))
            onNodeWithText(Words.of(language).payments).performClick()
            fits("phone-$language-payments")
            for (n in 1L..11L) {
                val e = Entry(today.minusMonths(n).toString(), Mode.EXPENSE, "${9000 + n * n * 170}", source = Source.From("my-card"))
                model.record(e.copy(category = "home", whose = Whose.MINE))
                model.record(e.copy(category = "salary", mode = Mode.INCOME, amount = "${31000 - n * 900}"))
            }
            onNodeWithText(Words.of(language).charts).performClick()
            fits("phone-$language-charts")
            ui.payment = model.coming.due.single()
            fits("phone-$language-payment")
            ui.payment = null
            ui.entry = rent.copy(date = today.toString(), every = Every.QUARTER)
            ui.go(Tab.ENTRY)
            onNodeWithText(Words.of(language).today).performClick()
            fits("phone-$language-repeat")
        }
        runDesktopComposeUiTest(width = 1280, height = 820) {
            setContent { MoneylogApp(Ui(model, host)) }
            fits("desktop-$language")
        }
        runDesktopComposeUiTest(width = 1280, height = 1100) {
            val ui = Ui(model, host)
            setContent { MoneylogApp(ui) }
            ui.budgetPart = BudgetPart.PLAN
            ui.planMonth = null
            ui.go(Tab.BUDGET)
            fits("desktop-$language-year")
        }
    }

    @Test
    fun `an English comma in a sum is not lost`() {
        model.language = "en"
        phone { ui ->
            onNodeWithText("Accounts").performClick()
            onNodeWithText("My card").performClick()
            onAllNodes(hasSetTextAction()).onLast().performTextReplacement("1,240.50")
            onNodeWithText("Save").performScrollTo().performClick()
            waitForIdle()
            assertEquals(1_240_50L, ui.books.balance(ui.books.account("my-card")!!))
            onNodeWithText("₴1,240.50").assertIsDisplayed()
        }
    }

    @Test
    fun `a folder on a NAS is connected and its code put away`() {
        val dir = Files.createTempDirectory("nas").toFile()
        phone { ui ->
            ui.go(Tab.SETTINGS)
            shot("phone-folder-form")
            val fields = onAllNodes(hasSetTextAction())
            fields[0].performTextInput("nas")
            onAllNodesWithText("Подключить")[0].performScrollTo().performClick()
            onNodeWithText("Это не похоже на адрес папки в домашней сети или https").assertIsDisplayed()
            fields[0].performTextReplacement(dir.path)
            onAllNodesWithText("Подключить")[0].performScrollTo().performClick()
            waitForIdle()
            val code = ui.folder.code
            assertEquals(null, ui.folder.problem)
            onNodeWithText("Код для других устройств").performScrollTo().assertIsDisplayed()
            shot("phone-folder")
            onNodeWithText("Скопировать").performScrollTo().performClick()
            assertEquals(code, copied)
            onNodeWithText("Готово").performScrollTo().performClick()
            onNodeWithText("Показать код").assertIsDisplayed()
            assertEquals(2, dir.list()!!.size)
        }
        dir.deleteRecursively()
    }
}
