package app.spotted.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spotted.AppViewModel
import app.spotted.Screen
import app.spotted.core.Position
import app.spotted.core.Scan
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
fun shortDay(iso: String): String = runCatching { LocalDate.parse(iso).format(dayFmt) }.getOrDefault(iso)

val SAMPLES = listOf("walmart.png", "mcdonalds.png", "pharmacy.png", "homedepot.jpg", "ubereats.png", "costco.png")

@Composable
fun HomeScreen(vm: AppViewModel, activity: ComponentActivity) {
    val p by vm.portfolio.collectAsState()
    val scans by vm.store.scans.collectAsState()
    val wallet by vm.wallet.collectAsState()
    val market by vm.market.collectAsState()
    val holdings = remember(wallet) { vm.holdings(wallet) }
    val samplesUsed = scans.count { it.sample }
    val subs = scans.filter { it.kind == "subscription" }
    val receipts = scans.filter { it.kind != "subscription" }
    var addingSub by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 14.dp, bottom = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("spotted", style = Type.Title.copy(fontSize = 26.sp), modifier = Modifier.marker())
                    Spacer1()
                    if (wallet.seeker) Tag("SEEKER", Modifier.padding(end = 8.dp), bg = Ink.Marker, fg = Ink.Ink)
                    WalletPill(wallet.address, onConnect = { vm.connect(activity) }, onDisconnect = { vm.disconnect() })
                }
            }

            if (p.spentUsd <= 0 && p.positions.isEmpty()) {
                item { EmptyHero(onScan = { vm.go(Screen.Camera()) }, onSample = { vm.trySample(SAMPLES[samplesUsed % SAMPLES.size]) }) }
            } else {
                item { Hero(vm) }
                item { Collection(p.positions.size, vm.catalog.companies.size) }
            }

            if (holdings.isNotEmpty()) {
                item { SectionTitle("In your wallet, for real") }
                items(holdings.entries.toList(), key = { "h" + it.key }) { (t, amt) ->
                    val c = vm.catalog.byTicker[t]
                    val px = market.price(t) ?: 0.0
                    CompanyRow(
                        logo = { Logo(c) }, title = c?.short ?: t, tag = c?.sym ?: t,
                        sub = "${tokens(amt)} ${c?.sym ?: ""}", right = money(amt * px), rightSub = null, rightPct = market.c[t]?.ch,
                        onClick = { vm.go(Screen.CompanyPage(t)) },
                    )
                }
            }

            if (p.positions.isNotEmpty()) {
                item { SectionTitle("Who gets your money") }
                items(p.positions, key = { "p" + it.t }) { pos -> PositionRow(vm, pos) }
            }

            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    SectionTitle("Subscriptions")
                    Spacer1()
                    Chip("+ Add", false, { addingSub = true }, Modifier.padding(bottom = 6.dp))
                }
                if (subs.isEmpty()) Text("Netflix, Prime, iCloud, Game Pass… paid every month to companies you could own.", style = Type.Small, color = Ink.Faded)
            }
            items(subs, key = { "u" + it.id }) { s -> SubscriptionRow(vm, s, market) }

            if (receipts.isNotEmpty()) {
                item { SectionTitle("Scans") }
                items(receipts, key = { "s" + it.id }) { s -> ScanRow(s) { vm.go(Screen.Result(s.id)) } }
                if (samplesUsed > 0) item {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Chip("Try another sample", false, { vm.trySample(SAMPLES[samplesUsed % SAMPLES.size]) })
                        Chip("Remove samples", false, { vm.clearSamples() })
                    }
                }
            }

            item {
                Column(Modifier.padding(top = 36.dp)) {
                    DottedRule()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Prices and history: CoinGecko API. Live Solana prices: GeckoTerminal. Swaps: Jupiter. Receipts are read on this phone and never uploaded.",
                        style = Type.Small, color = Ink.Faded,
                    )
                    if (market.updated.isNotBlank()) Text("Market data from ${market.updated.take(10)}", style = Type.Small, color = Ink.Faded)
                    if (scans.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Chip("Preview the Sunday digest", false, { vm.previewDigest() })
                            Chip("Add widget", false, { vm.pinWidget() })
                        }
                    }
                }
            }
        }

        // Bottom action, over a fade so the list scrolls under it. The empty state has its own buttons.
        if (addingSub) AddSubscriptionSheet(vm) { addingSub = false }

        if (scans.isNotEmpty()) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Ink.Paper, Ink.Paper)))
                .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkButton("Scan a receipt", { vm.go(Screen.Camera()) }, Modifier.weight(1f))
                InkButton("Product", { vm.go(Screen.Camera(product = true)) }, light = true)
            }
        }
    }
}

@Composable
private fun WalletPill(address: String?, onConnect: () -> Unit, onDisconnect: () -> Unit) {
    val label = address?.let { it.take(4) + "…" + it.takeLast(4) } ?: "Connect wallet"
    Box(
        Modifier.clip(RoundedCornerShape(18.dp)).border(1.dp, Ink.Ink, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button) { if (address == null) onConnect() else onDisconnect() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(label, style = if (address != null) Type.Print else Type.Small) }
}

@Composable
private fun EmptyHero(onScan: () -> Unit, onSample: () -> Unit) {
    Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
        Text("Every receipt is a list of companies you pay.", style = Type.Hero.copy(fontSize = 40.sp, lineHeight = 43.sp))
        Spacer(Modifier.height(16.dp))
        Text(
            "Scan one. Spotted finds the listed companies behind what you bought, works out what that money would be worth as their stock today, and lets you own a slice on Solana.",
            style = Type.Body, color = Ink.Faded,
        )
        Spacer(Modifier.height(24.dp))
        ReceiptTeaser()
        Spacer(Modifier.height(24.dp))
        InkButton("Scan a receipt", onScan, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        InkButton("Try a sample receipt", onSample, Modifier.fillMaxWidth(), light = true)
    }
}

/** A tiny printed receipt that shows the idea before you have one. */
@Composable
private fun ReceiptTeaser() {
    val lines = listOf(
        Triple("COKE ZERO 12PK", "7.98", "KO"),
        Triple("DORITOS NACHO", "4.28", "PEP"),
        Triple("TIDE PODS 42CT", "13.97", "PG"),
        Triple("BANANAS 2.1LB", "1.14", null),
    )
    Column(Modifier.fillMaxWidth().clip(TornEdge()).background(Ink.Slip).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 26.dp)) {
        Text("WALMART SUPERCENTER", style = Type.PrintStrong, modifier = Modifier.align(Alignment.CenterHorizontally).marker())
        Spacer(Modifier.height(10.dp))
        for ((label, amt, t) in lines) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = Type.Print, modifier = Modifier.marker(on = t != null))
            if (t != null) Tag(t, Modifier.padding(start = 10.dp))
            Spacer1()
            Text(amt, style = Type.Print)
        }
        Spacer(Modifier.height(6.dp)); DottedRule(); Spacer(Modifier.height(6.dp))
        Row { Text("TOTAL", style = Type.PrintStrong); Spacer1(); Text("27.37", style = Type.PrintStrong) }
    }
}

@Composable
private fun Hero(vm: AppViewModel) {
    val p by vm.portfolio.collectAsState()
    Column(Modifier.padding(bottom = 6.dp)) {
        Text("If you'd owned what you bought", style = Type.Small, color = Ink.Faded)
        Text(money(p.valueUsd), style = Type.Hero)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(signedMoney(p.gain) + " ", style = Type.BodyStrong, color = if (p.gain >= 0) Ink.Up else Ink.Down)
            Delta(p.gainPct, style = Type.BodyStrong)
            Text("  on ${money(p.spentUsd)} spent", style = Type.Body, color = Ink.Faded)
        }
        if (p.series.size >= 2) {
            Spacer(Modifier.height(14.dp))
            LineChart(
                values = p.series.map { it.third }, base = p.series.map { it.second },
                color = if (p.gain >= 0) Ink.Up else Ink.Down,
                modifier = Modifier.fillMaxWidth().height(120.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(shortDay(p.series.first().first.toString()), style = Type.Small, color = Ink.Faded)
                Spacer1()
                Text("dashed: what you spent", style = Type.Small, color = Ink.Faded)
                Spacer1()
                Text("today", style = Type.Small, color = Ink.Faded)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Each dollar bought as the company's stock at the close of the day you spent it.",
            style = Type.Small, color = Ink.Faded,
        )
        CoinGeckoCredit(prefix = "Prices and history: data provided by ")
    }
}

@Composable
private fun Collection(found: Int, total: Int) {
    Column(Modifier.padding(top = 22.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$found", style = Type.Title)
            Text(" of $total companies spotted", style = Type.Body, color = Ink.Faded, modifier = Modifier.padding(bottom = 3.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(total) { i -> Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(2.dp)).background(if (i < found) Ink.Ink else Ink.Rule)) }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = Type.Heading, modifier = Modifier.padding(top = 34.dp, bottom = 8.dp))
}

@Composable
private fun PositionRow(vm: AppViewModel, pos: Position) {
    val c = vm.catalog.byTicker[pos.t]
    val sub = when {
        pos.spentUsd > 0 && pos.labels.isEmpty() -> "Where you shopped"
        pos.spentUsd > 0 -> pos.labels.take(2).joinToString(", ")
        else -> "Spotted ${pos.sightings}× · " + pos.labels.take(1).joinToString()
    }
    CompanyRow(
        logo = { Logo(c) }, title = c?.short ?: pos.t, tag = c?.sym ?: pos.t, sub = sub,
        right = if (pos.spentUsd > 0) money(pos.spentUsd) else "–",
        rightSub = if (pos.spentUsd > 0) money(pos.valueUsd) else null,
        rightPct = if (pos.spentUsd > 0) pos.gainPct else vm.market.value.c[pos.t]?.ch,
        onClick = { vm.go(Screen.CompanyPage(pos.t)) },
    )
}

@Composable
fun CompanyRow(
    logo: @Composable () -> Unit, title: String, tag: String, sub: String,
    right: String, rightSub: String?, rightPct: Double?, onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            logo()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = Type.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    Text(tag, style = Type.Print.copy(fontSize = 11.sp), color = Ink.Faded)
                }
                if (sub.isNotBlank()) Text(sub, style = Type.Small, color = Ink.Faded, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(right, style = Type.BodyStrong)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (rightSub != null) Text("$rightSub ", style = Type.Small, color = Ink.Faded)
                    Delta(rightPct)
                }
            }
        }
        DottedRule()
    }
}

@Composable
private fun ScanRow(s: Scan, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)).background(Ink.Slip).border(1.dp, Ink.Rule, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Text(if (s.kind == "receipt") "≡" else "◎", style = Type.BodyStrong)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title + if (s.sample) " (sample)" else "", style = Type.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val n = s.hits.size
                Text("${shortDay(s.day)} · $n ${if (n == 1) "company" else "companies"}", style = Type.Small, color = Ink.Faded)
            }
            s.total?.let { Text(money(it, s.currency), style = Type.Print) }
        }
        DottedRule()
    }
}
