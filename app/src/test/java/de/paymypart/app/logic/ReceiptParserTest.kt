package de.paymypart.app.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zeilen im Format "links | rechts": rechts steht rechtsbündig in der Preisspalte. */
class ReceiptParserTest {

    @Test
    fun restaurantMitServiceUndMwSt() {
        val r = ReceiptParser.parseLines(listOf(
            "TRATTORIA DA MARCO",
            "Hauptstr. 12, 50667 Köln",
            "Tisch 7 Kellner: Luigi",
            "Pizza Margherita | 9,50",
            "Spaghetti Carbonara | 12,90",
            "Risotto ai Funghi | 13,50",
            "Insalata Caprese | 8,40",
            "Bruschetta | 6,90",
            "Rotwein 0,75 l | 24,00",
            "Wasser 0,75 l | 4,50",
            "Tiramisu | 7,20",
            "Zwischensumme | 86,90",
            "Service 10 % | 8,69",
            "GESAMT EUR | 95,59",
            "inkl. MwSt 19 % | 15,26",
            "Bar | 100,00",
            "Rückgeld | 4,41",
            "Vielen Dank für Ihren Besuch",
        ))
        assertEquals("TRATTORIA DA MARCO", r.merchant)
        assertEquals(8, r.items.size)
        assertEquals("Rotwein 0,75 l", r.items[5].name)
        assertEquals(8690, r.itemsCents)
        assertEquals(869, r.serviceCents)
        assertEquals(10.0, r.servicePercent!!, 0.0)
        assertEquals(9559L, r.totalCents)
        assertEquals(1526, r.taxCents)
        assertTrue(r.taxIncluded)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun supermarktMitMengenPfandUndRabatt() {
        val r = ReceiptParser.parseLines(listOf(
            "REWE Markt GmbH",
            "EUR",
            "BANANE | 1,30 B",
            "2 Stk x 0,65",
            "COCA COLA 1L | 1,19 A",
            "PFAND 0,25 | 0,25 A",
            "BUTTER | 2,29 B",
            "Rabatt | 0,50- B",
            "3 x KIWI | 1,47 B",
            "--------",
            "SUMME | 6,00",
            "Geg. Girocard | 6,00",
            "Steuer % Netto Steuer Brutto",
            "A 19% | 1,23 0,21 1,44",
            "B 7% | 4,26 0,30 4,56",
        ))
        assertEquals(listOf("BANANE", "COCA COLA 1L", "BUTTER", "KIWI"), r.items.map { it.name })
        assertEquals(2, r.items[0].quantity)
        assertEquals(144L, r.items[1].priceCents)
        assertEquals(179L, r.items[2].priceCents)
        assertEquals(3, r.items[3].quantity)
        assertEquals(SumCheck.OK, r.sumCheck)
        assertEquals(51L, r.taxCents)
        assertTrue(r.taxIncluded)
    }

    @Test
    fun falschGeleseneZifferWirdKorrigiert() {
        val r = ReceiptParser.parseLines(listOf(
            "Café Central",
            "Cappuccino | 3,80",
            "Apfelkuchen | 4,50",
            "Espresso | 2,40",
            "Summe | 10,70",
        ))
        // 3,80 + 4,50 + 2,40 = 10,70 -> stimmt
        assertEquals(SumCheck.OK, r.sumCheck)
        val wrong = ReceiptParser.parseLines(listOf(
            "Café Central",
            "Cappuccino | 3,30",
            "Apfelkuchen | 4,50",
            "Espresso | 2,40",
            "Summe | 10,70",
        ))
        assertEquals(SumCheck.CORRECTED, wrong.sumCheck)
        assertEquals(380L, wrong.items[0].priceCents)
        assertTrue(wrong.items[0].uncertain)
        assertFalse(wrong.items[1].uncertain)
    }

    @Test
    fun buchstabenStattZiffern() {
        val r = ReceiptParser.parseLines(listOf(
            "Imbiss",
            "Döner | 7,5O",
            "Ayran | l,80",
            "Toplam | 9,30",
        ))
        assertEquals(listOf(750L, 180L), r.items.map { it.priceCents })
        assertTrue(r.items.all { it.uncertain })
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun steuerKommtObendrauf() {
        val r = ReceiptParser.parseLines(listOf(
            "Joe's Diner",
            "Cheeseburger | 12.50",
            "Fries | 4.50",
            "Soda | 3.00",
            "Subtotal | 20.00",
            "Tax 8.875% | 1.78",
            "Total | 21.78",
        ))
        assertEquals(SumCheck.OK, r.sumCheck)
        assertFalse(r.taxIncluded)
        assertEquals(178, r.taxCents)
    }

    @Test
    fun mengeVorneUndMehrzeiligerName() {
        val r = ReceiptParser.parseLines(listOf(
            "Gasthaus Zur Post",
            "2 Kölsch 0,2 l | 4,60",
            "Schnitzel Wiener Art",
            "mit Pommes | 16,90",
            "Gesamt | 21,50",
        ))
        assertEquals(2, r.items[0].quantity)
        assertEquals("Kölsch 0,2 l", r.items[0].name)
        assertEquals(2, r.items.size)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun serwisMitLesefehlerUndOhneProzentzeichen() {
        val r = ReceiptParser.parseLines(listOf(
            "Restauracja Pod Lipą",
            "Pierogi ruskie | 280,00",
            "Żurek | 190,00",
            "Piwo | 90,00",
            "SERMIS 10. | 56,00",
            "SUMA PLN | 616,00",
        ))
        assertEquals(3, r.items.size)
        assertEquals(5600, r.serviceCents)
        assertEquals(10.0, r.servicePercent!!, 0.0)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun polnischerParagon() {
        val r = ReceiptParser.parseLines(listOf(
            "Restauracja Pod Lipą",
            "NIP 123-456-78-90",
            "Pierogi ruskie | 28,00 B",
            "Żurek | 19,00 B",
            "Piwo | 14,00 A",
            "SUMA PLN | 61,00",
            "Napiwek | 6,00",
        ))
        assertEquals(3, r.items.size)
        assertEquals(SumCheck.OK, r.sumCheck)
        assertEquals(600, r.tipCents)
    }

    @Test
    fun schiefesFotoMitWoertern() {
        // Zeilen fallen nach rechts um 6 Pixel je 100 Pixel ab
        val slope = 0.06f
        fun w(t: String, x: Int, row: Int) = OcrWord(t, x, (row * 50 + x * slope).toInt(), x + t.length * 12, (row * 50 + x * slope).toInt() + 24)
        val words = listOf(
            w("Pizza", 0, 0), w("Salami", 80, 0), w("11,50", 520, 0),
            w("Cola", 0, 1), w("3,20", 532, 1),
            w("Summe", 0, 2), w("14,70", 520, 2),
        )
        val r = ReceiptParser.parse(listOf(OcrPass(words, slope)))
        assertEquals(listOf("Pizza Salami", "Cola"), r.items.map { it.name })
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun mehrereDurchgaengeBesterGewinnt() {
        fun pass(price: String) = OcrPass(listOf(
            OcrWord("Tee", 0, 0, 40, 24), OcrWord(price, 500, 0, 560, 24),
            OcrWord("Kuchen", 0, 50, 80, 74), OcrWord("3,90", 500, 50, 560, 74),
            OcrWord("Summe", 0, 100, 70, 124), OcrWord("6,80", 500, 100, 560, 124),
        ))
        val r = ReceiptParser.parse(listOf(pass("2,99"), pass("2,90")))
        assertEquals(290L, r.items[0].priceCents)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun schokoBarIstKeineZahlung() {
        val r = ReceiptParser.parseLines(listOf(
            "Kiosk",
            "Schoko Bar | 1,20",
            "Wasser | 0,90",
            "Summe | 2,10",
        ))
        assertEquals(2, r.items.size)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun polnischerParagonMitStueckpreis() {
        // Echter Bon aus Warschau (Foto vom 08.12.2026)
        val r = ReceiptParser.parseLines(listOf(
            "Martyna Piątkowska MP IMEX",
            "ul. Górczewska 228/54",
            "01-460 Warszawa",
            "NIP 7722322886 dok.: 9062",
            "PARAGON FISKALNY",
            "WINO CZERWONE",
            "5 szt *23,00 | 115,00 A",
            "WINO BIAŁE 1 szt *23,00 | 23,00 A",
            "Sprzedaż opod. A | 138,00",
            "PTU A 23,00% | 25,80",
            "SUMA PTU | 25,80",
            "SUMA PLN | 138,00",
            "ROZLICZENIE PŁATNOSCI",
            "Karta | 138,00 PLN",
        ))
        assertEquals(listOf("WINO CZERWONE", "WINO BIAŁE"), r.items.map { it.name })
        assertEquals(listOf(5, 1), r.items.map { it.quantity })
        assertEquals(listOf(11500L, 2300L), r.items.map { it.priceCents })
        assertEquals(13800L, r.totalCents)
        assertEquals(2580L, r.taxCents)
        assertTrue(r.taxIncluded)
        assertEquals("PLN", r.currency)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun steuergruppeVorDemNamenUndMengenreste() {
        // Restauracja Zapiecek, Warschau (Foto vom 08.12.2026)
        val r = ReceiptParser.parseLines(listOf(
            "Restauracja Zapiecek",
            "PARAGON FISKALNY",
            "BPATELNIA TRADYCYJNA 1 x38,99 | 38,99B",
            "BBARSZCZ KUBEK 1 x18,00 | 18,00B",
            "BPLACEK GULASZ 1 52,99 | 52,99B",
            "AGRZANIEC.. 1 x32,99 | 32,99A",
            "A0.5L KEG TYSKIE 1 x20,99 | 20,99A",
            "Bauernbrot | 3,00 B",
            "SPRZEDAZ OPODATKOWANA A | 53,98",
            "SPRZEDAZ OPODATKOWANA B | 112,98",
            "PTU A 23% | 10,09",
            "PTU B 8% | 8,37",
            "SUMA PTU | 18,46",
            "SUMA PLN | 166,96",
        ))
        assertEquals(listOf("PATELNIA TRADYCYJNA", "BARSZCZ KUBEK", "PLACEK GULASZ", "GRZANIEC..", "0.5L KEG TYSKIE", "Bauernbrot"), r.items.map { it.name })
        assertTrue(r.items.all { it.quantity == 1 })
        assertEquals(SumCheck.OK, r.sumCheck)
        assertEquals(1846L, r.taxCents)
        assertEquals("Restauracja Zapiecek", r.merchant)
    }

    @Test
    fun zabkaMitRabattPfandUndLesefehlern() {
        // Sklep Żabka, Warschau (Foto vom 08.12.2026)
        val r = ReceiptParser.parseLines(listOf(
            "Sklep Żabka Z9164",
            "NIP 1132911733 nr:304156",
            "PARAGON FISKALNY",
            "WODA NAŁĘCZÓW 1,5l-A 2szt. x3,70 | 7,40A",
            "KAJZERKA PREM XXL 75g ODP-C 10szt. x0,79 | 7,90C",
            "OPUST KAJZERKA PREM XXL 75g 0-C | -1,92C",
            "OPUSTY ŁĄCZNIE | -1,92",
            "SPRZEDAŻ OPODATKOMANA A | 7,40",
            "SPRZEDAŻ OPODATKOWANA C | 5,98",
            "PTU A 23% | 1,38",
            "PTU C 5% | 0,28",
            "SUMA PTU | 1,66",
            "SUHA PLN | 13,38",
            "OPAKOWANIA ZWROTNE WYDANIA",
            "KAUCJA ZA BUT. PLASTIKOWA 2 x0,50 | 1,00",
            "OPAKOWANIA ZWROTNE SUMA | 1,00",
            "DO ZAPŁATY | 14,38 PLN",
            "ROZLICZENIE PŁATNOŚCI",
            "GOTÓWKA | 20,00 PLN",
            "RESZTA GOTÓWKA | 5,62 PLN",
            "-75 zł na pierwsze zamówienie",
        ))
        assertEquals(listOf("WODA NAŁĘCZÓW 1,5l-A", "KAJZERKA PREM XXL 75g ODP-C", "KAUCJA ZA BUT. PLASTIKOWA"), r.items.map { it.name })
        assertEquals(listOf(2, 10, 2), r.items.map { it.quantity })
        assertEquals(listOf(740L, 598L, 100L), r.items.map { it.priceCents })
        assertEquals(1438L, r.totalCents)
        assertEquals(166L, r.taxCents)
        assertEquals("PLN", r.currency)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun ueberlappendeFotosOhneDoppelteZeilen() {
        fun page(off: Int, lines: List<Pair<String, String>>) = lines.mapIndexed { i, (n, p) ->
            listOf(OcrWord(n, 0, off + i * 40, n.length * 12, off + i * 40 + 24), OcrWord(p, 500, off + i * 40, 560, off + i * 40 + 24))
        }.flatten()
        val p1 = page(0, listOf("Pizza" to "9,00", "Cola" to "3,00", "Bier" to "4,00"))
        val p2 = page(1000, listOf("Cola" to "3,00", "Bier" to "4,00", "Kaffee" to "2,50", "Summe" to "18,50"))
        val r = ReceiptParser.parse(listOf(OcrPass(p1 + p2, pageStarts = listOf(0, 1000))))
        assertEquals(listOf("Pizza", "Cola", "Bier", "Kaffee"), r.items.map { it.name })
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun schraeglageWirdOertlichGemessen() {
        // Positionen oben schräg (rechts eine Zeile höher), Werbung unten gerade
        fun w(t: String, x: Int, y: Int) = OcrWord(t, x, y, x + t.length * 12, y + 24)
        val words = listOf(
            w("Wasser", 0, 100), w("2,00", 500, 60),
            w("Brot", 0, 140), w("3,00", 500, 100),
            w("Summe", 0, 180), w("5,00", 500, 140),
            w("Werbung", 0, 400), w("Werbung", 0, 440), w("Werbung", 0, 480), w("Werbung", 0, 520), w("Werbung", 0, 560),
        )
        val slopes = listOf(80f to -0.08f, 120f to -0.08f, 160f to -0.08f) + (400..560 step 40).map { it.toFloat() to 0f }
        val r = ReceiptParser.parse(listOf(OcrPass(words, slope = 0f, slopes = slopes)))
        assertEquals(listOf(200L, 300L), r.items.map { it.priceCents })
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun preisspalteEineZeileVersetzt() {
        // Wie auf dem gewölbten Żabka-Foto: rechts steht alles eine Zeile höher als links
        val rows = listOf(
            "PARAGON FISKALNY" to "",
            "WODA NAŁĘCZÓW 1,5l-A" to "2szt. x3,70 7,40A",
            "KAJZERKA PREM XXL 75g ODP-C" to "10szt. x0,79 7,90C",
            "OPUST KAJZERKA PREM XXL 75g" to "-1,92C",
            "OPUSTY ŁĄCZNIE" to "-1,92",
            "SPRZEDAŻ OPODATKOWANA A" to "7,40",
            "SPRZEDAŻ OPODATKOWANA C" to "5,98",
            "PTU A 23%" to "1,38",
            "PTU C 5%" to "0,28",
            "SUMA PTU" to "1,66",
            "SUMA PLN" to "13,38",
            "OPAKOWANIA ZWROTNE WYDANIA" to "",
            "KAUCJA ZA BUT. PLASTIKOWA" to "2 x0,50 1,00",
            "OPAKOWANIA ZWROTNE SUMA" to "1,00",
            "DO ZAPŁATY" to "14,38 PLN",
            "GOTÓWKA" to "20,00 PLN",
        )
        val words = mutableListOf<OcrWord>()
        rows.forEachIndexed { i, (left, right) ->
            var x = 0
            left.split(" ").forEach { w -> words += OcrWord(w, x, i * 30, x + w.length * 10, i * 30 + 22); x += w.length * 10 + 10 }
            var rx = 400
            right.split(" ").filter { it.isNotEmpty() }.forEach { w -> val y = (i - 1) * 30; words += OcrWord(w, rx, y, rx + w.length * 10, y + 22); rx += w.length * 10 + 10 }
        }
        val r = ReceiptParser.parse(listOf(OcrPass(words)))
        assertEquals(listOf(740L, 598L, 100L), r.items.map { it.priceCents })
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun verstuemmelteZwischensummenSindKeinePositionen() {
        // Zweiter Scan desselben Żabka-Bons: Zwischensummen und Rabatt-Summe kaum lesbar
        val r = ReceiptParser.parseLines(listOf(
            "PARAGON FISKALNY",
            "WODA NAŁĘCZÓW 1,5l-A 2szt. x3,70 | 7,40A",
            "KAJZERKA PREM XXL 75g ODP-C 10szt. x0,79 | 7,90C",
            "OPUST KAJZERKA PREM XXL 75g | -1,92C",
            "0PUSTY t ¿N1F | -1,92",
            "SPRZEOAZ P0DATKÜNANA A | 7,40",
            "SPAZEBAZ 0-00ATKGAANA C | 5,98",
            "PTU A 23% | 1,38",
            "PTU C 5% | 0,28",
            "SUMA PTU | 1,66",
            "SUMA PLN | 13,38",
            "KAUCJA ZA BUT. PLASTIKOWA 2 x0,50 | 1,00",
            "DO ZAPŁATY | 14,38 PLN",
        ))
        assertEquals(listOf(740L, 598L, 100L), r.items.map { it.priceCents })
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun apothekeMitDreiZeilenJeProdukt() {
        // Apteka Polska, Gdańsk (Foto vom 08.12.2026)
        val r = ReceiptParser.parseLines(listOf(
            "APTEKA POLSKA",
            "PARAGON FISKALNY",
            "Krople żołądkowe T 35 g <H .2850 B", "1 op * 6,99 = | 6,99 B", "Bez recepty | 6,99",
            "Vit. A+E HASCO x30 kaps. OTC(2500A.5707B", "1 op * 6,99 = | 6,99 B", "Bez recepty | 6,99",
            "Gripex x24 tabl <USP .1508 B", "1 op * 43,99 = | 43,99 B", "Bez recepty | 43,99",
            "Polopiryna Complex x12 sasz. <P.12435 B", "1 op * 25,99 = | 25,99 B", "Bez recepty | 25,99",
            "Hascovir PRO krem 0,05 g/1g 5 g .1881B", "1 op * 13,99 = | 13,99 B", "Bez recepty | 13,99",
            "!!OPŁATA RECYKLINGOWA .9265 A", "1 op * 0,25 = | 0,25 A", "Bez recepty | 0,25",
            "Sp.op.A | 0,25", "Sp.op.B | 97,95",
            "PTU A=23,00% | 0,05", "PTU B= 8,00% | 7,26", "SUMA PTU | 7,31",
            "SUMA PLN | 98,20", "DO ZAPŁATY PLN | 98,20",
            "ZAPŁACONO GOTÓWKA PLN | 100,00", "RESZTA GOTÓWKA PLN | 1,80",
        ))
        assertEquals(6, r.items.size)
        assertEquals("Krople żołądkowe T 35 g", r.items[0].name)
        assertEquals("Hascovir PRO krem 0,05 g/1g 5 g", r.items[4].name)
        assertEquals(listOf(699L, 699L, 4399L, 2599L, 1399L, 25L), r.items.map { it.priceCents })
        assertEquals(731L, r.taxCents)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    private val zabka0912 = listOf(
        "Sklep Żabka Z9164",
        "NIP 1132911733 nr:304873",
        "PARAGON FISKALNY",
        "NAPOJ COCA 850ml-A 1szt. x8,99 | 8,99A",
        "BUL PSZEN xxl 85g-C 7szt. x0,99 | 6,93C",
        "OPUST BUL PSZEN xxl 85g-C | -1,20C",
        "KAJZERKA PREM XXL 75g ODP-C 10szt. x0,79 | 7,90C",
        "OPUST KAJZERKA PREM XXL 75g 0-C | -1,92C",
        "OPUSTY ŁĄCZNIE | -3,12",
        "SPRZEDAŻ OPODATKOWANA A | 8,99",
        "SPRZEDAŻ OPODATKOWANA C | 11,71",
        "PTU A 23% | 1,68",
        "PTU C 5% | 0,56",
        "SUMA PTU | 2,24",
        "SUMA PLN | 20,70",
        "OPAKOWANIA ZWROTNE WYDANIA",
        "KAUCJA ZA BUT. PLASTIKOWA 1 x0,50 | 0,50",
        "OPAKOWANIA ZWROTNE SUMA | 0,50",
        "DO ZAPŁATY | 21,20 PLN",
        "ROZLICZENIE PŁATNOŚCI",
        "GOTÓWKA | 50,00 PLN",
        "RESZTA GOTÓWKA | 28,80 PLN",
    )

    private fun checkZabka0912(r: ParsedReceipt) {
        assertEquals(listOf(899L, 573L, 598L, 50L), r.items.map { it.priceCents })
        assertEquals(2120L, r.totalCents)
        assertEquals(224L, r.taxCents)
        assertEquals(SumCheck.OK, r.sumCheck)
    }

    @Test
    fun zabkaZweiSteuergruppen() {
        // Zwei Zeilen "SPRZEDAŻ OPODATKOWANA": zusammen 20,70, nicht nur die letzte (11,71)
        val r = ReceiptParser.parseLines(zabka0912)
        checkZabka0912(r)
        assertEquals(2070L, r.subtotalCents)
    }

    @Test
    fun zabkaLinkerRandAbgeschnitten() {
        // Foto zu knapp zugeschnitten: die ersten Buchstaben fehlen, 0 statt O
        val cut = zabka0912.map { line ->
            when {
                line.startsWith("OPUSTY") -> line.removePrefix("O")
                line.startsWith("OPUST") -> line.removePrefix("O")
                line.startsWith("SPRZEDAŻ") -> line.removePrefix("S").replace("OPODATKOWANA", "0PO0ATKONANA")
                line.startsWith("PTU") -> line.removePrefix("P")
                line.startsWith("SUMA") -> line.removePrefix("S")
                line.startsWith("OPAKOWANIA") -> line.removePrefix("OP")
                line.startsWith("ROZLICZENIE") || line.startsWith("RESZTA") -> line.removePrefix("R")
                line.startsWith("GOTÓWKA") -> line.removePrefix("G")
                line.startsWith("DO ZAP") -> line.removePrefix("D")
                else -> line
            }
        }
        checkZabka0912(ReceiptParser.parseLines(cut))
    }
}
