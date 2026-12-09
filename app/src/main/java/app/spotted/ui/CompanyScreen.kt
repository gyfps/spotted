package app.spotted.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spotted.AppViewModel
import app.spotted.core.Company
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompanyScreen(vm: AppViewModel, t: String, activity: ComponentActivity) {
    val c = vm.catalog.byTicker[t] ?: return
    val market by vm.market.collectAsState()
    val p by vm.portfolio.collectAsState()
    val scans by vm.store.scans.collectAsState()
    val wallet by vm.wallet.collectAsState()
    val buy by vm.buy.collectAsState()
    val q = market.c[t]
    val pos = p.positions.firstOrNull { it.t == t }
    val held = wallet.balances[c.mint] ?: 0.0
    var range by remember { mutableIntStateOf(365) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 120.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("←", style = Type.Title, modifier = Modifier.clickable(role = Role.Button) { vm.back() }.padding(end = 12.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(c, 52.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(c.name, style = Type.Title.copy(fontSize = 24.sp, lineHeight = 28.sp))
                    Text("${c.sym} · ${c.short} stock, tokenized on Solana by ${c.iss}", style = Type.Small, color = Ink.Faded)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(price(market.price(t)), style = Type.Hero.copy(fontSize = 38.sp))
                Spacer(Modifier.width(10.dp))
                Delta(q?.ch, style = Type.BodyStrong, modifier = Modifier.padding(bottom = 6.dp))
                Text(" 24h", style = Type.Small, color = Ink.Faded, modifier = Modifier.padding(bottom = 7.dp))
            }
            CoinGeckoCredit()

            // Price history with the days you spent money here marked.
            val hist = q?.h.orEmpty()
            val from = (hist.size - range).coerceAtLeast(0)
            val window = hist.subList(from, hist.size)
            val values = window.map { it ?: Double.NaN }.let { v -> fillGaps(v) }
            val spendDays = scans.filter { s -> s.hits.any { it.t == t && it.amount > 0 } }.mapNotNull { runCatching { LocalDate.parse(it.day) }.getOrNull() }
            val marks = spendDays.map { d -> ChronoUnit.DAYS.between(market.dayOf(from), d).toInt() }.filter { it in values.indices }
            if (values.size >= 2) {
                Spacer(Modifier.height(14.dp))
                LineChart(values, Modifier.fillMaxWidth().height(150.dp), color = if (values.last() >= values.first()) Ink.Up else Ink.Down, marks = marks)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, days) in listOf("1M" to 30, "6M" to 182, "1Y" to 365)) Chip(label, range == days, { range = days })
                    Spacer(Modifier.width(4.dp))
                    if (marks.isNotEmpty()) Text("● days you paid them", style = Type.Small, color = Ink.Faded, modifier = Modifier.align(Alignment.CenterVertically))
                }
            }

            if (pos != null && pos.spentUsd > 0) {
                Spacer(Modifier.height(22.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.Slip).padding(16.dp)) {
                    Text("You paid ${c.short} ${money(pos.spentUsd)} on ${pos.receipts} ${if (pos.receipts == 1) "receipt" else "receipts"}.", style = Type.BodyStrong)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Bought as ${c.sym} those days, it would be ${money(pos.valueUsd)} now ", style = Type.Body, color = Ink.Faded, modifier = Modifier.weight(1f, fill = false))
                        Delta(pos.gainPct, style = Type.BodyStrong)
                    }
                }
            }
            if (held > 0) {
                Spacer(Modifier.height(10.dp))
                Text("You own ${tokens(held)} ${c.sym} (${money(held * (market.price(t) ?: 0.0))}) in your wallet.", style = Type.BodyStrong, modifier = Modifier.marker())
            }

            if (pos != null && pos.labels.isNotEmpty()) {
                SectionTitle("What you bought")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (l in pos.labels.take(12)) Text(l, style = Type.Print, modifier = Modifier.marker().padding(horizontal = 2.dp))
                }
            }

            SectionTitle("Also theirs")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (b in c.brandNames(14)) Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Ink.Slip).padding(horizontal = 12.dp, vertical = 7.dp)) { Text(b, style = Type.Small) }
            }

            SectionTitle("Market")
            Row(Modifier.fillMaxWidth()) {
                Stat("Token market cap", if ((q?.mc ?: 0L) > 0L) compact(q!!.mc.toDouble()) else "–", Modifier.weight(1f))
                Stat("Volume 24h", if ((q?.v ?: 0L) > 0L) compact(q!!.v.toDouble()) else "–", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Stat("Solana liquidity", if ((q?.liq ?: 0L) > 0L) compact(q!!.liq.toDouble()) else "–", Modifier.weight(1f))
                Column(Modifier.weight(1f)) {
                    Text("30 days", style = Type.Small, color = Ink.Faded)
                    Delta(q?.ch30, style = Type.BodyStrong)
                }
            }
            if (q != null && (q.dex != null || q.prem != null)) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    Stat("Trades most on", q.dex?.let { prettyDex(it) } ?: "–", Modifier.weight(1f))
                    Column(Modifier.weight(1f)) {
                        Text("A \$10 buy vs CoinGecko", style = Type.Small, color = Ink.Faded)
                        market.fair?.median?.let { med -> Text("all tokens: ${String.format(java.util.Locale.US, "%+.1f%%", med)} median", style = Type.Small.copy(fontSize = 11.sp), color = Ink.Faded) }
                        val pr = q.prem
                        Text(if (pr == null) "–" else (if (pr >= 0) "+" else "") + String.format(java.util.Locale.US, "%.2f%%", pr), style = Type.BodyStrong, color = if ((pr ?: 0.0) > 5) Ink.Down else Ink.Ink)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            CoinGeckoCredit(prefix = "Price, history, market cap and Solana liquidity (GeckoTerminal): data provided by ")
        }

        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Ink.Paper)
                .navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            val suggested = (pos?.spentUsd?.takeIf { it >= 1 } ?: 5.0).coerceAtMost(50.0)
            val tradable = (q?.liq ?: 0L) > 0L || q?.prem != null
            if (tradable) InkButton("Own a slice of ${c.short}", { vm.openBuy(t, suggested) }, Modifier.fillMaxWidth())
            else Column {
                Text("Not in a Solana pool yet", style = Type.BodyStrong)
                Text(
                    "${c.sym} is minted and redeemed through ${c.iss}, so no DEX route exists today. Spotted still tracks what you pay ${c.short}.",
                    style = Type.Small, color = Ink.Faded,
                )
            }
        }
    }

    if (buy?.t == t) BuySheet(vm, c, activity, pos?.spentUsd)
}

private fun fillGaps(v: List<Double>): List<Double> {
    val first = v.firstOrNull { !it.isNaN() } ?: return emptyList()
    var last = first
    return v.map { if (it.isNaN()) last else { last = it; it } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BuySheet(vm: AppViewModel, c: Company, activity: ComponentActivity, spent: Double?) {
    val b by vm.buy.collectAsState()
    val wallet by vm.wallet.collectAsState()
    val market by vm.market.collectAsState()
    val s = b ?: return
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = { vm.closeBuy() }, sheetState = sheet, containerColor = Ink.Paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            if (s.sig != null) {
                if (s.confirmed) {
                    Text("You own a slice of ${c.short}.", style = Type.Title, modifier = Modifier.marker())
                    Spacer(Modifier.height(8.dp))
                    Text("${money(s.usd)} of ${c.sym} is in your wallet. Money you spent there now works for you too.", style = Type.Body, color = Ink.Faded)
                } else {
                    Text("Sent to Solana.", style = Type.Title, modifier = Modifier.marker())
                    Spacer(Modifier.height(8.dp))
                    Text("Your wallet submitted the swap for ${money(s.usd)} of ${c.sym}. It hasn't confirmed yet; Solscan will show it as soon as it does.", style = Type.Body, color = Ink.Faded)
                }
                Spacer(Modifier.height(18.dp))
                InkButton("View on Solscan", {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://solscan.io/tx/${s.sig}")))
                }, Modifier.fillMaxWidth(), light = true)
                Spacer(Modifier.height(10.dp))
                InkButton("Done", { vm.closeBuy() }, Modifier.fillMaxWidth())
                return@Column
            }

            Text("Own a slice of ${c.short}", style = Type.Title)
            Text("Buy ${c.sym}, ${c.name} stock tokenized on Solana.", style = Type.Small, color = Ink.Faded)
            Spacer(Modifier.height(18.dp))
            Text("Amount", style = Type.Small, color = Ink.Faded)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val opts = buildList {
                    if (spent != null && spent >= 1) add("What you spent · ${money(spent)}" to Math.round(spent * 100) / 100.0)
                    add("$1" to 1.0); add("$5" to 5.0); add("$10" to 10.0); add("$25" to 25.0)
                }
                for ((label, v) in opts) Chip(label, s.usd == v, { vm.setBuyAmount(v) })
            }
            Spacer(Modifier.height(16.dp))
            Text("Pay with", style = Type.Small, color = Ink.Faded)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("USDC", s.pay == "USDC", { vm.setPay("USDC") })
                Chip("SOL", s.pay == "SOL", { vm.setPay("SOL") })
                Chip("SKR", s.pay == "SKR", { vm.setPay("SKR") })
            }
            val liq = market.c[c.t]?.liq ?: 0L
            if (liq in 1L..24_999L) Text(
                "Thin market: ${compact(liq.toDouble())} of ${c.sym} liquidity on Solana (GeckoTerminal). Keep buys small.",
                style = Type.Small, color = Ink.Down, modifier = Modifier.padding(top = 6.dp),
            )
            s.fitted?.let { Text(it, style = Type.Small, color = Ink.Ink, modifier = Modifier.padding(top = 6.dp)) }
            if (wallet.seeker) Text("Seeker Genesis Token found: SKR is your default.", style = Type.Small, color = Ink.Faded, modifier = Modifier.padding(top = 6.dp))
            if (wallet.loaded) {
                val usdc = wallet.balances[app.spotted.chain.Mints.USDC] ?: 0.0
                val skr = wallet.balances[app.spotted.chain.Mints.SKR] ?: 0.0
                Text("Wallet: ${tokens(usdc)} USDC · ${tokens(wallet.sol)} SOL · ${tokens(skr)} SKR", style = Type.Small, color = Ink.Faded, modifier = Modifier.padding(top = 6.dp))
            }

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().clip(TornEdge()).background(Ink.Slip).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 22.dp)) {
                val qt = s.quote
                when {
                    s.quoting && qt == null -> Text("Finding the best route…", style = Type.Print)
                    qt != null -> {
                        val got = qt.outAmount / c.unit
                        Row { Text("YOU PAY", style = Type.Print); Spacer1(); Text(when (s.pay) { "SKR" -> "${tokens(qt.inAmount / 1e6)} SKR"; "SOL" -> "${tokens(qt.inAmount / 1e9)} SOL"; else -> money(qt.inAmount / 1e6) }, style = Type.PrintStrong) }
                        Row { Text("YOU GET", style = Type.Print); Spacer1(); Text("≈ ${tokens(got)} ${c.sym}", style = Type.PrintStrong) }
                        Row { Text("ROUTE", style = Type.Print); Spacer1(); Text(qt.via.ifBlank { "Jupiter" }, style = Type.Print) }
                        Row { Text("PRICE IMPACT", style = Type.Print); Spacer1(); Text(String.format(java.util.Locale.US, "%.2f%%", qt.impactPct), style = Type.Print) }
                        if (s.pay == "SKR") Row { Text("SKR PRICE", style = Type.Print); Spacer1(); Text(price(market.skr), style = Type.Print) }
                        if (s.pay == "SOL") Row { Text("SOL PRICE", style = Type.Print); Spacer1(); Text(price(market.sol), style = Type.Print) }
                        // Fair-price check: what this route charges per token against CoinGecko's price.
                        val paidUsd = when (s.pay) { "SKR" -> qt.inAmount / 1e6 * (market.skr ?: 0.0); "SOL" -> qt.inAmount / 1e9 * (market.sol ?: 0.0); else -> qt.inAmount / 1e6 }
                        val ref = market.c[c.t]?.coingecko
                        if (got > 0 && ref != null && ref > 0 && paidUsd > 0) {
                            val prem = (paidUsd / got / ref - 1) * 100
                            Spacer(Modifier.height(4.dp)); DottedRule(); Spacer(Modifier.height(4.dp))
                            Row {
                                Text("VS COINGECKO", style = Type.PrintStrong); Spacer1()
                                Text((if (prem >= 0) "+" else "") + String.format(java.util.Locale.US, "%.2f%%", prem), style = Type.PrintStrong,
                                    color = when { prem > 5 -> Ink.Down; prem > 1.5 -> Ink.Ink; else -> Ink.Up })
                            }
                            Text(
                                when {
                                    prem > 5 -> "This route charges ${String.format(java.util.Locale.US, "%.1f", prem)}% more per ${c.sym} than CoinGecko's price. Try a smaller amount or later."
                                    prem > 1.5 -> "${String.format(java.util.Locale.US, "%.1f", prem)}% over CoinGecko's ${price(ref)}: about what tokenized-stock pools on Solana charge today"
                                    prem <= 0 -> "Fair price: at or below CoinGecko's ${price(ref)}."
                                    else -> "Fair price: within ${String.format(java.util.Locale.US, "%.1f", prem.coerceAtLeast(0.1))}% of CoinGecko's ${price(ref)}."
                                },
                                style = Type.Print.copy(fontSize = 10.sp, lineHeight = 14.sp), color = Ink.Faded,
                            )
                            CoinGeckoCredit(prefix = "Reference price: ")
                        }
                    }
                    s.error != null -> Text(s.error, style = Type.Print, color = Ink.Down)
                    else -> Text(" ", style = Type.Print)
                }
            }
            if (s.error != null && s.quote != null) Text(s.error, style = Type.Small, color = Ink.Down, modifier = Modifier.padding(top = 8.dp))
            val short = s.quote?.let { vm.shortfall(s.pay, it.inAmount) }
            if (short != null && s.error == null) Text(short, style = Type.Small, color = Ink.Down, modifier = Modifier.padding(top = 8.dp))

            Spacer(Modifier.height(16.dp))
            if (wallet.address == null) {
                SeekerConnectButton(onClick = { vm.connect(activity) }, modifier = Modifier.fillMaxWidth(), darkTheme = false)
            } else {
                InkButton(
                    s.step ?: "Buy ${money(s.usd)} of ${c.sym}",
                    { vm.confirmBuy(activity) }, Modifier.fillMaxWidth(),
                    enabled = s.quote != null, busy = s.step != null,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Swapped through Jupiter and signed in your wallet. ${c.sym} is a tokenized share issued by ${if (c.iss == "xStocks") "Backed (xStocks)" else c.iss}, not offered to US persons. Prices move; this is not investment advice.",
                style = Type.Small.copy(fontSize = 11.sp, lineHeight = 15.sp), color = Ink.Faded,
            )
        }
    }
}


private fun prettyDex(id: String): String = when {
    id.startsWith("orca") -> "Orca"
    id.startsWith("raydium") -> "Raydium"
    id.startsWith("meteora") -> "Meteora"
    id.startsWith("pumpswap") -> "PumpSwap"
    id.startsWith("lifinity") -> "Lifinity"
    id.startsWith("phoenix") -> "Phoenix"
    else -> id.replace('-', ' ').replaceFirstChar { it.uppercase() }
}
