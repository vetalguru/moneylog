package org.vetalguru.moneylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Person
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Budget
import org.vetalguru.moneylog.screens.Came
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Effect
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.Field
import org.vetalguru.moneylog.screens.Keypad
import org.vetalguru.moneylog.screens.Missing
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.Operations
import org.vetalguru.moneylog.screens.Plan
import org.vetalguru.moneylog.screens.Scope
import org.vetalguru.moneylog.screens.Source
import org.vetalguru.moneylog.screens.Whose
import org.vetalguru.moneylog.screens.Words

private const val SHOWN_CATEGORIES = 8

/** A purchase in a few taps: the sum, the category, done. */
@Composable
fun EntryScreen(
    e: Entry,
    onChange: (Entry) -> Unit,
    modifier: Modifier = Modifier,
    /** What the button says when it is not a new operation. */
    button: String? = null,
    onRecord: () -> Unit,
) {
    val ui = LocalUi.current
    val books = ui.books
    val plan = remember(e, books) { ui.model.plan(e) }
    val focus = remember { FocusRequester() }
    // A computer's keyboard types into the keypad.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val typing = Modifier.focusRequester(focus).focusable().onKeyEvent { ev ->
        val key = if (ev.type == KeyEventType.KeyDown) typedKey(ev.key, ev.utf16CodePoint) else null
        when (key) {
            null -> false
            ENTER -> true.also { onRecord() }
            else -> true.also { onChange(e.press(key)) }
        }
    }
    BoxWithConstraints(modifier) {
        // The keypad takes what is left, but never less than a thumb needs.
        val rest = maxOf(maxHeight - KEYS_AND_BUTTONS, 120.dp)
        Column(
            typing.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Head(e, onChange)
            Column(Modifier.heightIn(max = rest).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (e.mode) {
                    Mode.EXPENSE -> Expense(e, onChange, plan)
                    Mode.INCOME -> Income(e, onChange, plan)
                    Mode.TRANSFER -> Transfer(e, onChange, plan)
                }
            }
            Keys(Modifier.weight(1f)) { onChange(e.press(it)) }
            RecordButton(e, plan, button, onRecord)
        }
    }
}

/** The modes above, four rows of keys at 48 dp, the button and the gaps. */
private val KEYS_AND_BUTTONS = 340.dp

private const val ENTER = "enter"

private fun typedKey(key: Key, code: Int): String? = when (key) {
    Key.Backspace -> Entry.BACK
    Key.Enter, Key.NumPadEnter -> ENTER
    Key.Delete -> Entry.CLEAR
    else -> when (val c = code.toChar()) {
        in '0'..'9', '+', '=' -> c.toString()
        ',', '.' -> ","
        else -> null
    }
}

/** The day of an operation; any day before today can be picked too. */
@Composable
internal fun DayButton(date: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        LocalUi.current.words.nearDay(date),
        modifier.clip(RoundedCornerShape(12.dp)).background(p.line).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        color = p.ink,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

@Composable
private fun Head(e: Entry, onChange: (Entry) -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    var picking by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        for ((mode, name) in listOf(Mode.EXPENSE to ui.words.expense, Mode.INCOME to ui.words.income, Mode.TRANSFER to ui.words.transfer)) {
            val on = e.mode == mode
            Text(
                name,
                Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Tab) {
                    onChange(ui.model.inMode(e, mode))
                }.padding(horizontal = 6.dp, vertical = 8.dp),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (on) p.ink else p.mute,
                textDecoration = if (on) TextDecoration.Underline else null,
                maxLines = 1,
            )
        }
        Spacer(Modifier.weight(1f))
        DayButton(e.date) { picking = true }
    }
    if (picking) {
        val repeat = { x: Every -> onChange(e.copy(every = x)) }
        DayPicker(
            e.date,
            { picking = false },
            e.every,
            repeat.takeIf { e.id == null && e.lines.isEmpty() && !e.refund },
            recent = true,
        ) {
            onChange(e.copy(date = it))
            picking = false
        }
    }
}

@Composable
private fun Sum(e: Entry, onChange: (Entry) -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val sign = e.currency(ui.books).sign
    val text = ui.words.number(Keypad.pretty(e.amount).ifEmpty { "0" })
    val sum = ui.words.signed(text, sign)
    Text(
        sum,
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(e.copy(field = Field.AMOUNT)) }.semantics {
            contentDescription = sum
        },
        fontSize = if (text.length > 12) 34.sp else 52.sp,
        lineHeight = 58.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        color = if (e.amount.isEmpty()) p.mute else p.ink,
        maxLines = 1,
        overflow = TextOverflow.StartEllipsis,
    )
}

@Composable
private fun Hint(e: Entry, onChange: (Entry) -> Unit, text: String) {
    val ui = LocalUi.current
    var writing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (text.isNotEmpty()) Quiet(text, Modifier.weight(1f, fill = false))
        val label = e.party.ifEmpty { "+ " + ui.words.note.lowercase() }
        Text(
            label,
            Modifier.clip(RoundedCornerShape(10.dp)).background(LocalPalette.current.line).clickable(role = Role.Button) { writing = true }
                .padding(horizontal = 10.dp, vertical = 5.dp).widthIn(max = 160.dp),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (writing) {
        Sheet({ writing = false }, ui.words.note) {
            Input(e.party, { onChange(e.copy(party = it)) }, "", onDone = { writing = false })
            // Places from before: a tap instead of typing.
            val known =
                remember(ui.books) {
                    ui.books.operations.asSequence().map { it.party }.filter { it.isNotEmpty() }.distinct().take(8).toList()
                }
            Tiles(known, 2) { name, m ->
                Choice(name, name == e.party, {
                    onChange(e.copy(party = name))
                    writing = false
                }, m)
            }
            BigButton(ui.words.done, { writing = false })
        }
    }
}

@Composable
private fun ColumnScope.Expense(e: Entry, onChange: (Entry) -> Unit, plan: Plan) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    Sum(e, onChange)
    Hint(e, onChange, spentHint(e, ui.books, w))
    Segments(
        listOf(Whose.MINE to w.mine, Whose.SHARED to w.shared, Whose.SPLIT to w.split),
        e.whose,
        { onChange(e.borneBy(it)) },
        color = {
            when (it) {
                Whose.MINE -> p.mine
                Whose.SHARED -> p.shared
                Whose.SPLIT -> null
            }
        },
    )
    if (e.whose == Whose.SPLIT) SplitParts(e, onChange)
    val tone = if (e.whose == Whose.MINE) p.mineText else p.sharedText
    val soft = if (e.whose == Whose.MINE) p.mineSoft else p.sharedSoft
    Categories(e, income = false, tone, soft) { onChange(ui.model.pickCategory(e, it)) }
    Sources(e, onChange)
    if (e.needsRate(ui.books)) RateRow(e, onChange)
    if ((plan as? Plan.Not)?.missing == Missing.NOT_YOURS) Quiet(w.missing(Missing.NOT_YOURS), color = p.bad)
}

private fun spentHint(e: Entry, books: Books, w: Words): String {
    val category = e.category ?: return ""
    val scope = if (e.whose == Whose.MINE) Scope.MINE else Scope.SHARED
    val month = e.date.take(7)
    val name = Catalog.name(books, category)
    val spent = Operations.spent(books, scope, month, category)
    val limit = Budget(books, scope == Scope.SHARED, month).limitWithRest(category) ?: return w.spentOn(name, w.money(spent))
    // What is typed counts already: the line answers "can I".
    val typed = if (e.id == null && e.currency(books) == Currency.BASE && e.whose != Whose.SPLIT) e.total(books) ?: 0 else 0
    val left = limit - spent - typed
    return if (left >= 0) w.leftOn(name, w.money(left), w.money(limit)) else w.overOn(name, w.money(-left))
}

@Composable
private fun SplitParts(e: Entry, onChange: (Entry) -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val c = e.currency(ui.books)
    val total = e.total(ui.books) ?: 0
    val own = Amounts.parse(e.own, c) ?: 0
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberBox(w.familyPart, w.money(maxOf(total - own, 0), c), false, p.sharedText, p.sharedSoft) {
            onChange(e.copy(field = Field.AMOUNT))
        }
        NumberBox(w.myPart, w.box(e.own, c), e.field == Field.OWN, p.mineText, p.mineSoft) {
            onChange(e.copy(field = Field.OWN))
        }
    }
}

private fun Words.box(typed: String, c: Currency) = signed(number(Keypad.pretty(typed).ifEmpty { "0" }), c.sign)

/** A number the keypad can type into. */
@Composable
private fun RowScope.NumberBox(label: String, value: String, active: Boolean, tone: Color, soft: Color, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(soft)
            .border(2.dp, if (active) tone else Color.Transparent, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tone)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun RateRow(e: Entry, onChange: (Entry) -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    Row {
        val text = ui.words.rateIs(ui.words.number(e.rate).ifEmpty { "?" }, e.currency(ui.books).sign)
        NumberBox(ui.words.rate, text, e.field == Field.RATE, p.ink, p.card) { onChange(e.copy(field = Field.RATE)) }
    }
}

@Composable
private fun Categories(e: Entry, income: Boolean, tone: Color, soft: Color, onPick: (String) -> Unit) {
    val ui = LocalUi.current
    val all = Catalog.categories(ui.books, income)
    var more by remember { mutableStateOf(false) }
    val few = all.size <= SHOWN_CATEGORIES
    // The last tile opens the rest. The chosen one is always in sight.
    val short = all.take(SHOWN_CATEGORIES - 1).let { s ->
        if (e.category == null || s.any { it.id == e.category }) s else s.dropLast(1) + all.filter { it.id == e.category }
    }
    val shown = if (few || more) all else short
    Tiles(if (few) shown else shown + null, 4) { c, m ->
        if (c != null) {
            Choice(c.name, c.id == e.category, { onPick(c.id) }, m, tone, soft, c.icon ?: "other", minHeight = 62.dp)
        } else {
            val text = if (more) "−" else "+ ${all.size - short.size}"
            Choice(text, false, { more = !more }, m.semantics { contentDescription = ui.words.categories }, minHeight = 62.dp)
        }
    }
}

/** The accounts in a row that scrolls, then the people whose accounts are not here. */
@Composable
private fun Sources(e: Entry, onChange: (Entry) -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (a in if (e.mode == Mode.EXPENSE) Catalog.paying(ui.books, e) else Catalog.sources(ui.books)) {
            val s = Source.From(a.id)
            val mine = a.book == ui.books.mine
            Choice(a.name, e.source == s, {
                onChange(ui.model.pickSource(e, s))
            }, Modifier.widthIn(min = 82.dp, max = 120.dp), if (mine) p.mineText else p.sharedText, if (mine) p.mineSoft else p.sharedSoft)
        }
        for (person in ui.books.people.filter { it.id != ui.books.mine && e.came == Came.INCOME }) {
            Someone(person, e, onChange, Modifier.widthIn(min = 82.dp, max = 120.dp))
        }
    }
}

@Composable
private fun Someone(person: Person, e: Entry, onChange: (Entry) -> Unit, modifier: Modifier) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val s = Source.Someone(person.id)
    Choice(person.name, e.source == s, {
        val whose = if (e.whose == Whose.MINE) Whose.SHARED else e.whose
        onChange(ui.model.pickSource(e, s).copy(whose = whose))
    }, modifier, p.sharedText, p.sharedSoft)
}

@Composable
private fun ColumnScope.Income(e: Entry, onChange: (Entry) -> Unit, plan: Plan) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    Sum(e, onChange)
    Hint(e, onChange, "")
    Segments(listOf(Came.INCOME to w.income, Came.REFUND to w.refund, Came.HANDED to w.notIncome), e.came, { onChange(e.asCame(it)) })
    if (e.refund) return Refund(e, onChange)
    if (e.handed) return Handed(e, onChange)
    val someone = e.source as? Source.Someone
    if (someone == null) Categories(e, income = true, p.mineText, p.mineSoft) { onChange(e.copy(category = it)) }
    Sources(e, onChange)
    if (e.needsRate(ui.books)) RateRow(e, onChange)
    ShareTick(e, onChange, plan)
    if (someone != null) {
        Quiet(w.commonAccount)
        AccountTiles(hryvnias(ui.books).filter { it.book == ui.books.family }, e.target) { onChange(e.copy(target = it)) }
    }
}

/** Whether the family gets its share. On from the start: only what was not earned is left out of it. */
@Composable
private fun ShareTick(e: Entry, onChange: (Entry) -> Unit, plan: Plan) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val percent = e.share(ui.books)
    if (percent == 0) return
    val shared = (plan as? Plan.Ready)?.effect as? Effect.Shared
    val below = when {
        !e.sharing -> w.nothingShared
        shared != null -> w.sharedOut(w.money(shared.toFamily), w.money(shared.left))
        else -> ""
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.card)
            .toggleable(e.sharing, role = Role.Checkbox) { onChange(e.copy(sharing = it)) }
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(if (e.sharing) p.shared else Color.Transparent)
                .border(2.dp, if (e.sharing) p.shared else p.mute, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) { if (e.sharing) LineIcon("check", Color.White, size = 18.dp) }
        Column(Modifier.weight(1f)) {
            Text(w.shareFor(percent), fontWeight = FontWeight.SemiBold)
            if (below.isNotEmpty()) Quiet(below)
        }
    }
}

/** A shop gave money back: it lowers what was spent, mine or the family's. */
@Composable
private fun Refund(e: Entry, onChange: (Entry) -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val common = e.sourceAccount(ui.books)?.book == ui.books.family
    val mine = e.whose == Whose.MINE && !common
    if (!common) {
        Segments(listOf(Whose.MINE to w.mine, Whose.SHARED to w.shared), e.whose, { onChange(e.copy(whose = it)) }, color = {
            if (it == Whose.MINE) p.mine else p.shared
        })
    }
    Categories(e, income = false, if (mine) p.mineText else p.sharedText, if (mine) p.mineSoft else p.sharedSoft) {
        onChange(ui.model.pickCategory(e, it))
    }
    Sources(e, onChange)
    if (e.needsRate(ui.books)) RateRow(e, onChange)
}

/** Nothing was earned: only which account has more now, and from whom. */
@Composable
private fun Handed(e: Entry, onChange: (Entry) -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    Sources(e, onChange)
    if (e.sourceAccount(ui.books)?.book == ui.books.mine) {
        Quiet(w.fromWhom)
        val others: List<Person?> = ui.books.people.filter { it.id != ui.books.mine } + null
        Tiles(others, 3) { person, m ->
            val pick = { onChange(e.copy(target = person?.id)) }
            Choice(person?.name ?: w.otherGiver, e.target == person?.id, pick, m, p.mineText, p.mineSoft)
        }
    }
    if (e.needsRate(ui.books)) RateRow(e, onChange)
    Quiet(w.aboutNotIncome)
}

@Composable
private fun ColumnScope.Transfer(e: Entry, onChange: (Entry) -> Unit, plan: Plan) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val c = e.currency(ui.books)
    val to = e.targetAccount(ui.books)
    val all = Catalog.accounts(ui.books)
    val repays = e.repays(ui.books)
    Quiet(w.from)
    val from = if (repays) Catalog.paying(ui.books, e) else all
    AccountTiles(from, (e.source as? Source.From)?.account) { onChange(ui.model.pickSource(e, Source.From(it))) }
    if (repays && to?.book == ui.books.family) {
        Tiles(ui.books.people.filter { it.id != ui.books.mine }, 3) { person, m -> Someone(person, e, onChange, m) }
    }
    Quiet(w.to)
    AccountTiles(all, e.target) { onChange(ui.model.pickTarget(e, it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberBox(
            w.give,
            w.box(e.amount, c),
            e.field == Field.AMOUNT,
            p.ink,
            p.card,
        ) { onChange(e.copy(field = Field.AMOUNT)) }
        if (e.repays(ui.books)) {
            NumberBox(w.ofItInterest, w.box(e.interest, c), e.field == Field.INTEREST, p.ink, p.card) {
                onChange(e.copy(field = Field.INTEREST))
            }
        } else if (to != null && e.needsReceived(ui.books)) {
            NumberBox(
                w.receive,
                w.box(e.received, to.currency),
                e.field == Field.RECEIVED,
                p.ink,
                p.card,
            ) {
                onChange(e.copy(field = Field.RECEIVED))
            }
        }
    }
    if (e.needsRate(ui.books)) RateRow(e, onChange)
    if (e.mayReturn(ui.books)) {
        val both = listOf(false to w.between.share, true to w.between.returning)
        Segments(both, e.returnsFirst(ui.books), { onChange(e.copy(returns = it)) })
    }
    Hint(e, onChange, transferHint(e, ui.books, plan, w))
}

private fun transferHint(e: Entry, books: Books, plan: Plan, w: Words): String {
    val effect = (plan as? Plan.Ready)?.effect ?: return ""
    val to = e.targetAccount(books) ?: return ""
    val given = e.total(books) ?: return ""
    val got = Amounts.parse(e.received, to.currency) ?: 0
    val from = e.currency(books)
    val rate = when {
        !e.needsReceived(books) -> null
        from == Currency.BASE -> Keypad.rateOf(given, got, to.currency)?.let {
            w.rateIs(w.shown(it), to.currency.sign)
        }
        to.currency == Currency.BASE -> Keypad.rateOf(got, given, from)?.let { w.rateIs(w.shown(it), from.sign) }
        else -> null
    }
    return rate ?: passes(effect, w)
}

/** What a transfer changes between me and the family. */
internal fun passes(effect: Effect, w: Words): String = when (effect) {
    is Effect.Settles -> if (effect.claim == Claim.BACK) w.closesDebt(w.money(effect.amount)) else w.closesShare(w.money(effect.amount))
    is Effect.HandedOver -> w.between.handedOver(effect.settled.takeIf { it > 0 }?.let { w.money(it) }, w.money(effect.held))
    is Effect.Returned -> w.between.returned(w.money(effect.amount), effect.share.takeIf { it > 0 }?.let { w.money(it) })
    is Effect.Gift -> w.gift
    else -> ""
}

private fun Words.shown(rate: BigDecimal) = number(rate.toPlainString().replace('.', ','))

internal fun hryvnias(books: Books): List<Account> = Catalog.accounts(books).filter { it.currency == Currency.BASE }

@Composable
internal fun AccountTiles(accounts: List<Account>, chosen: String?, onPick: (String) -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    Tiles(accounts, 3) { a, m ->
        val mine = a.book == ui.books.mine
        Choice(
            a.name,
            a.id == chosen,
            {
                onPick(a.id)
            },
            m,
            if (mine) p.mineText else p.sharedText,
            if (mine) p.mineSoft else p.sharedSoft,
            below = w.money(
                ui.books.balance(a),
                a.currency,
            ),
        )
    }
}

@Composable
private fun Keys(modifier: Modifier, onKey: (String) -> Unit) {
    val rows =
        listOf(
            listOf("1", "2", "3", Entry.BACK),
            listOf("4", "5", "6", "+"),
            listOf("7", "8", "9", "="),
            listOf(Entry.CLEAR, "0", "00", ","),
        )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (row in rows) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for (k in row) KeyButton(k, Modifier.weight(1f)) { onKey(k) }
            }
        }
    }
}

@Composable
private fun KeyButton(k: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val ui = LocalUi.current
    Box(
        modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(p.card).clickable(role = Role.Button, onClick = onClick)
            .semantics { if (k == Entry.BACK) contentDescription = ui.words.delete },
        contentAlignment = Alignment.Center,
    ) {
        if (k == Entry.BACK) LineIcon("erase", p.ink) else Text(ui.words.number(k), fontSize = 23.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RecordButton(e: Entry, plan: Plan, button: String?, onRecord: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val text = when (plan) {
        is Plan.Not -> w.missing(plan.missing)
        is Plan.Ready -> button ?: when {
            // A payment on its way to be recorded has the number of its operation already.
            e.id != null -> if (ui.books.operation(e.id!!).isEmpty()) recordText(plan.effect, ui.books, w) else w.saveChange
            ui.model.isLater(e) -> w.schedule
            e.every != Every.ONCE -> w.recordAndRepeat(e.every)
            else -> recordText(plan.effect, ui.books, w)
        }
    }
    val color = when {
        (e.mode == Mode.EXPENSE || e.refund) && e.whose != Whose.MINE -> p.shared
        e.mode == Mode.TRANSFER -> p.ink
        else -> p.mine
    }
    BigButton(
        text,
        onRecord,
        color = color,
        textColor = if (e.mode ==
            Mode.TRANSFER
        ) {
            p.onInk
        } else {
            Color.White
        },
        enabled = plan is Plan.Ready,
    )
}

private fun recordText(effect: Effect, books: Books, w: Words): String = when (effect) {
    is Effect.FamilyOwesMe -> w.familyReturns(w.money(effect.amount))
    is Effect.FamilyOwes -> w.familyReturnsTo(books.person(effect.person)?.name.orEmpty(), w.money(effect.amount))
    is Effect.IOwe -> w.youReturn(w.money(effect.amount))
    else -> w.record
}
