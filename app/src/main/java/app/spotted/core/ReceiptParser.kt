package app.spotted.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max

/** One line of text found by OCR, with its box in image pixels. */
data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val angle: Float = 0f) {
    val cy get() = (top + bottom) / 2
    val cx get() = (left + right) / 2
    val height get() = bottom - top
}

/** A printed row of the receipt, rebuilt from OCR lines that sit at the same height. */
@Serializable
data class Row(val text: String, val label: String, val amount: Double? = null, val t: String? = null, val role: String? = null)

/** Money (or a sighting) attributed to one company. role: store, item, card, label. */
@Serializable
data class Hit(val t: String, val labels: List<String>, val amount: Double, val role: String)

data class ParsedReceipt(
    val rows: List<Row>,
    val merchant: String?,
    val total: Double?,
    val currency: String,
    val date: LocalDate?,
    val hits: List<Hit>,
    /** Money on the receipt we could not tie to a listed company. */
    val unmatched: Double,
)

/**
 * Turns OCR output of a receipt into who-got-the-money.
 *
 * The store gets what is left after the brands we can name on item lines, so a $31.85 Walmart run
 * with a $2.48 Coke is $2.48 to Coca-Cola and $29.37 to Walmart. Card networks are noted, not paid.
 */
class ReceiptParser(private val catalog: Catalog, private val today: LocalDate = LocalDate.now()) {

    fun parse(lines: List<OcrLine>): ParsedReceipt {
        val rows = groupRows(lines)
        val currency = currencyOf(rows.joinToString("\n") { it.text })
        val date = rows.firstNotNullOfOrNull { findDate(it.text, currency) }

        val totalIdx = totalRow(rows)
        val subIdx = rows.indexOfFirst { it.amount != null && subtotalWord.containsMatchIn(Catalog.normalize(it.label)) }.takeIf { it >= 0 }
        // When the TOTAL line is unreadable (smudged, "TOTAL 50.(0"), subtotal plus tax still gives it.
        val total = totalIdx?.let { rows[it].amount } ?: subIdx?.let { impliedTotal(rows, it) }
        val firstPriced = rows.indexOfFirst { it.amount != null && !isMeta(it.label) }.let { if (it < 0) rows.size else it }
        val headerEnd = minOf(max(firstPriced, 1), 8)

        // The store: a name in the header (weak terms allowed there), else a store or service named anywhere.
        val merchant: Catalog.Match? = (0 until minOf(headerEnd, rows.size)).firstNotNullOfOrNull { i ->
            catalog.match(rows[i].text, allowWeak = true).firstOrNull { it.company.kind != "card" }
        } ?: (0 until minOf(headerEnd, rows.size) - 1).firstNotNullOfOrNull { i ->
            // A logo OCR'd as two lines ("WHOLE" / "FOODS").
            catalog.match(rows[i].text + " " + rows[i + 1].text, allowWeak = false).firstOrNull { it.company.kind == "store" }
        } ?: (0 until minOf(headerEnd, rows.size, 3)).firstNotNullOfOrNull { i -> catalog.fuzzyStore(rows[i].text) }
        ?: rows.asSequence()
            .filter { it.amount == null }
            .flatMap { catalog.match(it.text, allowWeak = false).asSequence() }
            .firstOrNull { it.company.kind == "store" || it.company.kind == "service" }
        ?: storeBySignature(rows)
        val merchantT = merchant?.company?.t

        val out = rows.toMutableList()
        val items = LinkedHashMap<String, Pair<MutableList<String>, Double>>()
        val cards = LinkedHashSet<String>()
        val itemEnd = totalIdx ?: subIdx ?: rows.size

        rows.forEachIndexed { i, row ->
            val inHeader = i < headerEnd
            val matches = catalog.match(row.text, allowWeak = inHeader)
            val card = matches.firstOrNull { it.company.kind == "card" }
            if (card != null && !inHeader) {
                cards += card.company.t
                out[i] = row.copy(t = card.company.t, role = "card")
                return@forEachIndexed
            }
            if (inHeader && merchantT != null && (matches.any { it.company.t == merchantT } || i < 3 && catalog.fuzzyStore(row.text)?.company?.t == merchantT)) {
                out[i] = row.copy(t = merchantT, role = "store")
                return@forEachIndexed
            }
            val amt = row.amount
            if (i >= itemEnd || amt == null || amt <= 0 || isMeta(row.label)) return@forEachIndexed
            // The store's own brands may be ordinary words (Husky, Great Value); count them for the store.
            val m = matches.firstOrNull { it.company.kind != "card" }
                ?: merchantT?.let { mt -> catalog.match(row.text, allowWeak = true).firstOrNull { it.company.t == mt } }
                ?: upcMaker(row.text)?.let { t -> catalog.byTicker[t]?.let { Catalog.Match(it, "UPC") } }
                ?: return@forEachIndexed
            out[i] = row.copy(t = m.company.t, role = if (m.company.t == merchantT) "store" else "item")
            if (m.company.t == merchantT) return@forEachIndexed // store brands are the store's money
            val prev = items[m.company.t]
            if (prev == null) items[m.company.t] = mutableListOf(row.label) to amt
            else { prev.first += row.label; items[m.company.t] = prev.first to prev.second + amt }
        }

        // A store named outside the header (a footer, "thank you for shopping at…") still owns its row.
        if (merchantT != null && out.none { it.role == "store" }) {
            val i = out.indexOfFirst { it.amount == null && catalog.match(it.text, allowWeak = false).any { m -> m.company.t == merchantT } }
            if (i >= 0) out[i] = out[i].copy(t = merchantT, role = "store")
        }
        val itemSum = items.values.sumOf { it.second }
        val spend = total ?: rows.subList(0, itemEnd).filter { it.amount != null && it.amount > 0 && !isMeta(it.label) }.sumOf { it.amount!! }
        val hits = mutableListOf<Hit>()
        items.forEach { (t, v) -> hits += Hit(t, v.first.distinct(), round2(v.second), "item") }
        var unmatched = max(0.0, spend - itemSum)
        if (merchant != null) {
            hits.add(0, Hit(merchant.company.t, emptyList(), round2(unmatched), "store"))
            unmatched = 0.0
        }
        cards.filter { c -> hits.none { it.t == c } }.forEach { hits += Hit(it, listOf("Card payment"), 0.0, "card") }

        return ParsedReceipt(out, merchant?.company?.short, total, currency, date, hits, round2(unmatched))
    }

    // ---- rows ----

    fun groupRows(lines: List<OcrLine>): List<Row> {
        if (lines.isEmpty()) return emptyList()
        // A photo is rarely square to the receipt: a 3° tilt moves the price at the right edge a whole
        // line down from its label. Undo the receipt's tilt (the median line angle) before pairing.
        val tilt = Math.toRadians(lines.map { it.angle.toDouble() }.sorted()[lines.size / 2])
        val k = kotlin.math.tan(tilt)
        fun y(l: OcrLine) = l.cy - k * l.cx
        val heights = lines.map { it.height }.sorted()
        val h = heights[heights.size / 2].coerceAtLeast(1)
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { y(it) }
        val groups = mutableListOf<MutableList<OcrLine>>()
        for (l in sorted) {
            val g = groups.lastOrNull()
            if (g != null && abs(g.map { y(it) }.average() - y(l)) < h * 0.55) g += l else groups += mutableListOf(l)
        }
        return groups.map { g ->
            val text = g.sortedBy { it.left }.joinToString("  ") { it.text.trim() }
            val (label, amount) = splitAmount(text)
            Row(text, label, amount)
        }
    }

    // ---- amounts ----

    private val gluedTail = Regex("""(\d[.,]\d{2})[A-Za-z]{1,8}$""")
    private val trailingCodes = Regex("""(\s+[A-Z*#]{1,2}|\s*[*])+$""")
    private val priceAtEnd = Regex("""(-)?\s?[$€£]?\s?(-)?(\d{1,5}(?:[.,]\d{3})*[.,]\d{2})\s?(?:[$€£]|EUR|USD|GBP)?(-)?$""")
    private val leadingQty = Regex("""^\s*(\d{1,3}\s*[xX@]\s+|\d{1,3}\s*@\s*|\d{1,2}\s+(?=[A-Za-z]))""")

    fun splitAmount(text: String): Pair<String, Double?> {
        // OCR glues stray marks to the last price ("26.60lo", "35.05Gtel"): drop letters right after it.
        val t = text.trim().replace(gluedTail, "$1").replace(trailingCodes, "").trim()
        val m = priceAtEnd.find(t) ?: return text.trim() to null
        val neg = m.groupValues[1].isNotEmpty() || m.groupValues[2].isNotEmpty() || m.groupValues[4].isNotEmpty()
        val value = parseNumber(m.groupValues[3]) ?: return text.trim() to null
        val label = t.substring(0, m.range.first).replace(leadingQty, "").trim().trimEnd('$', '€', '£').trim()
        return label to if (neg) -value else value
    }

    fun parseNumber(s: String): Double? {
        val lastSep = max(s.lastIndexOf('.'), s.lastIndexOf(','))
        if (lastSep < 0) return s.toDoubleOrNull()
        val whole = s.substring(0, lastSep).replace(".", "").replace(",", "")
        return "$whole.${s.substring(lastSep + 1)}".toDoubleOrNull()
    }

    // OCR misreads it often ("SUBIOAL", "SUBT0TAL").
    /**
     * Walmart and others print each item's barcode number next to its short name ("DAUN ORIG 003700011045"),
     * and the first six digits of a UPC name the maker (GS1 company prefix). That finds P&G in "DAUN ORIG"
     * and "PAPER TOWEL", where the name alone says nothing.
     */
    fun upcMaker(text: String): String? {
        for (m in upcToken.findAll(text.uppercase())) {
            var d = m.value.replace('O', '0')
            if (d.length == 13 && d.startsWith("0")) d = d.substring(1)          // EAN-13 of a US product
            if (d.length == 12 && d.startsWith("00")) d = d.substring(1)         // Walmart: a 0, then the UPC without its check digit
            if (d.length < 11) continue
            upcPrefixes[d.take(6)]?.let { return it }
        }
        return null
    }

    private val upcToken = Regex("""(?<![0-9A-Z])[0O][0-9O]{10,12}(?![0-9])""")
    private val upcPrefixes = mapOf(
        "037000" to "PG",                                                   // Procter & Gamble
        "049000" to "KO", "025000" to "KO",                                 // Coca-Cola, Minute Maid
        "012000" to "PEP", "028400" to "PEP", "030000" to "PEP", "052000" to "PEP", // Pepsi, Frito-Lay, Quaker, Gatorade
        "078742" to "WMT", "068113" to "WMT", "060383" to "WMT",           // Great Value, Equate, Great Value Canada
        "096619" to "COST",                                                 // Kirkland Signature
        "070074" to "ABT",                                                  // Abbott (Ensure, Similac)
        "041333" to "BRK",                                                  // Duracell
        "762111" to "SBUX",                                                 // Starbucks coffee
    )

    private val subtotalWord = Regex("""\b(SUB ?TOTAL|SUBTOTAAL|SUB ?[A-Z0-9]{2,4}AL)\b""")
    private val tenderWord = Regex("""\b(TEND|TENDER|CASH|DEBIT|CREDIT|CHANGE|VISA|MASTERCARD|AMEX)\b""")
    private val taxWord = Regex("""\b(TAX|IVA|VAT|GST|HST|PST)\b""")
    /** Whole Foods prints the total as "**** TAX .93 BAL 45.44". */
    private val taxThenBalance = Regex("""\bTAX\b.*\bBAL\b""")

    /** Subtotal plus the first tax line printed under it (receipts that also print TOTAL TAX are not double counted). */
    private fun impliedTotal(rows: List<Row>, subIdx: Int): Double? {
        val sub = rows[subIdx].amount ?: return null
        val after = rows.drop(subIdx + 1).take(8)
        val taxRows = after.takeWhile { !tenderWord.containsMatchIn(Catalog.normalize(it.label)) }
            .filter { it.amount != null && taxWord.containsMatchIn(Catalog.normalize(it.label)) }
        val tax = taxRows.firstOrNull { Catalog.normalize(it.label).contains("TOTAL TAX") }?.amount ?: taxRows.sumOf { it.amount!! }
        return round2(sub + if (tax in 0.0..sub * 0.25) tax else 0.0)
    }

    /**
     * Store logos are pictures and often OCR badly ("COSTS" for COSTCO), but each chain prints its own
     * boilerplate. Two different fingerprints of the same chain name the store.
     */
    private fun storeBySignature(rows: List<Row>): Catalog.Match? {
        val text = rows.map { it.text.uppercase() }
        val best = signatures.mapNotNull { (t, pats) ->
            val rowsHit = pats.map { p -> text.count { p.containsMatchIn(it) } }
            // Distinct fingerprints, plus one when a single one repeats down the receipt (Costco's "KS" items).
            val n = rowsHit.count { it > 0 } + if (rowsHit.any { it >= 3 }) 1 else 0
            if (n >= 2) catalog.byTicker[t]?.let { it to n } else null
        }.maxByOrNull { it.second } ?: return null
        return Catalog.Match(best.first, "receipt layout")
    }

    private val signatures: Map<String, List<Regex>> = mapOf(
        "WMT" to listOf("""\bTC# ?\d""", """\bST# ?\d.*\bOP# ?\d""", """ITEMS SOLD""", """^GV """, """WAL ?MART\.?COM""", """SAVE MONEY\. ?LIVE BETTER""", """LOW PRICES YOU CAN TRUST"""),
        "COST" to listOf("""^(E\s+)?\d{4,7} KS """, """\bWHSE""", """TOTAL NUMBER OF ITEMS SOLD""", """BOTT?[O0I]M [O0]F BASKET""", """ITEM COUNT \d""", """\bMEMBER \d{6,}""", """INSTANT SAVINGS"""),
        "AMZN" to listOf("""\bTAX\b.*\bBAL\b""", """WHOLE ?FOODS""", """WFM""", """PRIME MEMBER""", """AMAZON"""),
        "HD" to listOf("""HOMEDEPOT\.COM""", """PRO ?XTRA""", """HOME DEPOT"""),
    ).mapValues { (_, l) -> l.map { Regex(it) } }

    private val totalWords = Regex("""\b(TOTAL|TOTAAL|TOTALE|SUMME|IMPORTE|A PAGAR|BALANCE DUE|AMOUNT DUE|TOTAL DUE|GRAND TOTAL|MONTANT)\b""")
    private val notTotal = Regex("""\b(SUB ?TOTAL|SUBTOTAAL|TOTAL (TAX|SAVINGS|SAVED|ITEMS|DISCOUNT)|ITEMS|ARTICULOS|ARTÍCULOS|IVA|VAT|TAX|AHORRO|DESCUENTO|BASE)\b""")
    private val metaWords = Regex("""\b(SUB ?TOTAL|TOTAL|TAX|IVA|VAT|CASH|CHANGE|CAMBIO|EFECTIVO|ENTREGADO|TENDER|TENDERED|DEBIT|CREDIT|CARD|TARJETA|VISA|MASTERCARD|AMEX|BALANCE|SAVINGS|AHORRO|DESCUENTO|DISCOUNT|COUPON|TIP|PROPINA|ROUND|REDONDEO|AUTH|APPROVED|AID|TC|REF|BASE|NET|PAID|PAGADO|IMPORTE|A PAGAR)\b""")

    private fun isMeta(label: String) = metaWords.containsMatchIn(Catalog.normalize(label))

    fun totalRow(rows: List<Row>): Int? {
        val cands = rows.withIndex().filter { (_, r) ->
            val n = Catalog.normalize(r.label)
            r.amount != null && r.amount > 0 && (totalWords.containsMatchIn(n) && !notTotal.containsMatchIn(n) || taxThenBalance.containsMatchIn(n))
        }
        return cands.maxByOrNull { it.value.amount!! }?.index
    }

    // ---- currency and date ----

    fun currencyOf(text: String): String {
        val counts = mapOf("€" to text.count { it == '€' } + Regex("""\bEUR\b""").findAll(text).count(),
            "£" to text.count { it == '£' } + Regex("""\bGBP\b""").findAll(text).count(),
            "$" to text.count { it == '$' } + Regex("""\bUSD\b""").findAll(text).count())
        val best = counts.maxByOrNull { it.value }!!
        if (best.value > 0) return best.key
        return if (Regex("""\b(IVA|NIF|CIF|EUROS?)\b""").containsMatchIn(text.uppercase())) "€" else "$"
    }

    private val ymd = Regex("""\b(20\d{2})\s?[-/.]\s?(\d{1,2})\s?[-/.]\s?(\d{1,2})\b""")
    private val dmy = Regex("""\b(\d{1,2})\s?[-/.]\s?(\d{1,2})\s?[-/.]\s?(\d{4}|\d{2})\b""")

    private val months = mapOf(
        "JAN" to 1, "ENE" to 1, "FEB" to 2, "MAR" to 3, "APR" to 4, "ABR" to 4, "MAY" to 5, "JUN" to 6, "JUL" to 7,
        "AUG" to 8, "AGO" to 8, "SEP" to 9, "OCT" to 10, "NOV" to 11, "DEC" to 12, "DIC" to 12,
    )
    private val monthDay = Regex("""\b([A-Za-z]{3})[a-z]*\.?\s+(\d{1,2}),?\s*(20\d{2})\b""")
    private val dayMonth = Regex("""\b(\d{1,2})\s+(?:de\s+)?([A-Za-z]{3})[a-z]*\.?\s+(?:de\s+)?(20\d{2})\b""")

    fun findDate(text: String, currency: String): LocalDate? {
        monthDay.find(text)?.let { m -> months[m.groupValues[1].uppercase()]?.let { mo -> date(m.groupValues[3].toInt(), mo, m.groupValues[2].toInt())?.let { return it } } }
        dayMonth.find(text)?.let { m -> months[m.groupValues[2].uppercase()]?.let { mo -> date(m.groupValues[3].toInt(), mo, m.groupValues[1].toInt())?.let { return it } } }
        ymd.find(text)?.let { m -> date(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { return it } }
        val m = dmy.find(text) ?: return null
        val a = m.groupValues[1].toInt()
        val b = m.groupValues[2].toInt()
        var y = m.groupValues[3].toInt()
        if (y < 100) y += 2000
        val monthFirst = when {
            a > 12 -> false
            b > 12 -> true
            else -> currency == "$"
        }
        return if (monthFirst) date(y, a, b) else date(y, b, a)
    }

    private fun date(y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(y, m, d) }.getOrNull()
        ?.takeIf { !it.isAfter(today) && it.isAfter(today.minusYears(3)) }

    private fun round2(x: Double) = Math.round(x * 100) / 100.0

    companion object {
        /**
         * Who got the money, from rows already tagged with companies: used after the user fixes a line.
         * Same rule as [parse]: named brands get their lines, the store gets what is left, card networks a mention.
         */
        fun hitsFrom(rows: List<Row>, total: Double?): Pair<List<Hit>, Double> {
            val storeT = rows.firstOrNull { it.role == "store" && it.t != null }?.t
            val items = LinkedHashMap<String, Pair<MutableList<String>, Double>>()
            for (r in rows) {
                val t = r.t ?: continue
                val a = r.amount ?: continue
                if (r.role != "item" || a <= 0 || t == storeT) continue
                val prev = items[t]
                if (prev == null) items[t] = mutableListOf(r.label) to a
                else { prev.first += r.label; items[t] = prev.first to prev.second + a }
            }
            val itemSum = items.values.sumOf { it.second }
            val spend = total ?: rows.filter { it.role != "card" }.mapNotNull { it.amount }.filter { it > 0 }.sum()
            val hits = mutableListOf<Hit>()
            var unmatched = max(0.0, spend - itemSum)
            if (storeT != null) { hits += Hit(storeT, emptyList(), Math.round(unmatched * 100) / 100.0, "store"); unmatched = 0.0 }
            items.forEach { (t, v) -> hits += Hit(t, v.first.distinct(), Math.round(v.second * 100) / 100.0, "item") }
            rows.filter { it.role == "card" && it.t != null }.map { it.t!! }.distinct()
                .filter { c -> hits.none { it.t == c } }.forEach { hits += Hit(it, listOf("Card payment"), 0.0, "card") }
            return hits to Math.round(unmatched * 100) / 100.0
        }
    }
}
