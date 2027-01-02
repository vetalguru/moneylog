package org.vetalguru.moneylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Clear

/** What one button is about to record, line by line. Each can be left out; nothing is recorded before the button. */
@Composable
internal fun ClearScreen(all: List<Clear>, modifier: Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    var without by remember { mutableStateOf(emptySet<String>()) }
    val chosen = all.filter { it.item.line.id !in without }
    Column(modifier) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Title(w.clear.count(all.size)) }
            item { Quiet(w.clear.untick) }
            items(all, key = { it.item.line.id }) { c ->
                val id = c.item.line.id
                ClearRow(c, id !in without) { on -> without = if (on) without - id else without + id }
            }
        }
        BigButton(
            w.clear.record(chosen.size),
            {
                ui.clearing = false
                ui.took(w.clear.recorded(chosen.size), ui.model.recordAll(chosen))
            },
            Modifier.padding(16.dp),
            color = p.mine,
            textColor = Color.White,
            enabled = chosen.isNotEmpty(),
        )
    }
}

@Composable
private fun ClearRow(c: Clear, on: Boolean, onTick: (Boolean) -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val line = c.item.line
    val account = ui.books.account(line.account)
    val sum = (if (line.amount > 0) "+" else "") + w.money(abs(line.amount), account?.currency ?: Currency.BASE)
    val what = c.entry?.let { guessText(it, w) } ?: w.clear.already(c.recorded?.operation?.let { name(it, w) }.orEmpty())
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.card)
            .toggleable(on, role = Role.Checkbox, onValueChange = onTick)
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TickBox(on, p.mine)
        Column(Modifier.weight(1f)) {
            val title = line.description.ifEmpty { account?.name.orEmpty() }
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Quiet(what)
            Quiet(w.nearDay(c.item.date))
        }
        Text(sum, fontWeight = FontWeight.Bold)
    }
}
