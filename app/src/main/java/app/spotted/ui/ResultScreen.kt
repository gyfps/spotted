package app.spotted.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spotted.AppViewModel
import app.spotted.Screen
import app.spotted.core.Hit
import app.spotted.core.Shadow
import kotlinx.coroutines.delay

@Composable
fun ResultScreen(vm: AppViewModel, id: String) {
    val scans by vm.store.scans.collectAsState()
    val market by vm.market.collectAsState()
    val scan = scans.firstOrNull { it.id == id } ?: run { Text("Scan not found", Modifier.statusBarsPadding().padding(20.dp)); return }
    val shadow = remember(scan, market) { Shadow.build(listOf(scan), market) }
    val paid = scan.hits.filter { it.amount > 0 }
    val cur = scan.currency

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", style = Type.Title, modifier = Modifier.clickable(role = Role.Button) { vm.back() }.padding(end = 12.dp))
            Spacer1()
            Text("Delete", style = Type.Small, color = Ink.Faded, modifier = Modifier.clickable(role = Role.Button) { vm.deleteScan(scan.id) }.padding(8.dp))
        }

        if (scan.kind == "subscription") {
            SubscriptionSummary(vm, scan, market)
        } else if (scan.kind == "receipt") {
            val matched = paid.sumOf { it.amount }
            val n = scan.hits.size
            Text(
                buildAnnotatedString {
                    if (n == 0) append("No listed company on this one yet.")
                    else {
                        append("Your ")
                        scan.total?.let { append(money(it, cur) + " ") }
                        append(if (scan.title == "Receipt") "receipt paid " else "at ${scan.title} paid ")
                        withStyle(SpanStyle(background = Ink.Marker)) { append("$n listed ${if (n == 1) "company" else "companies"}") }
                        append(".")
                    }
                },
                style = Type.Title,
            )
            if (shadow.spentUsd > 0) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("As their stock since ${shortDay(scan.day)}: ${money(shadow.valueUsd)} ", style = Type.Body, color = Ink.Faded)
                    Delta(shadow.gainPct, style = Type.BodyStrong)
                }
                CoinGeckoCredit()
            }
        } else {
            val h = scan.hits.firstOrNull()
            val c = h?.let { vm.catalog.byTicker[it.t] }
            Text(buildAnnotatedString {
                h?.labels?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { append("$it is made by ") } ?: append("Spotted ")
                withStyle(SpanStyle(background = Ink.Marker)) { append(c?.name ?: scan.title) }
                append(".")
            }, style = Type.Title)
            if (c != null) {
                val q = market.c[c.t]
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${c.sym} ${price(market.price(c.t))} ", style = Type.BodyStrong)
                    Delta(q?.ch, style = Type.BodyStrong)
                    Text(" today", style = Type.Body, color = Ink.Faded)
                    q?.h?.let { hist -> hist.firstOrNull { it != null }?.let { first -> market.price(c.t)?.let { now ->
                        Text("  ·  ", style = Type.Body, color = Ink.Faded)
                        Delta((now / first - 1) * 100, style = Type.BodyStrong)
                        Text(" in a year", style = Type.Body, color = Ink.Faded)
                    } } }
                }
                CoinGeckoCredit()
                Spacer(Modifier.height(14.dp))
                InkButton("Own a slice of ${c.short}", { vm.go(Screen.CompanyPage(c.t)); vm.openBuy(c.t, 5.0) }, Modifier.fillMaxWidth())
                SectionTitle("Also ${c.short}")
                Text(c.brandNames(14).joinToString(" · "), style = Type.Body, color = Ink.Faded)
            }
        }

        if (scan.rows.isNotEmpty() && scan.kind == "receipt") {
            Spacer(Modifier.height(22.dp))
            var fixing by remember { mutableStateOf<Int?>(null) }
            Slip(scan.rows, vm, scan.id) { fixing = it }
            Text("Wrong company on a line? Tap it to fix it.", style = Type.Small, color = Ink.Faded, modifier = Modifier.padding(top = 8.dp))
            fixing?.let { i -> FixLineSheet(vm, scan, i) { fixing = null } }
        }
        if (scan.hits.isNotEmpty() && scan.kind == "receipt") {
            SectionTitle(if (paid.isNotEmpty()) "Who got your money" else "Who makes it")
            for (h in scan.hits) HitRow(vm, h, cur)
            if (scan.unmatched > 0.005) {
                Text(
                    "${money(scan.unmatched, cur)} went to companies without a tokenized stock yet.",
                    style = Type.Small, color = Ink.Faded, modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun HitRow(vm: AppViewModel, h: Hit, cur: String) {
    val c = vm.catalog.byTicker[h.t]
    val market by vm.market.collectAsState()
    val role = when (h.role) {
        "store" -> "Where you shopped"
        "card" -> "Card network, took a fee"
        "label" -> h.labels.joinToString(", ")
        else -> h.labels.take(3).joinToString(", ")
    }
    CompanyRow(
        logo = { Logo(c) }, title = c?.short ?: h.t, tag = c?.sym ?: h.t, sub = role,
        right = when {
            h.amount > 0 -> money(h.amount, cur)
            h.role == "card" -> "fee"
            else -> price(market.price(h.t))
        },
        rightSub = null, rightPct = market.c[h.t]?.ch,
        onClick = { vm.go(Screen.CompanyPage(h.t)) },
    )
}

/** The receipt as we read it, with what we spotted marked. */
@Composable
private fun Slip(rows: List<app.spotted.core.Row>, vm: AppViewModel, key: String, onFix: (Int) -> Unit) {
    val firstPriced = rows.indexOfFirst { it.amount != null }.let { if (it < 0) rows.size else it }
    // The one moment of motion: the highlighter runs down the receipt, line by line.
    val marked = rows.mapIndexedNotNull { i, r -> if (r.t != null && r.role != "card") i else null }
    val order = marked.withIndex().associate { (k, i) -> i to k }
    val still = reducedMotion()
    val pen = remember(key) { Animatable(if (still) marked.size.toFloat() else 0f) }
    LaunchedEffect(key) {
        if (!still) { delay(250); pen.animateTo(marked.size.toFloat(), tween(durationMillis = 260 * marked.size.coerceAtLeast(1), easing = LinearEasing)) }
    }
    fun progress(i: Int): () -> Float = { pen.value - (order[i] ?: 0) }
    Column(
        Modifier.fillMaxWidth().clip(TornEdge()).background(Ink.Slip)
            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        rows.forEachIndexed { i, r ->
            val sym = r.t?.let { vm.catalog.byTicker[it]?.t }
            if (i < firstPriced && r.amount == null) {
                // The store's name as we know it, even if the printer smudged it.
                val name = if (r.role == "store" && i < 3) vm.catalog.byTicker[r.t]?.short?.uppercase() ?: r.text else r.text
                Box(Modifier.fillMaxWidth().clickable(role = Role.Button) { onFix(i) }.padding(vertical = 1.dp), contentAlignment = Alignment.Center) {
                    Text(name, style = if (sym != null) Type.PrintStrong else Type.Print, textAlign = TextAlign.Center, modifier = Modifier.marker(on = sym != null, progress = progress(i)))
                }
                return@forEachIndexed
            }
            val who = r.t?.let { vm.catalog.byTicker[it]?.short }
            val desc = listOfNotNull(r.label.ifBlank { r.text }, r.amount?.let { String.format(java.util.Locale.US, "%.2f", it) }, who).joinToString(", ")
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Change company") { onFix(i) }
                    .semantics { contentDescription = desc },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.label.ifBlank { r.text }, style = Type.Print, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).marker(on = sym != null && r.role != "card", color = if (r.role == "store") Ink.MarkerSoft else Ink.Marker, progress = progress(i)),
                    )
                    if (sym != null) Tag(sym, Modifier.padding(start = 8.dp), bg = if (r.role == "card") Ink.Faded else Ink.Ink)
                }
                Spacer(Modifier.width(10.dp))
                r.amount?.let { Text(String.format(java.util.Locale.US, "%.2f", it), style = Type.Print) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Read on this phone with ML Kit", style = Type.Print.copy(fontSize = 10.sp), color = Ink.Faded, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}


/** Reassign one receipt line to another company, or to none. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FixLineSheet(vm: AppViewModel, scan: app.spotted.core.Scan, index: Int, onClose: () -> Unit) {
    val row = scan.rows.getOrNull(index) ?: return
    var q by remember { mutableStateOf("") }
    val suggested = remember(row) { vm.catalog.match(row.text, allowWeak = true).map { it.company } }
    val all = vm.catalog.companies.filter { c ->
        q.isBlank() || listOf(c.short, c.name, c.sym).any { it.contains(q, ignoreCase = true) } ||
            c.terms.any { it.trimStart('~', '^').contains(q, ignoreCase = true) }
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Ink.Paper,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            Text("Who got this line?", style = Type.Title)
            Spacer(Modifier.height(6.dp))
            Text(row.text, style = Type.Print, modifier = Modifier.marker(on = row.t != null))
            Spacer(Modifier.height(16.dp))
            InkButton("No listed company", { vm.fixLine(scan.id, index, null); onClose() }, Modifier.fillMaxWidth(), light = true)
            if (suggested.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Spotted in this line", style = Type.Small, color = Ink.Faded)
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in suggested) Chip(c.short, row.t == c.t, { vm.fixLine(scan.id, index, c.t); onClose() })
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(Ink.Slip)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (q.isEmpty()) Text("Search a company or brand", style = Type.Body, color = Ink.Faded)
                androidx.compose.foundation.text.BasicTextField(q, { q = it.take(30) }, textStyle = Type.Body, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(10.dp))
            androidx.compose.foundation.layout.FlowRow(
                Modifier.height(220.dp).verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (c in all) Chip(c.short, row.t == c.t, { vm.fixLine(scan.id, index, c.t); onClose() })
            }
        }
    }
}
