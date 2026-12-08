package app.spotted.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Daily market data for every company, built from the CoinGecko API (see scripts/build-data.mjs). */
@Serializable
data class Quote(
    val p: Double? = null,
    val ch: Double? = null,
    val ch7: Double? = null,
    val ch30: Double? = null,
    val mc: Long = 0,
    val v: Long = 0,
    val liq: Long = 0,
    val h: List<Double?> = emptyList(),
    /** CoinGecko's aggregated price, kept when [p] is replaced by a live pool price. */
    val pc: Double? = null,
    /** Top Solana pool (GeckoTerminal) and its DEX. */
    val pool: String? = null,
    val dex: String? = null,
    /** What a $10 Jupiter buy paid per token over CoinGecko's price, in %, at the last data build. */
    val prem: Double? = null,
) {
    val coingecko: Double? get() = pc ?: p
}

@Serializable
data class Market(
    val updated: String = "",
    val source: String = "CoinGecko API",
    val start: String,
    val c: Map<String, Quote> = emptyMap(),
    /** US dollars per unit of currency, from CoinGecko exchange rates. */
    val fx: Map<String, Double> = emptyMap(),
    /** SKR price in USD. */
    val skr: Double? = null,
    /** SOL price in USD. */
    val sol: Double? = null,
    /** Fair-price survey across all companies: how many, how many over 1.5%, median premium. */
    val fair: Fair? = null,
) {
    private val startDay: LocalDate by lazy { LocalDate.parse(start) }

    fun price(t: String): Double? = c[t]?.p ?: c[t]?.h?.lastOrNull { it != null }

    /** Close on [date], or the nearest earlier one; clamps to the history we have. */
    fun priceOn(t: String, date: LocalDate): Double? {
        val h = c[t]?.h ?: return price(t)
        if (h.isEmpty()) return price(t)
        var i = ChronoUnit.DAYS.between(startDay, date).toInt().coerceIn(0, h.size - 1)
        while (i >= 0) { h[i]?.let { return it }; i-- }
        return h.firstOrNull { it != null } ?: price(t)
    }

    fun dayOf(i: Int): LocalDate = startDay.plusDays(i.toLong())

    fun usd(amount: Double, currency: String): Double = when (currency) {
        "€" -> amount * (fx["eur"] ?: 1.08)
        "£" -> amount * (fx["gbp"] ?: 1.27)
        else -> amount
    }
}

@Serializable
data class Fair(val n: Int = 0, val over15: Int = 0, val median: Double? = null)

/** A saved scan: a receipt, or a product spotted with the camera. */
@Serializable
data class Scan(
    val id: String,
    val at: Long,
    /** ISO day the money was spent: the receipt's printed date, else the scan day. */
    val day: String,
    val kind: String,
    val title: String,
    val currency: String = "$",
    val total: Double? = null,
    val hits: List<Hit> = emptyList(),
    val rows: List<Row> = emptyList(),
    val unmatched: Double = 0.0,
    val sample: Boolean = false,
)

/** What a company got from you, and what that money would be worth as its stock. */
data class Position(
    val t: String,
    val spentUsd: Double,
    val shares: Double,
    val valueUsd: Double,
    val receipts: Int,
    val sightings: Int,
    val labels: List<String>,
    val firstDay: LocalDate,
) {
    val gain get() = valueUsd - spentUsd
    val gainPct get() = if (spentUsd > 0) gain / spentUsd * 100 else 0.0
}

data class ShadowPortfolio(
    val positions: List<Position>,
    val spentUsd: Double,
    val valueUsd: Double,
    /** Daily value of the shadow portfolio since the first purchase: (day, spent so far, value). */
    val series: List<Triple<LocalDate, Double, Double>>,
) {
    val gain get() = valueUsd - spentUsd
    val gainPct get() = if (spentUsd > 0) gain / spentUsd * 100 else 0.0
}

/**
 * The shadow portfolio: every dollar a receipt sent to a listed company, bought as that company's
 * stock at the close of the day it was spent, marked to today's price.
 */
object Shadow {
    /** Monthly payment days from [start] (inclusive) to [today]. */
    fun paymentDays(start: LocalDate, today: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var k = 0L
        while (true) {
            val d = start.plusMonths(k)
            if (d.isAfter(today) || k > 120) break
            out += d; k++
        }
        return out
    }

    /** What a subscription has cost so far. */
    fun subscriptionPaid(s: Scan, today: LocalDate = LocalDate.now()): Double {
        val start = runCatching { LocalDate.parse(s.day) }.getOrDefault(today)
        return paymentDays(start, today).size * s.hits.sumOf { it.amount }
    }

    fun build(scans: List<Scan>, market: Market, today: LocalDate = LocalDate.now()): ShadowPortfolio {
        class Acc(val t: String) {
            var spent = 0.0; var shares = 0.0; var receipts = 0; var sightings = 0
            val labels = LinkedHashSet<String>(); var first: LocalDate = today
        }
        val acc = LinkedHashMap<String, Acc>()
        data class Lot(val t: String, val day: LocalDate, val usd: Double, val shares: Double)
        val lots = mutableListOf<Lot>()

        for (s in scans) {
            val first = runCatching { LocalDate.parse(s.day) }.getOrDefault(today)
            // A subscription is a payment on the same day every month, from its start until today.
            val days = if (s.kind == "subscription") paymentDays(first, today) else listOf(first)
            for (day in days) for (h in s.hits) {
                if (market.c[h.t] == null && market.price(h.t) == null) continue
                val a = acc.getOrPut(h.t) { Acc(h.t) }
                a.labels += h.labels
                if (day.isBefore(a.first)) a.first = day
                if (h.amount <= 0) { a.sightings++; continue }
                val usd = market.usd(h.amount, s.currency)
                val px = market.priceOn(h.t, day) ?: continue
                a.spent += usd; a.shares += usd / px; a.receipts++
                lots += Lot(h.t, day, usd, usd / px)
            }
        }
        val positions = acc.values.map { a ->
            val px = market.price(a.t) ?: 0.0
            Position(a.t, a.spent, a.shares, a.shares * px, a.receipts, a.sightings, a.labels.toList(), a.first)
        }.sortedWith(compareByDescending<Position> { it.spentUsd }.thenByDescending { it.sightings })

        val series = mutableListOf<Triple<LocalDate, Double, Double>>()
        val first = lots.minOfOrNull { it.day }
        if (first != null) {
            var d: LocalDate = first
            while (!d.isAfter(today)) {
                var spent = 0.0; var value = 0.0
                for (l in lots) if (!l.day.isAfter(d)) {
                    spent += l.usd
                    value += l.shares * ((if (d == today) market.price(l.t) else market.priceOn(l.t, d)) ?: 0.0)
                }
                series += Triple(d, spent, value)
                d = d.plusDays(1)
            }
        }
        return ShadowPortfolio(positions, positions.sumOf { it.spentUsd }, positions.sumOf { it.valueUsd }, series)
    }
}
