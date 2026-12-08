package app.spotted.data

import android.content.Context
import app.spotted.BuildConfig
import app.spotted.core.Catalog
import app.spotted.core.CompanyFile
import app.spotted.core.Market
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Company catalog (bundled) and market data: the bundled snapshot first, then the latest file the
 * daily CoinGecko job published, then live onchain prices from CoinGecko's GeckoTerminal API.
 */
class MarketRepo(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = File(context.filesDir, "market.json")

    val catalog: Catalog by lazy {
        val text = context.assets.open("companies.json").bufferedReader().use { it.readText() }
        Catalog(json.decodeFromString(CompanyFile.serializer(), text).companies)
    }

    private val _market = MutableStateFlow(loadLocal())
    val market: StateFlow<Market> = _market.asStateFlow()

    /** Live 24h-fresh prices are good; a failure just keeps what we had. */
    private val _live = MutableStateFlow<Map<String, Double>>(emptyMap())
    val live: StateFlow<Map<String, Double>> = _live.asStateFlow()

    fun loadLocal(): Market {
        val text = runCatching { cache.readText() }.getOrNull()
            ?: context.assets.open("market.json").bufferedReader().use { it.readText() }
        return runCatching { json.decodeFromString(Market.serializer(), text) }
            .getOrElse { json.decodeFromString(Market.serializer(), context.assets.open("market.json").bufferedReader().use { r -> r.readText() }) }
    }

    suspend fun refresh(): Boolean {
        val ok = runCatching {
            val text = Http.retrying { Http.request(BuildConfig.DATA_URL) }
            val m = json.decodeFromString(Market.serializer(), text)
            if (m.updated >= _market.value.updated) {
                withContext(Dispatchers.IO) { cache.writeText(text) }
                _market.value = m
            }
        }.isSuccess
        refreshLive()
        return ok
    }

    /** Current prices of every xStock straight from Solana pools, via the GeckoTerminal API. */
    suspend fun refreshLive() {
        val byMint = catalog.companies.associateBy { it.mint }
        val out = HashMap<String, Double>()
        for (chunk in catalog.companies.chunked(30)) {
            runCatching {
                val url = "https://api.geckoterminal.com/api/v2/simple/networks/solana/token_price/" + chunk.joinToString(",") { it.mint }
                val root = json.parseToJsonElement(Http.request(url)).jsonObject
                val prices = root["data"]?.jsonObject?.get("attributes")?.jsonObject?.get("token_prices") as? JsonObject
                prices?.forEach { (mint, v) ->
                    val p = v.jsonPrimitive.contentOrNull?.toDoubleOrNull()
                    val c = byMint[mint] ?: byMint.entries.firstOrNull { it.key.equals(mint, true) }?.value
                    if (p != null && p > 0 && c != null) out[c.t] = p
                }
            }
        }
        if (out.isNotEmpty()) {
            _live.value = out
            val m = _market.value
            // A live pool price far from CoinGecko's (a stale or broken pool) is ignored.
            _market.value = m.copy(c = m.c.mapValues { (t, q) ->
                val ref = q.pc ?: q.p
                out[t]?.takeIf { ref == null || kotlin.math.abs(it / ref - 1) < 0.2 }?.let { q.copy(p = it, pc = ref) } ?: q
            })
        }
    }
}
