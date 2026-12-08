package app.spotted.core

import kotlinx.serialization.Serializable
import java.text.Normalizer

/** A listed company, the things people buy from it, and its tokenized stock on Solana. */
@Serializable
data class Company(
    val t: String,
    val name: String,
    val short: String,
    val cg: String,
    val color: String,
    val kind: String,
    val terms: List<String>,
    val mint: String,
    val img: String? = null,
    val sym: String,
    /** Who tokenized it on Solana: xStocks (Backed), Ondo Global Markets or Backpack. */
    val iss: String = "xStocks",
    /** Token decimals on Solana. */
    val dec: Int = 8,
) {
    val unit: Double get() = Math.pow(10.0, dec.toDouble())

    /** A few of its brands, for display ("Sprite, Fanta, Powerade…"). */
    fun brandNames(max: Int = 12): List<String> = terms.asSequence()
        .filter { !it.startsWith("~") && !it.startsWith("^") }
        .map { Catalog.pretty(it) }
        .distinctBy { Catalog.normalize(it).replace(" ", "") }
        .filter { Catalog.normalize(it) != Catalog.normalize(short) }
        .take(max).toList()
}

@Serializable
data class CompanyFile(val companies: List<Company>)

/** Finds companies in free text (OCR'd receipt rows, product labels, Open Food Facts brands). */
class Catalog(val companies: List<Company>) {
    val byTicker: Map<String, Company> = companies.associateBy { it.t }

    private class Term(val needle: String, val weak: Boolean, val company: Company)

    private val terms: List<Term> = companies
        .flatMap { c -> c.terms.map { raw -> Term(" " + normalize(raw.removePrefix("~").removePrefix("^")) + " ", raw.startsWith("~"), c) } }
        .filter { it.needle.isNotBlank() }
        .sortedByDescending { it.needle.length }

    data class Match(val company: Company, val term: String)

    /**
     * Companies mentioned in [text], longest term first, each company once.
     * Weak terms are ordinary words too ("Apple", "Always", "Dawn"), so they only
     * count where the caller knows a brand name is likely (a receipt header, a label).
     */
    fun match(text: String, allowWeak: Boolean): List<Match> {
        val hay = " " + normalize(text) + " "
        if (hay.isBlank()) return emptyList()
        val fixed = " " + ocrLetters(hay.trim()) + " "
        val out = LinkedHashMap<String, Match>()
        for (term in terms) {
            if (term.weak && !allowWeak) continue
            if (term.company.t in out) continue
            if (hay.contains(term.needle) || fixed != hay && fixed.contains(term.needle)) out[term.company.t] = Match(term.company, term.needle.trim())
        }
        return out.values.toList()
    }

    /** OCR reads O as 0 and I as 1 inside words ("0ZEMPIC", "N1KE"); undo that in words that are mostly letters. */
    private fun ocrLetters(s: String): String = s.split(' ').joinToString(" ") { w ->
        val letters = w.count { it.isLetter() }
        val digits = w.count { it.isDigit() }
        if (letters >= 3 && digits in 1..2) w.map { when (it) { '0' -> 'O'; '1' -> 'I'; '5' -> 'S'; else -> it } }.joinToString("") else w
    }

    private val storeTerms: List<Term> = terms.filter {
        (it.company.kind == "store" || it.company.kind == "service") && it.needle.trim().replace(" ", "").length >= 5
    }

    /**
     * Store names in a receipt header, forgiving one or two OCR slips ("dALMART", "MCD0NALDS").
     * Only for headers: an item line is too short and too varied to guess at.
     */
    fun fuzzyStore(text: String): Match? {
        match(text, allowWeak = true).firstOrNull { it.company.kind != "card" }?.let { return it }
        val words = normalize(text).split(' ').filter { it.isNotEmpty() }
        var best: Pair<Match, Int>? = null
        for (i in words.indices) for (n in 1..3) {
            if (i + n > words.size) break
            val cand = words.subList(i, i + n).joinToString(" ")
            for (t in storeTerms) {
                val needle = t.needle.trim()
                if (kotlin.math.abs(needle.length - cand.length) > 2) continue
                val limit = if (needle.length >= 9) 2 else 1
                val d = distance(cand, needle, limit)
                if (d <= limit && (best == null || d < best.second)) best = Match(t.company, needle) to d
            }
        }
        return best?.first
    }

    companion object {
        /** Levenshtein distance, giving up early once it is over [limit]. */
        fun distance(a: String, b: String, limit: Int): Int {
            var prev = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val cur = IntArray(b.length + 1)
                cur[0] = i
                var rowMin = cur[0]
                for (j in 1..b.length) {
                    cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                    rowMin = minOf(rowMin, cur[j])
                }
                if (rowMin > limit) return limit + 1
                prev = cur
            }
            return prev[b.length]
        }

        /** Upper case, no accents, no apostrophes or dots, every other symbol a space. */
        fun normalize(s: String): String {
            val stripped = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            val sb = StringBuilder(stripped.length)
            for (ch in stripped.uppercase()) when {
                ch == '\'' || ch == '’' || ch == '`' || ch == '.' -> Unit
                ch.isLetterOrDigit() || ch == '&' -> sb.append(ch)
                else -> sb.append(' ')
            }
            return sb.toString().trim().replace(Regex(" +"), " ")
        }

        private val keepUpper = setOf("AMD", "IBM", "HDX", "NBC", "AWS", "RTX", "TV", "SK-II", "MSD", "AOL", "IMDB", "L&M", "H&S", "XOOM", "ZYN", "IQOS", "NYQUIL", "DAYQUIL", "ZZZQUIL", "SHEIN", "GEICO", "BOFA")
        private val special = mapOf(
            "MCDONALD'S" to "McDonald's", "MCFLURRY" to "McFlurry", "MCCAFE" to "McCafé", "MCNUGGETS" to "McNuggets",
            "MCCHICKEN" to "McChicken", "MCMUFFIN" to "McMuffin", "EGG MCMUFFIN" to "Egg McMuffin", "IPHONE" to "iPhone",
            "IPAD" to "iPad", "IMAC" to "iMac", "ICLOUD" to "iCloud", "MACBOOK" to "MacBook", "AIRPODS" to "AirPods",
            "YOUTUBE" to "YouTube", "WHATSAPP" to "WhatsApp", "LINKEDIN" to "LinkedIn", "GITHUB" to "GitHub",
            "PAYPAL" to "PayPal", "GEFORCE" to "GeForce", "POWERADE" to "Powerade", "FAIRLIFE" to "fairlife",
            "SMARTWATER" to "smartwater", "VITAMINWATER" to "vitaminwater", "BODYARMOR" to "BodyArmor",
            "NYQUIL" to "NyQuil", "DAYQUIL" to "DayQuil", "ZZZQUIL" to "ZzzQuil", "SUNCHIPS" to "SunChips",
            "POPCORNERS" to "PopCorners", "XFINITY" to "Xfinity", "UBER EATS" to "Uber Eats", "ORAL-B" to "Oral-B",
            "IQOS" to "IQOS", "ROBUX" to "Robux", "WETRANSFER" to "WeTransfer", "STREAMYARD" to "StreamYard",
            "TIDE PODS" to "Tide Pods", "COCA-COLA" to "Coca-Cola", "7UP" to "7UP", "NETSUITE" to "NetSuite",
            "FREESTYLE LIBRE" to "FreeStyle Libre", "PEDIASURE" to "PediaSure", "BINAXNOW" to "BinaxNOW",
        )

        /** "DIET COKE" -> "Diet Coke", keeping the casing brands actually use. */
        fun pretty(raw: String): String {
            val s = raw.removePrefix("~")
            special[s]?.let { return it }
            if (s in keepUpper) return s
            return s.split(' ').joinToString(" ") { w ->
                if (w in keepUpper || w.length <= 2 && w.any { it == '&' }) w
                else w.lowercase().replaceFirstChar { it.titlecase() }
            }
        }
    }
}
