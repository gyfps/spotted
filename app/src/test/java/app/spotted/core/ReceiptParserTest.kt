package app.spotted.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class ReceiptParserTest {
    private val catalog: Catalog by lazy {
        val f = listOf("src/main/assets/companies.json", "app/src/main/assets/companies.json").map(::File).first { it.exists() }
        Catalog(kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(CompanyFile.serializer(), f.readText()).companies)
    }
    private val parser get() = ReceiptParser(catalog, LocalDate.of(2026, 12, 8))

    /** Lays a receipt out the way OCR returns it: labels and prices as separate boxes on the same row. */
    private fun lines(vararg rows: Pair<String, String?>): List<OcrLine> = rows.flatMapIndexed { i, (l, a) ->
        val y = 100 + i * 40
        listOfNotNull(
            OcrLine(l, 40, y, 40 + l.length * 16, y + 26),
            a?.let { OcrLine(it, 700, y + 2, 780, y + 28) },
        )
    }

    private val walmart = lines(
        "WALMART" to null, "SUPERCENTER #2481" to null, "08/14/2026 18:42" to null,
        "COKE ZERO 12PK" to "7.98", "DORITOS NACHO CHS" to "4.28", "TIDE PODS 42CT" to "13.97",
        "BANANAS 2.1 LB" to "1.14", "GATORADE COOL BLUE" to "1.48", "CHARMIN ULTRA 12" to "12.97",
        "GREAT VALUE EGGS" to "2.86", "APPLES GALA" to "3.10",
        "SUBTOTAL" to "47.78", "TAX" to "3.97", "TOTAL" to "51.75", "VISA TEND" to "51.75",
    )

    @Test fun `finds the store, the brands, the card and the total`() {
        val r = parser.parse(walmart)
        assertEquals(51.75, r.total!!, 0.001)
        assertEquals(LocalDate.of(2026, 8, 14), r.date)
        val byT = r.hits.associateBy { it.t }
        assertEquals(7.98, byT["KO"]!!.amount, 0.001)
        assertEquals(5.76, byT["PEP"]!!.amount, 0.001)
        assertEquals(26.94, byT["PG"]!!.amount, 0.001)
        assertEquals("store", byT["WMT"]!!.role)
        assertEquals(51.75 - 7.98 - 5.76 - 26.94, byT["WMT"]!!.amount, 0.01)
        assertEquals("card", byT["V"]!!.role)
        // "APPLES" on an item line is fruit, not Apple Inc.
        assertNull(byT["AAPL"])
    }

    @Test fun `money adds up to the total`() {
        val r = parser.parse(walmart)
        assertEquals(51.75, r.hits.sumOf { it.amount } + r.unmatched, 0.01)
    }

    @Test fun `unknown store leaves the rest unmatched`() {
        val r = parser.parse(lines(
            "NEIGHBORHOOD PHARMACY" to null, "11/09/2026 09:03" to null,
            "ENSURE PLUS 6PK" to "11.99", "CREST 3D WHITE" to "5.49", "OZEMPIC COPAY" to "25.00", "HAND SOAP" to "2.19",
            "TOTAL" to "44.67", "VISA DEBIT" to "44.67",
        ))
        val t = r.hits.map { it.t }.toSet()
        assertTrue(t.containsAll(listOf("ABT", "PG", "NVO", "V")))
        assertEquals(2.19, r.unmatched, 0.001)
        assertNull(r.merchant)
    }

    @Test fun `european receipt with comma decimals and day-first dates`() {
        val r = parser.parse(lines(
            "McDonald's" to null, "Gran Via 12, Madrid" to null, "03/10/2026 12:14" to null,
            "1 McMenu Big Mac" to "9,40", "1 Coca-Cola Zero" to "2,50", "IVA 10%" to "1,08", "TOTAL" to "11,90 €",
        ))
        assertEquals("€", r.currency)
        assertEquals(LocalDate.of(2026, 10, 3), r.date)
        assertEquals(11.90, r.total!!, 0.001)
        assertEquals(2.50, r.hits.first { it.t == "KO" }.amount, 0.001)
        assertEquals("McDonald's", r.merchant)
    }

    @Test fun `forgives OCR slips in the store name`() {
        val r = parser.parse(lines("dALMART" to null, "SUPERCENTER" to null, "COKE ZERO" to "2.00", "TOTAL" to "5.00"))
        assertEquals("Walmart", r.merchant)
        assertEquals(3.00, r.hits.first { it.t == "WMT" }.amount, 0.001)
        assertNull(catalog.fuzzyStore("BANANAS"))
    }

    @Test fun `pairs labels and prices on a tilted photo`() {
        // 4° clockwise: the price boxes on the right sit ~46 px lower than their labels.
        val drop = (kotlin.math.tan(Math.toRadians(4.0)) * 660).toInt()
        val rows = listOf("WALMART" to null, "COKE ZERO" to "2.48", "DORITOS" to "4.28", "TIDE PODS" to "13.97", "TOTAL" to "20.73")
        val tilted = rows.flatMapIndexed { i, (l, a) ->
            val y = 100 + i * 34
            listOfNotNull(OcrLine(l, 40, y, 200, y + 24, 4f), a?.let { OcrLine(it, 700, y + drop, 780, y + drop + 24, 4f) })
        }
        val r = parser.parse(tilted)
        assertEquals(20.73, r.total!!, 0.001)
        assertEquals(2.48, r.hits.first { it.t == "KO" }.amount, 0.001)
        assertEquals(13.97, r.hits.first { it.t == "PG" }.amount, 0.001)
    }

    @Test fun `amounts parse in both styles`() {
        assertEquals(1234.5, parser.parseNumber("1,234.50")!!, 0.001)
        assertEquals(1234.5, parser.parseNumber("1.234,50")!!, 0.001)
        assertEquals("COKE" to 2.48, parser.splitAmount("COKE 2.48 F"))
        assertEquals("2X4X8 STUD", parser.splitAmount("2X4X8 STUD 4.12").first)
        assertEquals("BIG MAC", parser.splitAmount("2 x BIG MAC 9.98").first)
        assertEquals(-1.0, parser.splitAmount("COUPON -1.00").second!!, 0.001)
    }

    @Test fun `matching ignores case, accents and apostrophes`() {
        assertEquals("MCD", catalog.match("mcdonalds", false).first().company.t)
        assertEquals("MCD", catalog.match("McMenú", false).first().company.t)
        assertTrue(catalog.match("Apple", false).isEmpty())
        assertEquals("AAPL", catalog.match("Apple", true).first().company.t)
        assertNotNull(catalog.match("HEAD & SHOULDERS 2IN1", false).firstOrNull { it.company.t == "PG" })
    }

    @Test fun `shadow portfolio buys at the close of the day you spent`() {
        val m = Market(start = "2026-01-01", c = mapOf("KO" to Quote(p = 80.0, h = List(365) { 60.0 + it * 0.05 })))
        val s = Scan("1", 0, "2026-01-11", "receipt", "Test", hits = listOf(Hit("KO", listOf("COKE"), 10.0, "item")))
        val p = Shadow.build(listOf(s), m, LocalDate.of(2026, 12, 8))
        // Close on Jan 11 is 60.5, so $10 buys 0.16529 shares, worth 13.22 at $80.
        assertEquals(10.0, p.spentUsd, 0.001)
        assertEquals(10.0 / 60.5 * 80.0, p.valueUsd, 0.001)
    }

    @Test fun `a subscription buys every month`() {
        val m = Market(start = "2026-01-01", c = mapOf("NFLX" to Quote(p = 100.0, h = List(365) { 80.0 })))
        val s = Scan("n", 0, "2026-06-15", "subscription", "Netflix", hits = listOf(Hit("NFLX", listOf("Netflix"), 20.0, "subscription")))
        val p = Shadow.build(listOf(s), m, LocalDate.of(2026, 12, 8))
        // Jun 15 … Nov 15: six payments of $20 at $80, worth $100 each share now.
        assertEquals(120.0, p.spentUsd, 0.001)
        assertEquals(150.0, p.valueUsd, 0.001)
        assertEquals(6, p.positions.single().receipts)
    }

    @Test fun `fixing a line moves its money`() {
        val r = parser.parse(walmart)
        // The user reassigns the bananas line to PepsiCo.
        val rows = r.rows.map { if (it.label.startsWith("BANANAS")) it.copy(t = "PEP", role = "item") else it }
        val (hits, unmatched) = ReceiptParser.hitsFrom(rows, r.total)
        val byT = hits.associateBy { it.t }
        assertEquals(5.76 + 1.14, byT["PEP"]!!.amount, 0.001)
        assertEquals(51.75 - 7.98 - 6.90 - 26.94, byT["WMT"]!!.amount, 0.01)
        assertEquals(0.0, unmatched, 0.001)
        assertEquals(51.75, hits.sumOf { it.amount }, 0.01)
    }

    @Test fun `dates written with month names`() {
        assertEquals(LocalDate.of(2026, 12, 2), parser.findDate("Dec 2, 2026 at 7:41 PM", "$"))
        assertEquals(LocalDate.of(2026, 12, 2), parser.findDate("Dec 2,2026 at 7:41 PM", "$"))
        assertEquals(LocalDate.of(2026, 11, 14), parser.findDate("14 nov 2026", "€"))
        assertEquals(LocalDate.of(2026, 8, 3), parser.findDate("3 de agosto de 2026", "€"))
    }

    @Test fun `a delivery app receipt pays the app, the restaurant and the brands`() {
        val r = parser.parse(lines(
            "Uber Eats" to null, "Here's your receipt for McDonald's" to null, "Dec 2, 2026" to null,
            "1 Big Mac Meal" to "$11.49", "1 McFlurry with OREO" to "$5.29", "1 Coca-Cola (Medium)" to "$2.79",
            "Subtotal" to "$19.57", "Delivery Fee" to "$2.99", "Service Fee" to "$3.13", "Taxes" to "$1.71", "Tip" to "$4.00",
            "Total" to "$31.40", "Visa ••••4417" to "$31.40",
        ))
        val byT = r.hits.associateBy { it.t }
        assertEquals("store", byT["UBER"]!!.role)
        assertEquals(16.78, byT["MCD"]!!.amount, 0.001)
        assertEquals(2.79, byT["KO"]!!.amount, 0.001)
        assertEquals(31.40 - 16.78 - 2.79, byT["UBER"]!!.amount, 0.01)
        assertEquals(LocalDate.of(2026, 12, 2), r.date)
    }
}
