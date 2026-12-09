package app.spotted

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import app.spotted.chain.Jupiter
import app.spotted.chain.Mints
import app.spotted.chain.Rpc
import app.spotted.core.Catalog
import app.spotted.core.Company
import app.spotted.core.Hit
import app.spotted.core.ReceiptParser
import app.spotted.core.Row
import app.spotted.core.Scan
import app.spotted.core.Shadow
import app.spotted.core.ShadowPortfolio
import app.spotted.data.Buy
import app.spotted.data.MarketRepo
import app.spotted.data.Store
import app.spotted.scan.Ocr
import app.spotted.scan.OpenFoodFacts
import app.spotted.widget.WidgetSnapshot
import app.spotted.work.WeeklyDigest
import com.funkatronics.encoders.Base58
import com.google.mlkit.vision.common.InputImage
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToLong

sealed interface Screen {
    data object Home : Screen
    data class Camera(val product: Boolean = false) : Screen
    data class Result(val id: String) : Screen
    data class CompanyPage(val t: String) : Screen
}

data class Wallet(val address: String? = null, val balances: Map<String, Double> = emptyMap(), val loaded: Boolean = false, val seeker: Boolean = false, val sol: Double = 0.0)

data class BuyState(
    val t: String,
    val usd: Double,
    val pay: String = "USDC",
    val quote: Jupiter.Quote? = null,
    val quoting: Boolean = false,
    val step: String? = null,
    val error: String? = null,
    val sig: String? = null,
    val confirmed: Boolean = false,
    /** Set when the amount or currency was changed to what the connected wallet can pay. */
    val fitted: String? = null,
)

/** What the live product camera is looking at. */
data class LiveSpot(val company: Company, val source: String)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as SpottedApp).repo
    val store = app.let { (it as SpottedApp).store }
    val catalog: Catalog get() = repo.catalog
    val market = repo.market
    private val rpc = Rpc()
    private val jupiter = Jupiter()

    // ---------- navigation ----------
    val screens = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = screens.last()
    fun go(s: Screen) { if (s is Screen.Home) { screens.clear(); screens.add(s) } else screens.add(s) }
    fun replace(s: Screen) { if (screens.size > 1) screens.removeAt(screens.lastIndex); screens.add(s) }
    fun back(): Boolean {
        if (screens.size <= 1) return false
        if (screen is Screen.CompanyPage) closeBuy()
        screens.removeAt(screens.lastIndex)
        return true
    }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()
    fun toast(m: String) { _messages.tryEmit(m) }

    // ---------- shadow portfolio ----------
    val portfolio: StateFlow<ShadowPortfolio> = combine(store.scans, market) { s, m -> Shadow.build(s, m) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ShadowPortfolio(emptyList(), 0.0, 0.0, emptyList()))

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun refresh() = viewModelScope.launch {
        if (_refreshing.value) return@launch
        _refreshing.value = true
        repo.refresh()
        _refreshing.value = false
        wallet.value.address?.let { loadBalances(it) }
    }

    // ---------- wallet (Seeker Connect / Mobile Wallet Adapter) ----------
    val dialogs = SeekerConnectDialogState()
    private val seeker = SeekerConnect(
        SeekerConnectConfig(identity = DappIdentity("Spotted", BuildConfig.IDENTITY_URI, "icon.png"), chain = "solana:mainnet"),
        MwaSeekerLink(app),
        SharedPreferencesAuthorizationCache(app),
        dialogs,
    )
    private val _wallet = MutableStateFlow(Wallet())
    val wallet: StateFlow<Wallet> = _wallet.asStateFlow()

    init {
        viewModelScope.launch { store.load() }
        seeker.authorization.onEach { auth ->
            val address = auth?.accounts?.firstOrNull()?.address
            if (address != _wallet.value.address) {
                _wallet.value = Wallet(address)
                if (address != null) loadBalances(address)
            }
        }.launchIn(viewModelScope)
        viewModelScope.launch { runCatching { seeker.restore() } }
        viewModelScope.launch {
            while (isActive) { repo.refresh(); delay(5 * 60_000) }
        }
        portfolio.onEach { WidgetSnapshot.publish(getApplication(), it, catalog) }.launchIn(viewModelScope)
    }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        try { seeker.connect(host) } catch (e: SeekerConnectException) { Log.w(TAG, "connect: ${e.code}") }
    }

    fun disconnect() = viewModelScope.launch { runCatching { seeker.disconnect() }; _wallet.value = Wallet() }

    private fun loadBalances(address: String) = viewModelScope.launch {
        val b = runCatching { rpc.balances(address) }.getOrNull() ?: return@launch
        val sol = runCatching { rpc.solBalance(address) }.getOrDefault(0.0)
        _wallet.update { if (it.address == address) it.copy(balances = b, loaded = true, sol = sol) else it }
        if (!_wallet.value.seeker && runCatching { rpc.holdsSeekerGenesisToken(address) }.getOrDefault(false)) {
            _wallet.update { if (it.address == address) it.copy(seeker = true) else it }
            // Seeker owners pay in SKR by default.
            _buy.update { if (it != null && it.quote == null && it.pay == "USDC") it.copy(pay = "SKR") else it }
        }
        fitToWallet()
    }

    /** Dollars the wallet can spend in each currency (a little SOL is kept for fees). */
    private fun spendable(w: Wallet): Map<String, Double> = mapOf(
        "USDC" to (w.balances[Mints.USDC] ?: 0.0),
        "SOL" to ((w.sol - 0.006).coerceAtLeast(0.0) * (market.value.sol ?: 0.0)),
        "SKR" to ((w.balances[Mints.SKR] ?: 0.0) * (market.value.skr ?: 0.0)),
    )

    /**
     * If the open buy is more than the wallet holds, switch to a currency and amount it can pay, so a
     * freshly connected wallet goes straight to a buy it can sign. Nothing changes if it can't afford $1.
     */
    private fun fitToWallet() {
        val w = _wallet.value
        val b = _buy.value ?: return
        if (!w.loaded || b.sig != null || b.step != null) return
        val can = spendable(w)
        if ((can[b.pay] ?: 0.0) >= b.usd * 1.02) return
        val (pay, most) = can.maxBy { it.value }
        val usd = if (most >= b.usd * 1.02) b.usd else listOf(25.0, 10.0, 5.0, 1.0).firstOrNull { most >= it * 1.02 } ?: return
        if (pay == b.pay && usd == b.usd) return
        _buy.value = b.copy(pay = pay, usd = usd, quote = null, error = null,
            fitted = "Set to ${if (usd % 1.0 == 0.0) "$" + usd.toInt() else "$" + String.format(java.util.Locale.US, "%.2f", usd)} in $pay: what this wallet can pay.")
        requestQuote()
    }

    /** Tokenized stocks the connected wallet really holds: ticker -> amount of tokens. */
    fun holdings(w: Wallet): Map<String, Double> =
        catalog.companies.mapNotNull { c -> w.balances[c.mint]?.takeIf { it > 0 }?.let { c.t to it } }.toMap()

    // ---------- scanning ----------
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** Read a receipt (or a product photo) and save what it says. */
    fun scanImage(image: () -> InputImage, sample: Boolean = false) = viewModelScope.launch {
        _busy.value = "Reading your receipt"
        try {
            val img = withContext(Dispatchers.Default) { image() }
            val text = Ocr.read(img)
            val lines = Ocr.lines(text)
            val parsed = ReceiptParser(catalog).parse(lines)
            val priced = parsed.rows.count { it.amount != null }
            val scan = if (priced >= 2 || parsed.total != null) {
                Scan(
                    id = UUID.randomUUID().toString(), at = System.currentTimeMillis(),
                    day = (parsed.date ?: LocalDate.now()).toString(), kind = "receipt",
                    title = parsed.merchant ?: "Receipt", currency = parsed.currency, total = parsed.total,
                    hits = parsed.hits, rows = parsed.rows, unmatched = parsed.unmatched, sample = sample,
                )
            } else {
                // Not a receipt: treat it as a product photo (label text, then barcode).
                val spot = spotProduct(text.text, runCatching { Ocr.barcode(img) }.getOrNull())
                if (spot == null) { toast("Couldn't find a receipt or a brand in that picture. Try more light, flatter paper."); return@launch }
                productScan(spot, sample)
            }
            if (scan.hits.isEmpty()) toast("Read ${parsed.rows.size} lines but found no listed company yet.")
            store.add(scan)
            replaceCameraWith(Screen.Result(scan.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "scan", e)
            toast("Couldn't read that picture: ${e.message ?: "unknown error"}")
        } finally {
            _busy.value = null
        }
    }

    fun scanUri(uri: Uri) = scanImage({ Ocr.image(getApplication(), uri) })

    fun scanBitmap(bmp: Bitmap, rotation: Int) = scanImage({ Ocr.image(bmp, rotation) })

    fun trySample(name: String) = scanImage({
        val bmp = getApplication<Application>().assets.open("samples/$name").use { BitmapFactory.decodeStream(it) }
        Ocr.image(bmp, 0)
    }, sample = true)

    private fun replaceCameraWith(s: Screen) { if (screen is Screen.Camera) replace(s) else go(s) }

    private fun productScan(spot: LiveSpot, sample: Boolean = false) = Scan(
        id = UUID.randomUUID().toString(), at = System.currentTimeMillis(), day = LocalDate.now().toString(),
        kind = "product", title = spot.company.short, hits = listOf(Hit(spot.company.t, listOf(spot.source), 0.0, "label")),
        rows = listOf(Row(spot.source, spot.source, null, spot.company.t, "label")), sample = sample,
    )

    private suspend fun spotProduct(label: String, barcode: String?): LiveSpot? {
        if (barcode != null) OpenFoodFacts.lookup(barcode)?.let { p ->
            catalog.match(p.text, allowWeak = true).firstOrNull()?.let { m ->
                return LiveSpot(m.company, p.brands?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: p.name ?: m.company.short)
            }
        }
        val m = catalog.match(label, allowWeak = true).firstOrNull { it.company.kind != "card" } ?: return null
        return LiveSpot(m.company, Catalog.pretty(m.term))
    }

    // Live product camera: frames come in fast, we read at most a couple per second.
    private val _live = MutableStateFlow<LiveSpot?>(null)
    val live: StateFlow<LiveSpot?> = _live.asStateFlow()
    @Volatile private var analyzing = false
    private var lastFrame = 0L

    fun wantsFrame(): Boolean = !analyzing && System.currentTimeMillis() - lastFrame > 450

    fun analyzeFrame(bmp: Bitmap, rotation: Int) {
        analyzing = true
        lastFrame = System.currentTimeMillis()
        viewModelScope.launch {
            try {
                val img = Ocr.image(bmp, rotation)
                val code = runCatching { Ocr.barcode(img) }.getOrNull()
                val text = if (code == null) runCatching { Ocr.read(img).text }.getOrDefault("") else ""
                val spot = spotProduct(text, code)
                if (spot != null) _live.value = spot
            } finally {
                analyzing = false
            }
        }
    }

    fun clearLive() { _live.value = null }

    fun saveLive() = viewModelScope.launch {
        val spot = _live.value ?: return@launch
        val scan = productScan(spot)
        store.add(scan)
        _live.value = null
        replaceCameraWith(Screen.CompanyPage(spot.company.t))
        toast("Spotted ${spot.company.short}")
    }

    /** Send the Sunday digest now, so you can see what it looks like. */
    fun previewDigest() = viewModelScope.launch {
        val ctx = getApplication<SpottedApp>()
        val d = WeeklyDigest.compose(ctx)
        if (d == null) toast("Scan a receipt first") else WeeklyDigest.notify(ctx, d.first, d.second)
    }

    /** Ask the launcher to put the shadow-portfolio widget on the home screen. */
    fun pinWidget() {
        val ctx = getApplication<SpottedApp>()
        val mgr = android.appwidget.AppWidgetManager.getInstance(ctx)
        if (!mgr.isRequestPinAppWidgetSupported) return toast("Long-press your home screen, tap Widgets, then find Spotted")
        mgr.requestPinAppWidget(android.content.ComponentName(ctx, app.spotted.widget.SpottedWidgetReceiver::class.java), null, null)
    }

    /** A monthly subscription, paid on this day of the month for the last [months] months. */
    fun addSubscription(name: String, t: String, monthly: Double, months: Int) = viewModelScope.launch {
        val start = LocalDate.now().minusMonths((months - 1).coerceAtLeast(0).toLong())
        store.add(
            Scan(
                id = UUID.randomUUID().toString(), at = System.currentTimeMillis(), day = start.toString(),
                kind = "subscription", title = name, total = monthly,
                hits = listOf(Hit(t, listOf(name), monthly, "subscription")),
            )
        )
        toast("Added $name")
    }

    /** The user corrects which company a receipt line belongs to (null: none). */
    fun fixLine(scanId: String, index: Int, t: String?) = viewModelScope.launch {
        val scan = store.scans.value.firstOrNull { it.id == scanId } ?: return@launch
        val firstPriced = scan.rows.indexOfFirst { it.amount != null }.let { if (it < 0) scan.rows.size else it }
        val rows = scan.rows.mapIndexed { i, r ->
            when {
                i != index -> if (i < firstPriced && t != null && index < firstPriced && r.role == "store") r.copy(t = null, role = null) else r
                t == null -> r.copy(t = null, role = null)
                i < firstPriced && r.amount == null -> r.copy(t = t, role = "store")
                catalog.byTicker[t]?.kind == "card" -> r.copy(t = t, role = "card")
                else -> r.copy(t = t, role = "item")
            }
        }
        val (hits, unmatched) = ReceiptParser.hitsFrom(rows, scan.total)
        val title = rows.firstOrNull { it.role == "store" }?.t?.let { catalog.byTicker[it]?.short } ?: "Receipt"
        store.add(scan.copy(rows = rows, hits = hits, unmatched = unmatched, title = title))
    }

    fun deleteScan(id: String) = viewModelScope.launch { store.delete(id); back() }
    fun clearSamples() = viewModelScope.launch { store.clearSamples() }

    // ---------- buying an xStock ----------
    private val _buy = MutableStateFlow<BuyState?>(null)
    val buy: StateFlow<BuyState?> = _buy.asStateFlow()
    private var quoteJob: Job? = null

    fun openBuy(t: String, usd: Double) {
        val q = market.value.c[t]
        if (q != null && q.liq <= 0L && q.prem == null) return // no Solana pool: the company page explains
        val w = _wallet.value
        val pay = when {
            w.seeker -> "SKR"
            w.loaded && (w.balances[Mints.USDC] ?: 0.0) < usd && w.sol > 0.02 -> "SOL"
            else -> "USDC"
        }
        _buy.value = BuyState(t, usd.coerceAtLeast(1.0), pay = pay)
        requestQuote()
        fitToWallet()
    }
    fun closeBuy() { quoteJob?.cancel(); _buy.value = null }
    fun setBuyAmount(usd: Double) { _buy.update { it?.copy(usd = usd, quote = null, error = null, sig = null, fitted = null) }; requestQuote() }
    fun setPay(pay: String) { _buy.update { it?.copy(pay = pay, quote = null, error = null, sig = null, fitted = null) }; requestQuote() }

    private fun payAmountAtomic(b: BuyState): Long = when (b.pay) {
        "SKR" -> ((b.usd / (market.value.skr ?: 0.0086)) * 1_000_000).roundToLong()
        "SOL" -> ((b.usd / (market.value.sol ?: 150.0)) * 1_000_000_000).roundToLong()
        else -> (b.usd * 1_000_000).roundToLong()
    }

    fun requestQuote() {
        val b = _buy.value ?: return
        val c = catalog.byTicker[b.t] ?: return
        quoteJob?.cancel()
        quoteJob = viewModelScope.launch {
            _buy.update { it?.copy(quoting = true, error = null) }
            try {
                val q = jupiter.quote(Mints.payMint(b.pay), c.mint, payAmountAtomic(b))
                _buy.update { if (it?.t == b.t && it.usd == b.usd && it.pay == b.pay) it.copy(quote = q, quoting = false) else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _buy.update { it?.copy(quoting = false, error = "No route right now. ${e.message?.take(80) ?: ""}".trim()) }
            }
        }
    }

    fun confirmBuy(host: ComponentActivity) = host.lifecycleScope.launch {
        val b = _buy.value ?: return@launch
        val q = b.quote ?: return@launch
        val user = _wallet.value.address ?: return@launch toast("Connect a wallet first")
        _buy.update { it?.copy(step = "Building the swap", error = null) }
        try {
            val tx = jupiter.swapTransaction(q, user)
            _buy.update { it?.copy(step = "Approve in your wallet") }
            val sig = signAndSend(host, tx)
            _buy.update { it?.copy(step = "Confirming on Solana") }
            val ok = awaitConfirmed(sig)
            store.addBuy(Buy(sig, b.t, b.usd, b.pay, System.currentTimeMillis(), q.outAmount / (catalog.byTicker[b.t]?.unit ?: 1e8)))
            _buy.update { it?.copy(step = null, sig = sig, confirmed = ok) }
            loadBalances(user)
        } catch (e: SeekerConnectException) {
            _buy.update { it?.copy(step = null, error = if (e.code.name == "CANCELLED") null else "Wallet: ${e.code.name.lowercase().replace('_', ' ')}") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "buy", e)
            _buy.update { it?.copy(step = null, error = e.message ?: "Swap failed") }
            requestQuote()
        }
    }

    /** Why the wallet can't pay [atomic] of [pay], if it can't (balances are read when the wallet connects). */
    fun shortfall(pay: String, atomic: Long): String? {
        val w = _wallet.value
        if (!w.loaded) return null
        val have = when (pay) { "SOL" -> w.sol; else -> w.balances[Mints.payMint(pay)] ?: 0.0 }
        val need = atomic / Mints.payUnit(pay) + if (pay == "SOL") 0.003 else 0.0
        if (have >= need) return null
        if (spendable(w).values.all { it < 1.02 }) return "This wallet has less than $1 in USDC, SOL or SKR. Add about $2 of SOL to try a real buy; you can still sign to see the flow."
        val hint = if (pay != "SOL" && w.sol > 0.01) " Try paying with SOL." else ""
        return "Not enough $pay: this needs ${app.spotted.ui.tokens(need)}, the wallet has ${app.spotted.ui.tokens(have)}.$hint"
    }

    /** Most Seeker wallets sign and submit in one step; older ones only sign, so we submit. */
    private suspend fun signAndSend(host: ComponentActivity, tx: ByteArray): String = try {
        Base58.encodeToString(seeker.signAndSendTransactions(host, listOf(tx)).single())
    } catch (e: SeekerConnectException) {
        if (e.code.name != "WALLET_ERROR") throw e
        rpc.send(seeker.signTransactions(host, listOf(tx)).single())
    }

    /** True once Solana confirms it; false if it is still unknown after ~45 s (it may land later). */
    private suspend fun awaitConfirmed(sig: String): Boolean {
        repeat(30) {
            when (runCatching { rpc.status(sig) }.getOrNull()) {
                "confirmed", "finalized" -> return true
                "failed" -> error("The swap failed on-chain. Nothing was spent.")
            }
            delay(1500)
        }
        return false
    }

    companion object { const val TAG = "Spotted" }
}
