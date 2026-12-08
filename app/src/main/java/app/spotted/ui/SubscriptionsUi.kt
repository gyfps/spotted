package app.spotted.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.spotted.AppViewModel
import app.spotted.Screen
import app.spotted.core.Market
import app.spotted.core.SUBSCRIPTIONS
import app.spotted.core.Scan
import app.spotted.core.Shadow
import app.spotted.core.SubPreset
import java.time.LocalDate

/** One subscription on the home screen: what it has cost, and what that would be as stock. */
@Composable
fun SubscriptionRow(vm: AppViewModel, s: Scan, market: Market) {
    val h = s.hits.firstOrNull() ?: return
    val c = vm.catalog.byTicker[h.t]
    val p = remember(s, market) { Shadow.build(listOf(s), market) }
    val since = shortDay(s.day)
    CompanyRow(
        logo = { Logo(c) }, title = s.title, tag = c?.sym ?: h.t,
        sub = "${money(h.amount)}/mo since $since · ${money(p.spentUsd)} paid",
        right = money(p.valueUsd), rightSub = null, rightPct = p.gainPct,
        onClick = { vm.go(Screen.Result(s.id)) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddSubscriptionSheet(vm: AppViewModel, onClose: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pick by remember { mutableStateOf<SubPreset?>(null) }
    var price by remember { mutableStateOf("") }
    var months by remember { mutableIntStateOf(12) }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = Ink.Paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            Text("Add a subscription", style = Type.Title)
            Text("Money you pay every month, to a company you could own a slice of.", style = Type.Small, color = Ink.Faded)
            Spacer(Modifier.height(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (sp in SUBSCRIPTIONS.filter { vm.catalog.byTicker[it.t] != null }) Chip(sp.name, pick == sp, {
                    pick = sp
                    price = String.format(java.util.Locale.US, "%.2f", sp.monthly)
                })
            }
            val p = pick
            if (p != null) {
                val c = vm.catalog.byTicker[p.t]
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(c, 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(if (c != null && c.short.equals(p.name, true)) "${c.name} · ${c.sym}" else "${p.name} is ${c?.name ?: p.t} · ${c?.sym ?: ""}", style = Type.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(14.dp))
                Text("You pay a month", style = Type.Small, color = Ink.Faded)
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Ink.Slip).border(1.dp, Ink.Rule, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("$ ", style = Type.Heading)
                    BasicTextField(
                        value = price, onValueChange = { v -> price = v.filter { it.isDigit() || it == '.' || it == ',' }.take(8) },
                        textStyle = Type.Heading, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(140.dp),
                    )
                }
                Text("Typical US price. Change it to what you pay.", style = Type.Small, color = Ink.Faded, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(14.dp))
                Text("For the last", style = Type.Small, color = Ink.Faded)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in listOf(3, 6, 12)) Chip("$m months", months == m, { months = m })
                }
                val monthly = price.replace(',', '.').toDoubleOrNull() ?: 0.0
                Spacer(Modifier.height(18.dp))
                InkButton(
                    "Add ${p.name} · ${money(monthly * months)} so far",
                    { vm.addSubscription(p.name, p.t, monthly, months); onClose() },
                    Modifier.fillMaxWidth(), enabled = monthly > 0,
                )
            }
        }
    }
}

/** The result screen for a subscription. */
@Composable
fun SubscriptionSummary(vm: AppViewModel, s: Scan, market: Market) {
    val h = s.hits.firstOrNull() ?: return
    val c = vm.catalog.byTicker[h.t] ?: return
    val p = remember(s, market) { Shadow.build(listOf(s), market) }
    val start = runCatching { LocalDate.parse(s.day) }.getOrDefault(LocalDate.now())
    val n = Shadow.paymentDays(start, LocalDate.now()).size
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append("${s.title} has cost you ")
            withStyleMarker { append(money(p.spentUsd)) }
            append(" in $n ${if (n == 1) "month" else "months"}.")
        },
        style = Type.Title,
    )
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("As ${c.sym}, bought each payment day: ${money(p.valueUsd)} ", style = Type.Body, color = Ink.Faded)
        Delta(p.gainPct, style = Type.BodyStrong)
    }
    CoinGeckoCredit()
    if (p.series.size >= 2) {
        Spacer(Modifier.height(12.dp))
        LineChart(
            values = p.series.map { it.third }, base = p.series.map { it.second },
            color = if (p.gain >= 0) Ink.Up else Ink.Down, modifier = Modifier.fillMaxWidth().height(140.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(shortDay(s.day), style = Type.Small, color = Ink.Faded)
            Spacer1()
            Text("dashed: what you paid", style = Type.Small, color = Ink.Faded)
            Spacer1()
            Text("today", style = Type.Small, color = Ink.Faded)
        }
    }
    Spacer(Modifier.height(18.dp))
    InkButton("Own a slice of ${c.short}", { vm.go(Screen.CompanyPage(c.t)); vm.openBuy(c.t, h.amount) }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(10.dp))
    Text("Every month you pay ${c.short} ${money(h.amount)}. The buy sheet starts at that amount.", style = Type.Small, color = Ink.Faded)
}

private inline fun androidx.compose.ui.text.AnnotatedString.Builder.withStyleMarker(block: androidx.compose.ui.text.AnnotatedString.Builder.() -> Unit) {
    val i = pushStyle(androidx.compose.ui.text.SpanStyle(background = Ink.Marker))
    block()
    pop(i)
}
