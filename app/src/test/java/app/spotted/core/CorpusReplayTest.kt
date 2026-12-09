package app.spotted.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Photos of real receipts (public GitHub repositories, see scripts/corpus.py), as ML Kit read them on
 * an emulator (CorpusTest). Replaying that OCR output checks the parser against real paper: faded
 * thermal print, logos read as garbage, prices with stray marks glued on.
 */
class CorpusReplayTest {
    private val catalog: Catalog by lazy {
        val f = listOf("src/main/assets/companies.json", "app/src/main/assets/companies.json").map(::File).first { it.exists() }
        Catalog(Json { ignoreUnknownKeys = true }.decodeFromString(CompanyFile.serializer(), f.readText()).companies)
    }

    private fun parse(name: String): ParsedReceipt {
        val dir = listOf("src/test/resources/corpus", "app/src/test/resources/corpus").map(::File).first { it.exists() }
        val j = Json.parseToJsonElement(File(dir, "$name.json").readText()).jsonObject
        val lines = j["lines"]!!.jsonArray.map { it.jsonObject }.map { o: JsonObject ->
            OcrLine(o["text"]!!.jsonPrimitive.content, o["left"]!!.jsonPrimitive.int, o["top"]!!.jsonPrimitive.int,
                o["right"]!!.jsonPrimitive.int, o["bottom"]!!.jsonPrimitive.int, o["angle"]!!.jsonPrimitive.float)
        }
        return ReceiptParser(catalog, LocalDate.of(2026, 12, 8)).parse(lines)
    }

    /** file -> (store, total). A null store: the chain isn't listed (Trader Joe's, WinCo). A null total: not legible. */
    private val expected = mapOf(
        "basilbeirouti_fullsizerender" to ("Costco" to null),
        "basilbeirouti_fullsizerender2" to ("Costco" to null),
        "basilbeirouti_img_1259" to ("Costco" to null),
        "braunson_costco-ca" to ("Costco" to 76.65),
        "braunson_costco-us" to ("Costco" to 88.30),
        "braunson_sams-us" to ("Walmart" to 206.20),
        "braunson_walmart-bc" to ("Walmart" to 56.15),
        "braunson_walmart-ca" to ("Walmart" to 30.23),
        "braunson_walmart-us" to ("Walmart" to 35.74),
        "esther556_0" to ("Walmart" to 5.11),
        "esther556_1" to (null to 38.68),
        "esther556_2" to ("Walmart" to 49.90),
        "esther556_4" to ("Walmart" to 7.43),
        "esther556_5" to ("Amazon" to 28.28),
        "esther556_7" to ("Walmart" to 23.19),
        "esther556_8" to ("Costco" to 89.13),
        "esther556_11" to ("Amazon" to 45.44),
        "esther556_12" to ("Walmart" to 18.75),
        "esther556_13" to ("Walmart" to 50.00),
        "esther556_14" to ("Walmart" to 26.60),
        "esther556_15" to ("Walmart" to 12.58),
        "esther556_16" to ("Walmart" to 23.19),
        "esther556_17" to ("Walmart" to 38.68),
        "esther556_18" to ("Walmart" to 86.35),
        "esther556_19" to ("Walmart" to 35.05),
    )

    @Test fun `real receipts name the store and the total`() {
        val misses = expected.mapNotNull { (name, want) ->
            val r = parse(name)
            val okStore = r.merchant == want.first
            val okTotal = want.second == null || r.total != null && kotlin.math.abs(r.total - want.second!!) < 0.005
            if (okStore && okTotal) null else "$name: store ${r.merchant} (want ${want.first}), total ${r.total} (want ${want.second})"
        }
        println("corpus: ${expected.size - misses.size}/${expected.size} right")
        misses.forEach { println("  miss $it") }
        assertEquals(misses.joinToString("\n"), 0, misses.size)
    }

    @Test fun `barcode numbers on real receipts name the maker`() {
        val pg = parse("esther556_14").hits.firstOrNull { it.t == "PG" }  // DAUN ORIG 003700011045 (Dawn)
        assertEquals(5.97, pg!!.amount, 0.001)
        val p = ReceiptParser(catalog)
        assertEquals("PG", p.upcMaker("PAPER TOWEL  003700074637  18.97 X"))
        assertEquals("PEP", p.upcMaker("DORITOS NACH0 002840009089 F  4.98 N"))
        assertEquals("WMT", p.upcMaker("GV 2% MILK  007874235186F  3.48 N"))
        assertEquals(null, p.upcMaker("BANANAS  000000004011 KF  1.42 N"))
        assertEquals(null, p.upcMaker("TC# 5679 8348 6485 7828 2003"))
    }
}
