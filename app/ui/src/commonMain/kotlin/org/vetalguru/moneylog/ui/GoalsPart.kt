package org.vetalguru.moneylog.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Base64
import org.vetalguru.moneylog.client.Goal
import org.vetalguru.moneylog.client.GoalBody
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.GoalView
import org.vetalguru.moneylog.screens.Goals
import org.vetalguru.moneylog.screens.Rates

private const val WHOLE = 100L
private const val PERCENT = 100

/** Purchases to save for, and debts to pay off. */
@Composable
internal fun GoalsPart(shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val today = LocalDate.now()
    val tone = if (shared) p.shared else p.mine
    val book = (if (shared) ui.books.family else ui.books.mine) ?: return
    val goals = remember(ui.books, shared, today) { Goals(ui.books, shared, today) }
    var open: Goal? by remember { mutableStateOf(null) }
    Title(w.goals)
    if (goals.reserved > 0) {
        val all = remember(ui.books) { Rates(ui.books).total(ui.books.accounts.filter { it.book == book && !it.closed }).first }
        Quiet(w.freeMoney(w.money((all - goals.reserved) / WHOLE * WHOLE), w.money(goals.reserved / WHOLE * WHOLE)))
    }
    for (v in goals.open) GoalCard(v, tone, first = v == goals.open.first()) { open = v.goal }
    if (goals.open.isEmpty()) {
        Card {
            Heading(w.noGoals)
            Quiet(w.noGoalsText)
        }
    }
    SmallButton(w.newGoal, {
        val order = (ui.books.goals.maxOfOrNull { it.body.order } ?: 0) + 1
        open = Goal(ui.model.store.newOperationId(), book, GoalBody("", 0, order = order))
    }, Modifier.fillMaxWidth())
    LoansPart(book, tone)
    if (goals.bought.isNotEmpty()) {
        Card {
            Heading(w.alreadyBought, color = p.mute)
            for (g in goals.bought) {
                Line(g.body.name, w.money(g.body.price, g.body.currency), Modifier.clickable(role = Role.Button) { open = g })
            }
        }
    }
    open?.let { g -> GoalSheet(g) { open = null } }
    ui.buying?.let { BuySheet(it) }
}

@Composable
private fun GoalCard(v: GoalView, tone: Color, first: Boolean, onOpen: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val b = v.goal.body
    var putting by remember { mutableStateOf(false) }
    Card {
        PictureOf(v.goal.id, b.name)
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)) {
            Heading(b.name, Modifier.weight(1f))
            Text("${(v.part * PERCENT).toInt()}%", fontWeight = FontWeight.Bold, color = if (tone == p.shared) p.sharedText else p.mineText)
        }
        Progress(v.part, tone)
        Quiet(w.savedOf(w.money(v.saved, b.currency), w.money(b.price, b.currency)))
        val ready = v.ready
        when {
            v.enough -> Text(w.enoughNow, fontWeight = FontWeight.SemiBold)
            ready == null -> Quiet(w.neverAtThisPace)
            else -> Text(w.readyBy(w.day(ready.toString())), fontWeight = FontWeight.SemiBold)
        }
        if (!v.enough && v.needed != null) {
            if (v.late) Quiet(w.lateForIt, color = p.bad)
            Quiet(w.needed(w.money(v.needed!!, b.currency), w.day(b.by!!)))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(w.putAside, { putting = true }, Modifier.weight(1f), color = p.ink, textColor = p.onInk)
            SmallButton(w.boughtIt, { ui.buying = v.goal }, Modifier.weight(1f))
        }
        if (!first) SmallButton(w.moreImportant, { raise(ui, v.goal) })
    }
    if (putting) PutSheet(v) { putting = false }
}

// Its place is taken by the one before it.
private fun raise(ui: Ui, g: Goal) {
    val open = ui.books.goals.filter { it.book == g.book && it.body.bought == null }
    val i = open.indexOfFirst { it.id == g.id }
    if (i <= 0) return
    val next = open.toMutableList().apply { add(i - 1, removeAt(i)) }
    next.forEachIndexed { n, x -> if (x.body.order != n) ui.model.store.save(x.copy(body = x.body.copy(order = n))) }
}

@Composable
internal fun Progress(part: Float, tone: Color) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(p.line)) {
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(12.dp).background(tone))
    }
}

/** The picture of a goal or a loan, wide enough to want it. Nothing where there is none. */
@Composable
internal fun PictureOf(id: String, name: String) {
    val ui = LocalUi.current
    val jpeg = ui.books.picture(id)?.body?.jpeg?.takeIf { it.isNotEmpty() } ?: return
    val image = remember(jpeg) { ui.host.picture(Base64.getDecoder().decode(jpeg)) } ?: return
    Image(
        image,
        null,
        Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).semantics { contentDescription = name },
        contentScale = ContentScale.Crop,
    )
}

/** Picks a picture for [id], or takes it away. */
@Composable
internal fun PicturePick(book: String, id: String) {
    val ui = LocalUi.current
    val w = ui.words
    val has = !ui.books.picture(id)?.body?.jpeg.isNullOrEmpty()
    val take = { jpeg: ByteArray? ->
        if (jpeg == null) ui.notice = Notice(w.badPicture) else ui.model.store.setPicture(book, id, jpeg)
    }
    Quiet(w.picture)
    PictureOf(id, w.picture)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton(w.fromGallery, { ui.host.pickPicture(camera = false, take) }, Modifier.weight(1f))
        if (ui.host.isPhone) SmallButton(w.takePhoto, { ui.host.pickPicture(camera = true, take) }, Modifier.weight(1f))
    }
    if (has) SmallButton(w.noPicture, { ui.model.store.setPicture(book, id, null) })
}

/** Puts money aside, or takes it back. */
@Composable
private fun PutSheet(v: GoalView, onClose: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val c = v.goal.body.currency
    val offer = minOf(v.left, v.needed ?: v.pace)
    var sum by remember { mutableStateOf(if (offer > 0) Entry.typed(offer, c) else "") }
    val amount = Amounts.parse(sum, c)
    val put = { signed: Long ->
        val undo = Goals.put(ui.model.store, v.goal, signed, LocalDate.now())
        if (undo == null) ui.notice = Notice(w.tooMuchBack) else ui.took(w.recorded, undo)
        onClose()
    }
    Sheet(onClose, v.goal.body.name) {
        Input(sum, { sum = it }, w.putAside, number = true, suffix = c.sign)
        Quiet(w.putAsideText)
        BigButton(w.putAside, { put(amount!!) }, enabled = amount != null)
        if (v.saved > 0) SmallButton(w.takeBack, { put(-amount!!) }, Modifier.fillMaxWidth(), enabled = amount != null)
    }
}

/** A purchase as it is wanted: what, how much, by when. */
@Composable
private fun GoalSheet(g: Goal, onClose: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val b = g.body
    val isNew = ui.books.goals.none { it.id == g.id }
    var name by remember { mutableStateOf(b.name) }
    var currency by remember { mutableStateOf(b.currency) }
    var price by remember { mutableStateOf(if (b.price > 0) Entry.typed(b.price, b.currency) else "") }
    var by by remember { mutableStateOf(b.by) }
    var monthly by remember { mutableStateOf(b.monthly?.let { Entry.typed(it, b.currency) }.orEmpty()) }
    var link by remember { mutableStateOf(b.link) }
    val sum = Amounts.parse(price, currency)
    val each = Amounts.parse(monthly, currency)
    val uri = LocalUriHandler.current
    Sheet(onClose, b.name.ifEmpty { w.newGoal }) {
        Input(name, { name = it }, w.name)
        Input(price, { price = it }, w.price, number = true, suffix = currency.sign)
        if (ui.books.savings.none { it.body.goal == g.id }) {
            Quiet(w.currency)
            Tiles(listOf(Currency.UAH, Currency.USD, Currency.EUR), 3) { c, m ->
                Choice("${c.name} ${c.sign}", c == currency, { currency = c }, m)
            }
        }
        DayOrNone(w.wantedBy, by) { by = it }
        Input(monthly, { monthly = it }, w.putMonthly, number = true, suffix = currency.sign)
        Input(link, { link = it }, w.linkTo)
        val opens = b.link.startsWith("https://") || b.link.startsWith("http://")
        if (opens) SmallButton(b.link, { uri.openUri(b.link) }, Modifier.fillMaxWidth())
        Quiet(w.optional)
        if (!isNew) PicturePick(g.book, g.id)
        BigButton(w.saveChange, {
            val body = b.copy(name = name, price = sum!!, currency = currency, by = by, monthly = each, link = link)
            ui.model.store.save(g.copy(body = body))
            onClose()
        }, enabled = name.isNotBlank() && sum != null && (monthly.isBlank() || each != null))
        if (!isNew) {
            SmallButton(w.delete, {
                ui.model.store.delete(g)
                onClose()
            }, Modifier.fillMaxWidth(), textColor = LocalPalette.current.bad)
        }
    }
}

@Composable
private fun DayOrNone(name: String, day: String?, onPick: (String?) -> Unit) {
    val w = LocalUi.current.words
    var picking by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton("$name: ${day?.let { w.day(it) } ?: w.anyDay}", { picking = true }, Modifier.weight(1f))
        if (day != null) SmallButton("×", { onPick(null) })
    }
    if (picking) {
        DayPicker(day ?: LocalDate.now().plusMonths(3).toString(), { picking = false }) {
            onPick(it)
            picking = false
        }
    }
}

/** An ordinary purchase, filled in with what it was to cost. */
@Composable
private fun BuySheet(g: Goal) {
    val ui = LocalUi.current
    val close = { ui.buying = null }
    var entry by remember(g.id) { mutableStateOf(Goals.entry(ui.books, g, ui.model.newEntry())) }
    EntryDialog(entry, { entry = it }, { if (ui.buy(g, entry)) close() }, close) {
        SmallButton(ui.words.close, close, Modifier.fillMaxWidth())
    }
}
