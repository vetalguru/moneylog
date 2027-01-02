package org.vetalguru.moneylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import org.vetalguru.moneylog.client.Every

private const val WEEK = 7
private const val YEARS = 5

/** This year and some after it. */
internal fun yearsAhead(): IntRange = LocalDate.now().year.let { it until it + YEARS }

/** This year and some before it. */
internal fun yearsBack(): IntRange = LocalDate.now().year.let { it - YEARS + 1..it }

/**
 * A month of days; the week starts on Monday. With [onRepeat] it also asks
 * how often it comes again; a tap on a day ends it. With [years] a day
 * years away is a few taps away. No day after [last] can be picked.
 * [recent]: it is most likely today or yesterday, as the day of a purchase.
 */
@Composable
fun DayPicker(
    date: String,
    onClose: () -> Unit,
    every: Every = Every.ONCE,
    onRepeat: ((Every) -> Unit)? = null,
    years: IntRange? = null,
    last: LocalDate? = null,
    recent: Boolean = false,
    onPick: (String) -> Unit,
) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val chosen = LocalDate.parse(date)
    var month by remember { mutableStateOf(YearMonth.from(chosen)) }
    Sheet(onClose) {
        if (onRepeat != null) {
            Heading(w.repeat)
            Tiles(Every.entries, 2) { x, m -> Choice(w.every(x).replaceFirstChar { it.uppercase() }, x == every, { onRepeat(x) }, m) }
        }
        if (years != null) {
            Tiles(years.toList(), YEARS) { y, m -> Choice("$y", y == month.year, { month = month.withYear(y) }, m) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Arrow("back", "‹") { month = month.minusMonths(1) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Heading(w.month(month.toString())) }
            Arrow("forward", "›") { month = month.plusMonths(1) }
        }
        Tiles(DayOfWeek.entries, WEEK, gap = 2.dp) { d, m ->
            Box(m, contentAlignment = Alignment.Center) { Quiet(d.getDisplayName(TextStyle.SHORT_STANDALONE, w.locale)) }
        }
        val blanks = List<LocalDate?>(month.atDay(1).dayOfWeek.value - 1) { null }
        Tiles(blanks + (1..month.lengthOfMonth()).map { month.atDay(it) }, WEEK, gap = 2.dp) { d, m ->
            val on = d == chosen
            val open = d != null && (last == null || d <= last)
            Box(
                m.height(42.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.ink else Color.Transparent)
                    .clickable(enabled = open, role = Role.Button) { d?.let { onPick(it.toString()) } },
                contentAlignment = Alignment.Center,
            ) {
                if (d !=
                    null
                ) {
                    Text(
                        d.dayOfMonth.toString(),
                        color = if (on) {
                            p.onInk
                        } else if (open) {
                            p.ink
                        } else {
                            p.mute
                        },
                        fontWeight = if (d ==
                            LocalDate.now()
                        ) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                    )
                }
            }
        }
        if (recent) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton(w.yesterday, { onPick(LocalDate.now().minusDays(1).toString()) }, Modifier.weight(1f))
                SmallButton(w.today, { onPick(LocalDate.now().toString()) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun Arrow(icon: String, name: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(10.dp).semantics {
            contentDescription =
                name
        },
    ) {
        LineIcon(icon, LocalPalette.current.ink)
    }
}
