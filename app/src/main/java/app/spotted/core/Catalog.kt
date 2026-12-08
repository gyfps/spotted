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
) {
    /** A few of its brands, for display ("Sprite, Fanta, Powerade…"). */
    fun brandNames(max: Int = 12): List<String> = terms.asSequence()
        .filter { !it.startsWith("~") }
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
        .flatMap { c -> c.terms.map { raw -> Term(" " + normalize(raw.removePrefix("~")) + " ", raw.startsWith("~"), c) } }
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
        val out = LinkedHashMap<String, Match>()
        for (term in terms) {
            if (term.weak && !allowWeak) continue
            if (term.company.t in out) continue
            if (hay.contains(term.needle)) out[term.company.t] = Match(term.company, term.needle.trim())
        }
        return out.values.toList()
    }

    companion object {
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
