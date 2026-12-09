package de.paymypart.app.logic

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Ein erkanntes Wort aus dem Foto mit seiner Position in Pixeln. */
data class OcrWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val cx get() = (left + right) / 2f
    val cy get() = (top + bottom) / 2f
    val height get() = (bottom - top).coerceAtLeast(1)
}

/** Ergebnis eines Lesedurchgangs: alle Wörter und die mittlere Schräglage der Zeilen (Pixel nach unten je Pixel nach rechts). */
class OcrPass(
    val words: List<OcrWord>,
    val slope: Float = 0f,
    val label: String = "",
    /** Schräglage einzelner Textzeilen: (Höhe, Wert). Genauer als [slope] bei gewölbten Bons. */
    val slopes: List<Pair<Float, Float>> = emptyList(),
    /** Beginn jedes Fotos (y), wenn ein langer Bon aus mehreren Fotos besteht. */
    val pageStarts: List<Int> = emptyList(),
)

data class ParsedItem(
    val name: String,
    val quantity: Int,
    val priceCents: Long,
    val uncertain: Boolean = false,
    val note: String? = null,
)

data class TaxInfo(val ratePercent: Double?, val amountCents: Long)

enum class SumCheck {
    /** Positionen ergeben genau die Summe auf dem Bon. */
    OK,
    /** Erst nach einer automatischen Korrektur einer falsch gelesenen Ziffer. */
    CORRECTED,
    /** Die Summe passt nicht: bitte Positionen prüfen. */
    MISMATCH,
    /** Keine Summe auf dem Bon gefunden. */
    UNKNOWN,
}

data class ParsedReceipt(
    val merchant: String,
    val items: List<ParsedItem>,
    val subtotalCents: Long?,
    val totalCents: Long?,
    val serviceCents: Long,
    val servicePercent: Double?,
    val tipCents: Long,
    val taxes: List<TaxInfo>,
    /** true: Steuer steckt in den Preisen. false: kommt obendrauf. */
    val taxIncluded: Boolean,
    val sumCheck: SumCheck,
    /** Summe laut Bon minus Summe der Positionen (nach Korrektur). */
    val differenceCents: Long,
    /** Erkannte Währung (ISO-Code), z. B. "PLN". */
    val currency: String = "EUR",
) {
    val itemsCents get() = items.sumOf { it.priceCents }
    val taxCents get() = taxes.sumOf { it.amountCents }
}

/**
 * Liest Kassenbons (Restaurant und Einkauf) aus den erkannten Wörtern eines oder mehrerer Lesedurchgänge.
 *
 * 1. Wörter werden über ihre Position zu Zeilen zusammengesetzt (auch auf schiefen Fotos).
 * 2. Jede Zeile wird eingeordnet: Position, Summe, Service, Steuer, Rabatt, Pfand, Zahlung, Unwichtiges.
 * 3. Mengen ("2 x", "3 Stk x 0,65") und mehrzeilige Positionen werden zusammengeführt.
 * 4. Die Positionen werden mit der Summe auf dem Bon abgeglichen; eine falsch gelesene Ziffer wird wenn
 *    möglich automatisch korrigiert.
 * 5. Bei mehreren Lesedurchgängen gewinnt der stimmigste; Abweichungen werden als unsicher markiert.
 */
object ReceiptParser {

    // ---------- Öffentliche Einstiegspunkte ----------

    fun parse(passes: List<OcrPass>): ParsedReceipt {
        val results = passes.filter { it.words.isNotEmpty() }.map { parsePass(it) }
        if (results.isEmpty()) return empty()
        val best = results.maxWith(compareBy<ParsedReceipt> { score(it.sumCheck) }.thenBy { it.items.size })
        if (results.size == 1) return best
        val others = results.filter { it !== best }

        // Fehlende Angaben aus anderen Durchgängen ergänzen
        var merged = best.copy(
            merchant = best.merchant.ifBlank { others.firstOrNull { it.merchant.isNotBlank() }?.merchant ?: "" },
            totalCents = best.totalCents ?: others.firstNotNullOfOrNull { it.totalCents },
            subtotalCents = best.subtotalCents ?: others.firstNotNullOfOrNull { it.subtotalCents },
            serviceCents = if (best.serviceCents != 0L) best.serviceCents else others.firstOrNull { it.serviceCents != 0L }?.serviceCents ?: 0L,
            servicePercent = best.servicePercent ?: others.firstNotNullOfOrNull { it.servicePercent },
            taxes = best.taxes.ifEmpty { others.firstOrNull { it.taxes.isNotEmpty() }?.taxes ?: emptyList() },
        )
        if (best.sumCheck != SumCheck.OK) {
            // Wo andere Durchgänge einen anderen Preis lesen, ist die Zeile unsicher
            merged = merged.copy(items = merged.items.map { item ->
                val rivals = others.mapNotNull { o -> o.items.maxByOrNull { similarity(it.name, item.name) }?.takeIf { similarity(it.name, item.name) >= 0.75 } }
                if (rivals.any { it.priceCents != item.priceCents }) item.copy(uncertain = true) else item
            })
        }
        return finish(merged.merchant, merged.items, merged.subtotalCents, totalsOf(merged), merged.serviceCents,
            merged.servicePercent, merged.tipCents, merged.taxes).copy(currency = best.currency)
    }

    fun parsePass(pass: OcrPass): ParsedReceipt {
        val currency = currencyOf(pass.words.map { it.text })
        val base = parseRows(buildRows(pass))
        if (base.sumCheck == SumCheck.OK || pass.words.size < 6) return base.copy(currency = currency)
        // Gewölbte Bons: Die Preisspalte steht oft um eine oder mehr Zeilen versetzt zu den Namen.
        // Rechte Hälfte in halben Zeilen verschieben und die Lage nehmen, bei der die Summe aufgeht.
        val minX = pass.words.minOf { it.left }
        val width = (pass.words.maxOf { it.right } - minX).coerceAtLeast(1)
        val h = median(pass.words.map { it.height.toFloat() })
        var best = base
        var bestScore = quality(base)
        for (k in listOf(1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6)) {
            val dy = (k * h * 0.5f).roundToInt()
            val moved = pass.words.map { if (it.cx > minX + width * 0.5f) it.copy(top = it.top + dy, bottom = it.bottom + dy) else it }
            val r = parseRows(buildRows(OcrPass(moved, pass.slope, pass.label, pass.slopes, pass.pageStarts)))
            val q = quality(r) - abs(k)
            if (q > bestScore) { best = r; bestScore = q }
        }
        return best.copy(currency = currency)
    }

    /** Wie stimmig ist ein Ergebnis? Summe passt > korrigiert > unbekannt > passt nicht; wenig Unsicheres. */
    private fun quality(r: ParsedReceipt) = score(r.sumCheck) * 1000 + minOf(r.items.size, 30) * 3 -
        r.items.count { it.uncertain } * 20 - r.items.count { it.name == "Position" } * 50

    private val currencyMarks = listOf(
        "PLN" to listOf("pln", "zł", "zl"), "TRY" to listOf("tl", "try", "₺"), "USD" to listOf("usd", "$"),
        "GBP" to listOf("gbp", "£"), "CHF" to listOf("chf"), "CZK" to listOf("czk", "kč"), "EUR" to listOf("eur", "€", "euro"),
    )

    /** Häufigste Währungsangabe auf dem Bon, sonst Euro. */
    fun currencyOf(texts: List<String>): String {
        val words = texts.flatMap { it.lowercase().split(Regex("[^\\p{L}$€£₺]+")) }.filter { it.isNotEmpty() } +
            texts.flatMap { t -> t.filter { it in "$€£₺" }.map { it.toString() } }
        return currencyMarks.maxByOrNull { (_, marks) -> words.count { it in marks } }
            ?.takeIf { (_, marks) -> words.any { it in marks } }?.first ?: "EUR"
    }

    /** Für Tests und manuelle Eingabe: fertige Textzeilen statt Wörtern mit Position. */
    fun parseLines(lines: List<String>): ParsedReceipt {
        val words = mutableListOf<OcrWord>()
        lines.forEachIndexed { i, line ->
            val y = i * 40
            // "Name | 12,90" stellt rechtsbündige Preise dar
            val (left, right) = line.split("|", limit = 2).let { it[0] to it.getOrNull(1) }
            var x = 0
            for (w in left.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                words += OcrWord(w, x, y, x + w.length * 12, y + 24); x += w.length * 12 + 12
            }
            if (right != null) {
                val parts = right.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                var rx = 600 - parts.sumOf { it.length * 12 + 12 }
                for (w in parts) { words += OcrWord(w, rx, y, rx + w.length * 12, y + 24); rx += w.length * 12 + 12 }
            }
        }
        return parsePass(OcrPass(words))
    }

    private fun empty() = ParsedReceipt("", emptyList(), null, null, 0, null, 0, emptyList(), true, SumCheck.UNKNOWN, 0)

    private fun score(s: SumCheck) = when (s) {
        SumCheck.OK -> 3; SumCheck.CORRECTED -> 2; SumCheck.UNKNOWN -> 1; SumCheck.MISMATCH -> 0
    }

    private fun totalsOf(r: ParsedReceipt) = listOfNotNull(r.totalCents)

    // ---------- Zeilen bilden ----------

    private data class Token(val text: String, val left: Int, val right: Int, val amount: Long? = null, val fixed: Boolean = false, val percent: Boolean = false,
        val h: Int = 1, /** Steuerkennzeichen hinter dem Preis, z. B. B in "18,00B" */ val code: Char? = null)

    private class Row(val tokens: List<Token>, val y: Float, val minX: Int, val maxX: Int) {
        val text = tokens.joinToString(" ") { it.text }
        val amounts get() = tokens.filter { it.amount != null }
        /** Preis ganz rechts in der Zeile, falls er im rechten Teil des Bons steht. */
        fun price(pageLeft: Int, pageWidth: Int): Token? {
            val last = tokens.lastOrNull { it.amount != null } ?: return null
            return last.takeIf { it.right >= pageLeft + pageWidth * 0.55 }
        }
        val percent: Double? get() = percentRx.find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
    }

    private class Rows(val rows: List<Row>, val left: Int, val width: Int)

    private fun buildRows(pass: OcrPass): Rows {
        val words = pass.words.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
        if (words.isEmpty()) return Rows(emptyList(), 0, 1)
        val minX = words.minOf { it.left }
        val maxX = words.maxOf { it.right }
        // Mehrere Fotos: jedes für sich in Zeilen teilen, doppelte Zeilen an den Überlappungen entfernen
        val starts = pass.pageStarts.sorted()
        val pages = if (starts.size <= 1) listOf(words)
        else words.groupBy { w -> starts.indexOfLast { it <= w.cy } }.toSortedMap().values.toList()
        var rows = emptyList<Row>()
        for (page in pages) {
            val pageRows = assemble(page, pass)
            rows = if (rows.isEmpty()) pageRows else rows + pageRows.drop(overlap(rows, pageRows))
        }
        return Rows(rows, minX, (maxX - minX).coerceAtLeast(1))
    }

    private fun assemble(words: List<OcrWord>, pass: OcrPass): List<Row> {
        val minX = words.minOf { it.left }
        val h = median(words.map { it.height.toFloat() })
        // Schräglage dort messen, wo das Wort steht (Werbung unten ist oft gerader gedruckt als die Positionen)
        fun slopeAt(y: Float): Float =
            if (pass.slopes.isEmpty()) pass.slope else {
                val near = pass.slopes.filter { abs(it.first - y) <= h * 5 }.takeIf { it.size >= 3 } ?: pass.slopes.sortedBy { abs(it.first - y) }.take(3)
                median(near.map { it.second })
            }
        val sorted = words.map { it to (it.cy - slopeAt(it.cy) * (it.cx - minX)) }.sortedBy { it.second }
        val groups = mutableListOf<MutableList<Pair<OcrWord, Float>>>()
        for (w in sorted) {
            val g = groups.lastOrNull()
            if (g != null && abs(w.second - g.map { it.second }.average().toFloat()) < h * 0.6f) g += w else groups += mutableListOf(w)
        }
        return groups.map { g ->
            val ws = g.map { it.first }.sortedBy { it.left }
            Row(tokenize(ws), g.map { it.second }.average().toFloat(), ws.first().left, ws.last().right)
        }
    }

    /** Wie viele Zeilen am Anfang von [next] wiederholen das Ende von [prev]? */
    private fun overlap(prev: List<Row>, next: List<Row>): Int {
        fun key(r: Row) = r.text.lowercase().replace(Regex("[^\\p{L}\\d]"), "")
        for (n in minOf(prev.size, next.size, 40) downTo 2) {
            val matches = (0 until n).count { k ->
                val a = key(prev[prev.size - n + k]); val b = key(next[k])
                a.isNotEmpty() && b.isNotEmpty() && textSimilarity(a, b) >= 0.7
            }
            if (matches >= maxOf(2, (n * 0.6).toInt())) return n
        }
        return 0
    }

    private val amountRx = Regex("""^(-)?(?:€|EUR)?(\d{1,3}(?:\.\d{3})+|\d{1,6})[.,](\d{2})(-)?(?:€|EUR)?([*A-Za-z])?$""")
    private val percentRx = Regex("""(\d{1,2}(?:[.,]\d{1,2})?)\s?%""")
    private val ocrDigits = mapOf('O' to '0', 'o' to '0', 'D' to '0', 'Q' to '0', 'l' to '1', 'I' to '1', 'i' to '1', '|' to '1',
        'S' to '5', 's' to '5', 'B' to '8', 'Z' to '2', 'z' to '2', 'G' to '6', 'b' to '6')

    private fun tokenize(words: List<OcrWord>): List<Token> {
        // 1. Wörter aufteilen ("2x" -> "2" "x", "x0,65" -> "x" "0,65") und getrennte Beträge zusammenfügen ("12," "90")
        val raw = mutableListOf<Token>()
        for (w in words) {
            val t = w.text
            val m = Regex("""^(\d{1,3})([xX×*])$""").find(t) ?: Regex("""^([xX×*"'“”])(\d.*)$""").find(t)
            if (m != null && t.length > 1) {
                val mid = w.left + (w.right - w.left) * m.groupValues[1].length / t.length
                raw += Token(m.groupValues[1], w.left, mid, h = w.height); raw += Token(m.groupValues[2], mid, w.right, h = w.height)
            } else raw += Token(t, w.left, w.right, h = w.height)
        }
        val joined = mutableListOf<Token>()
        var i = 0
        while (i < raw.size) {
            val a = raw[i]; val b = raw.getOrNull(i + 1)
            val glue = b != null && (
                (a.text.matches(Regex("""-?\d{1,6}[.,]""")) && b.text.matches(Regex("""\d{2}.?"""))) ||
                (a.text.matches(Regex("""-?\d{1,6}""")) && b.text.matches(Regex("""[.,]\d{2}.?"""))) ||
                (a.text == "-" && b.text.matches(Regex("""\d.*"""))))
            if (glue) { joined += Token(a.text + b!!.text, a.left, b.right, h = maxOf(a.h, b.h)); i += 2 } else { joined += a; i++ }
        }
        // 2. Beträge erkennen, auch mit typischen Lesefehlern (O statt 0, l statt 1 ...)
        return joined.mapIndexed { idx, t ->
            val next = joined.getOrNull(idx + 1)?.text
            if (t.text.endsWith("%") || next?.startsWith("%") == true) return@mapIndexed t.copy(percent = true)
            val nextCode = next?.takeIf { it.matches(Regex("[A-G]")) }?.single()
            val direct = amountOf(t.text)
            if (direct != null) return@mapIndexed t.copy(amount = direct, code = codeOf(t.text) ?: nextCode)
            val digits = t.text.count { it.isDigit() }
            if (digits >= 2) {
                val fixedText = t.text.mapIndexed { k, c ->
                    // Ein Buchstabe ganz am Ende ist oft das Steuerkennzeichen (A/B) und bleibt
                    if (k == t.text.lastIndex && c.isLetter() && t.text.length > 4) c else ocrDigits[c] ?: c
                }.joinToString("")
                val fixed = amountOf(fixedText)
                if (fixed != null) return@mapIndexed t.copy(amount = fixed, fixed = true, code = codeOf(fixedText) ?: nextCode)
            }
            t
        }
    }

    private fun codeOf(text: String): Char? = amountRx.matchEntire(text)?.groupValues?.get(5)?.firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar()

    private fun amountOf(text: String): Long? {
        val m = amountRx.matchEntire(text) ?: return null
        val euros = m.groupValues[2].replace(".", "").toLongOrNull() ?: return null
        val cents = euros * 100 + m.groupValues[3].toLong()
        return if (m.groupValues[1].isNotEmpty() || m.groupValues[4].isNotEmpty()) -cents else cents
    }

    // ---------- Zeilen einordnen ----------

    private enum class Kind { NONE, TOTAL, SUBTOTAL, SERVICE, TIP, TAX, DISCOUNT, DEPOSIT, PAYMENT, IGNORE }

    /** Zusammenfassungen, die nur informieren (nicht nochmal abziehen). */
    private val infoWords = listOf("opusty lacznie", "rabaty lacznie", "suma rabatow", "summe rabatt", "gesamtersparnis", "sie sparen", "ihre ersparnis",
        "opakowania zwrotne suma", "zwrotne suma", "pfand summe", "summe pfand",
        // Apotheke: "Bez recepty 6,99" wiederholt nur den Preis der Position darüber
        "bez recepty", "na recepte", "pelnoplatny", "refundacja")
    private val subtotalWords = listOf("zwischensumme", "zwsumme", "subtotal", "sub total", "ara toplam", "aratoplam", "zw summe", "suma czesciowa", "sprzedaz opod", "sprzedaz zwol", "sprzedaz opodatkowana", "sp op")
    private val totalWords = listOf("summe", "gesamt", "total", "zu zahlen", "zuzahlen", "endbetrag", "toplam", "razem", "suma", "importe", "totale", "amount due", "balance due", "do zaplaty", "zaplaty", "zu zahlen")
    private val serviceWords = listOf("service", "bedienung", "servis", "serwis", "coperto", "servizio", "gedeck")
    private val tipWords = listOf("trinkgeld", "gratuity", "bahsis", "napiwek", "mancia")
    private val tipShort = setOf("tip")
    private val taxPhrases = listOf("suma ptu", "summe mwst", "summe ust", "mwst summe", "total tax", "total vat", "tax total", "vat total",
        "toplam kdv", "kdv toplam", "suma vat")
    private val taxWords = listOf("mwst", "mehrwertsteuer", "umsatzsteuer", "steuer", "kdv", "netto", "brutto", "vat")
    private val taxShort = setOf("ust", "tax", "ptu", "iva", "vat")
    private val discountWords = listOf("rabatt", "nachlass", "discount", "indirim", "rabat", "opust", "gutschein", "coupon", "preisvorteil", "sconto", "ersparnis")
    private val depositWords = listOf("pfand", "leergut", "kaucja", "depozito", "opakowania zwrotne wyd")
    private val paymentWords = listOf("gegeben", "rueckgeld", "wechselgeld", "girocard", "kartenzahlung", "mastercard", "maestro", "visa", "kreditkarte",
        "ec karte", "eckarte", "bezahlt", "zahlung", "nakit", "kredi kart", "gotowka", "reszta", "karta", "cash", "change", "paypal", "kontaktlos")
    private val paymentShort = setOf("bar", "ec", "card")
    private val ignoreWords = listOf("datum", "uhrzeit", "tisch", "kasse", "beleg", "steuernr", "steuer nr", "steuernummer", "ust id", "ustid", "signatur",
        "danke", "vielen dank", "transaktion", "terminal", "kellner", "bediener", "rechnungsnr", "rechnung nr", "seriennr", "fis no", "paragon", "fiscal",
        "trace", "genehmigung", "kundenbeleg", "haendlerbeleg", "www", "http", "telefon", "oeffnungszeiten", "mitarbeiter", "filiale")
    private val ignoreShort = setOf("tel", "tse", "nip", "bon", "fax", "uid", "nr")

    private fun normalize(s: String): String {
        val lower = s.lowercase()
            .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
            .replace("ş", "s").replace("ı", "i").replace("ğ", "g").replace("ç", "c")
            .replace("ł", "l")
        // Ziffern statt Buchstaben in Wörtern ("0PO0ATKONANA" = "OPODATKOWANA"): nur, wo das Wort Buchstaben hat
        val fixed = lower.replace(Regex("[a-z0-9]*[a-z][a-z0-9]*")) { m ->
            m.value.replace('0', 'o').replace('1', 'l').replace('5', 's').replace('8', 'b')
        }
        val noAccents = Normalizer.normalize(fixed, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        return noAccents.replace(Regex("[^a-z]+"), " ").trim()
    }

    private fun Row.letters(): String = normalize(tokens.filter { it.amount == null }.joinToString(" ") { it.text })

    /** Wörter, deren Anfang beim Zuschneiden des Fotos abgeschnitten sein kann ("UMA PLN" statt "SUMA PLN"). */
    private val cutKeywords = listOf("suma", "summe", "opust", "opusty", "sprzedaz", "opodatkowana", "opakowania", "kaucja", "razem",
        "gotowka", "reszta", "rozliczenie", "rabatt", "gesamt", "total", "zwischensumme", "serwis", "service", "napiwek", "paragon",
        "pfand", "zaplaty", "trinkgeld", "bedienung")

    /** Ergänzt ein am linken Rand abgeschnittenes erstes Wort zum passenden Schlüsselwort. */
    private fun repairCut(n: String, hasPercent: Boolean): String {
        val words = n.split(" ")
        val w = words.first()
        if (w in taxShort || w in ignoreShort || w in paymentShort || w in tipShort || w in cutKeywords) return n
        val k = when {
            w == "tu" && hasPercent -> "ptu" // "PTU A 23%" ohne P
            w.length < 3 -> null
            else -> cutKeywords.filter { it.length - w.length in 1..2 && it.endsWith(w) }.minByOrNull { it.length }
        } ?: return n
        return (listOf(k) + words.drop(1)).joinToString(" ")
    }

    private fun isSalesPerTaxGroup(row: Row): Boolean {
        val n = repairCut(row.letters(), row.percent != null)
        return n.contains("sprzedaz") || n.split(" ").any { it.length >= 6 && textSimilarity(it, "opodatkowana") >= 0.7 }
    }

    private fun classify(row: Row): Kind {
        val n = repairCut(row.letters(), row.percent != null)
        if (n.isEmpty()) return Kind.NONE
        val words = n.split(" ").toSet()
        fun has(list: List<String>) = list.any { n.contains(it) }
        fun hasWord(set: Set<String>) = words.any { it in set }
        // Lesefehler zulassen: "SUHA PLN" ist "SUMA PLN", "OPODATKOMANA" ist "OPODATKOWANA"
        fun near(vararg keys: String) = keys.any { k -> words.any { w -> w.length >= 4 && textSimilarity(w, k) >= (if (k.length >= 8) 0.7 else 0.74) } }
        return when {
            has(infoWords) || near("lacznie") -> Kind.IGNORE
            has(subtotalWords) || near("zwischensumme", "opodatkowana", "sprzedaz") -> Kind.SUBTOTAL
            has(taxPhrases) -> Kind.TAX
            has(tipWords) || hasWord(tipShort) -> Kind.TIP
            (has(serviceWords) || near("serwis", "servis", "service")) && !has(ignoreWords) -> Kind.SERVICE
            has(depositWords) -> Kind.DEPOSIT
            has(discountWords) -> Kind.DISCOUNT
            has(ignoreWords) || hasWord(ignoreShort) -> Kind.IGNORE
            has(totalWords) || near("suma", "summe", "gesamt", "total", "razem", "toplam") -> Kind.TOTAL
            has(taxWords) || hasWord(taxShort) -> Kind.TAX
            has(paymentWords) || hasWord(paymentShort) -> Kind.PAYMENT
            else -> Kind.NONE
        }
    }

    // ---------- Positionen lesen ----------

    private val qtyTimesRx = Regex("""^(\d{1,3})\s?[xX×*]\s+(.+)$""")
    private val qtyLeadRx = Regex("""^(\d{1,2})\s+(?=\p{L})(.+)$""")
    /** "2 x 0,65", "3 Stk x 1,29", "2 St. * 0,99 1,98" (Beträge sind hier schon als 0.65 normiert) */
    private val unitRx = Regex("""^(\d{1,3})\s?(?:stk\.?|st\.?|stueck|stück|pcs|szt\.?|adet|op\.?|opak\.?)?\s?[xX×*"'“”]\s?(-?\d+\.\d{2})(?:\s?(?:€|eur)?\s?/?\s?(?:stk|st)?\.?)?(?:\s*=?\s*(-?\d+\.\d{2}))?\s*[*A-Za-z]?$""", RegexOption.IGNORE_CASE)
    /** "WINO BIAŁE 1 szt *23,00" -> Menge 1, Name "WINO BIAŁE" */
    private val unitTailRx = Regex("""\s+(\d{1,3})\s?(?:stk\.?|st\.?|szt\.?|adet|pcs)?\s?[xX×*"'“”]\s?-?\d+[.,]\d{2}$""", RegexOption.IGNORE_CASE)
    /** "PATELNIA 1 x" oder "PLACEK GULASZ 1 52,99" (das x wurde nicht gelesen) */
    private val qtyTailRx = Regex("""\s+(\d{1,3})(?:\s?[xX×*"'“”]|\s+-?\d+[.,]\d{2})$""")
    /** Produktnummer am Ende, z. B. "<H .2850 B", "OTC(2500A.5707B", "<P.12435 B" */
    private val productCodeRx = Regex("""\s+(?:<\S+\s+)?\S*?\.\d{4,6}\s*[A-D]?$""")
    private val weightRx = Regex("""^\d+[.,]\d{1,3}\s?kg\b.*""", RegexOption.IGNORE_CASE)

    private class MutableItem(var name: String, var quantity: Int, var price: Long, var uncertain: Boolean, val notes: MutableList<String> = mutableListOf(), var code: Char? = null) {
        var lastDiscount = 0L
    }

    private fun parseRows(r: Rows): ParsedReceipt {
        val rows = r.rows
        val items = mutableListOf<MutableItem>()
        var merchant = ""
        val totals = mutableListOf<Long>()
        var subtotal: Long? = null
        var salesSum = 0L // "SPRZEDAŻ OPODATKOWANA A/B/C": Umsatz je Steuergruppe, zusammen = Zwischensumme
        var service = 0L
        var servicePercent: Double? = null
        var tip = 0L
        val taxes = mutableListOf<TaxInfo>()
        var section = 0 // 0 = Kopf, 1 = Positionen, 2 = nach der Summe
        var pendingName: String? = null
        var pendingIndex = -10
        var pendingQty = 0 // Menge aus "2 x 0,65" für die nächste Position
        var lastDiscountItem: MutableItem? = null

        rows.forEachIndexed { idx, row ->
            val kind = classify(row).let { if (it == Kind.PAYMENT && section < 2) Kind.NONE else it }
            val price = row.price(r.left, r.width)
            val priceCents = price?.amount
            when (kind) {
                Kind.IGNORE -> { pendingName = null; return@forEachIndexed }
                Kind.SUBTOTAL -> {
                    if (priceCents != null) {
                        if (isSalesPerTaxGroup(row)) { salesSum += priceCents; subtotal = salesSum } else subtotal = priceCents
                    }
                    section = 2
                }
                Kind.TOTAL -> {
                    val a = priceCents ?: row.amounts.lastOrNull()?.amount
                    if (a != null && section != 3) totals += a
                    section = 2
                }
                Kind.SERVICE -> {
                    val a = priceCents ?: row.amounts.lastOrNull()?.amount
                    if (a != null && a > 0) { service = a; servicePercent = row.percent ?: servicePercent }
                }
                Kind.TIP -> { val a = priceCents ?: row.amounts.lastOrNull()?.amount; if (a != null && a > 0) tip = a }
                Kind.TAX -> parseTax(row)?.let { taxes += it }
                Kind.PAYMENT -> { if (section >= 1) section = 3 }
                Kind.DISCOUNT -> if (priceCents != null && section <= 1) {
                    val minus = -abs(priceCents)
                    val prev = items.lastOrNull()
                    if (prev != null && prev === lastDiscountItem && prev.lastDiscount == minus) {
                        // gleicher Betrag direkt nochmal: Rabatt-Summe ("OPUSTY ŁĄCZNIE"), nicht doppelt abziehen
                    } else if (prev != null) { prev.price += minus; prev.notes += "inkl. Rabatt ${Money.format(minus)}"; prev.lastDiscount = minus; lastDiscountItem = prev }
                    else items += MutableItem(cleanName(row, price).ifBlank { "Rabatt" }, 1, minus, price.fixed)
                }
                Kind.DEPOSIT -> if (priceCents != null && section == 2) {
                    var name = cleanName(row, price)
                    var qty = 1
                    (unitTailRx.find(name) ?: qtyTailRx.find(name))?.let { m -> qty = m.groupValues[1].toInt(); name = name.substring(0, m.range.first) }
                    items += MutableItem(name.ifBlank { "Pfand" }, qty, priceCents, price.fixed, mutableListOf("Pfand"))
                } else if (priceCents != null && section <= 1) {
                    val prev = items.lastOrNull()
                    val name = cleanName(row, price)
                    if (priceCents > 0 && prev != null && !normalize(prev.name).contains("pfand")) {
                        prev.price += priceCents; prev.notes += "inkl. Pfand ${Money.format(priceCents)}"
                    } else items += MutableItem(name.ifBlank { "Pfand" }, 1, priceCents, price.fixed)
                    section = 1
                }
                Kind.NONE -> {
                    if (section >= 2) {
                        // Steuertabelle unter der Summe ("A 19% 73,03 13,88 86,91")
                        if (row.percent != null && row.amounts.isNotEmpty()) parseTax(row)?.let { taxes += it }
                        return@forEachIndexed
                    }
                    val norm = normalizedAmounts(row)
                    val unit = unitRx.matchEntire(norm)
                    if (unit != null) {
                        val qty = unit.groupValues[1].toInt()
                        val unitPrice = (unit.groupValues[2].toDouble() * 100).roundToLong()
                        val lineTotal = unit.groupValues[3].takeIf { it.isNotEmpty() }?.let { (it.toDouble() * 100).roundToLong() }
                        val expected = qty * unitPrice
                        val prev = items.lastOrNull()
                        val next = rows.getOrNull(idx + 1)?.price(r.left, r.width)?.amount
                        when {
                            lineTotal == null && prev != null && abs(prev.price - expected) <= 1 -> prev.quantity = qty
                            lineTotal == null && next != null && abs(next - expected) <= 1 -> pendingQty = qty
                            pendingName != null && idx - pendingIndex == 1 -> {
                                items += MutableItem(pendingName!!, qty, lineTotal ?: expected, false); pendingName = null; section = 1
                            }
                            lineTotal != null && prev != null && abs(prev.price - lineTotal) <= 1 -> prev.quantity = qty
                            else -> { items += MutableItem("Position", qty, lineTotal ?: expected, true); section = 1 }
                        }
                        return@forEachIndexed
                    }
                    if (priceCents != null) {
                        // Negativer Betrag gleich dem Rabatt direkt davor: Rabatt-Summe, nicht doppelt zählen
                        if (priceCents < 0 && items.lastOrNull().let { it != null && it === lastDiscountItem && it.lastDiscount == priceCents }) return@forEachIndexed
                        var name = cleanName(row, price)
                        var qty = 1
                        qtyTimesRx.matchEntire(name)?.let { qty = it.groupValues[1].toInt(); name = it.groupValues[2] }
                            ?: qtyLeadRx.matchEntire(name)?.let { qty = it.groupValues[1].toInt(); name = it.groupValues[2] }
                        (unitTailRx.find(name) ?: qtyTailRx.find(name))?.let { m -> qty = m.groupValues[1].toInt(); name = name.substring(0, m.range.first) }
                        if (pendingQty > 0) { qty = pendingQty; pendingQty = 0 }
                        val letters = name.count { it.isLetter() }
                        if (weightRx.matches(row.text) || letters < 2) {
                            if (pendingName != null && idx - pendingIndex == 1) name = pendingName!!
                            else if (priceCents < 0 && items.isNotEmpty()) {
                                val prev = items.last()
                                if (prev === lastDiscountItem && prev.lastDiscount == priceCents) return@forEachIndexed
                                prev.price += priceCents; prev.notes += "inkl. Abzug ${Money.format(priceCents)}"
                                prev.lastDiscount = priceCents; lastDiscountItem = prev
                                return@forEachIndexed
                            } else if (weightRx.matches(row.text) && items.isNotEmpty() && items.last().price == 0L) {
                                items.last().price = priceCents; return@forEachIndexed
                            } else name = "Position"
                        }
                        if (pendingName != null && idx - pendingIndex == 1 && letters in 2..3 && pendingName!!.length > name.length) name = pendingName!!
                        items += MutableItem(name.trim(), qty, priceCents, price.fixed || name == "Position", code = price.code)
                        pendingName = null
                        section = 1
                    } else {
                        val text = row.tokens.filter { !it.percent }.joinToString(" ") { it.text }
                            .replace(productCodeRx, "").let { t -> if (row.amounts.isEmpty()) cleanName(row).replace(productCodeRx, "") else t.trim() }
                        if (text.count { it.isLetter() } >= 2) {
                            if (section == 0 && merchant.isBlank() && row.amounts.isEmpty() && text.count { it.isLetter() } >= 3) merchant = title(row)
                            pendingName = text; pendingIndex = idx
                        }
                    }
                }
            }
        }
        // Steuergruppe vor dem Namen ("BBARSZCZ" bei Preis "18,00B"): nur wenn das bei fast allen Positionen so ist
        fun prefixed(i: MutableItem) = i.code != null && i.name.length > 3 && i.name[0] == i.code && (i.name[1].isUpperCase() || i.name[1].isDigit())
        val coded = items.filter { it.code != null }
        if (coded.size >= 3 && coded.count(::prefixed) >= coded.size * 0.8) items.filter(::prefixed).forEach { it.name = it.name.substring(1) }
        return finish(merchant, items.map { ParsedItem(it.name, it.quantity, it.price, it.uncertain, it.notes.joinToString(", ").ifBlank { null }) },
            subtotal, totals, service, servicePercent, tip, taxes)
    }

    private fun normalizedAmounts(row: Row): String =
        row.tokens.joinToString(" ") { t ->
            t.amount?.let { a -> (if (a < 0) "-" else "") + "${abs(a) / 100}.${(abs(a) % 100).toString().padStart(2, '0')}" } ?: t.text
        }

    private fun cleanName(row: Row, price: Token? = null): String {
        val idx = price?.let { p -> row.tokens.indexOf(p) } ?: -1
        val text = (if (idx >= 0) row.tokens.subList(0, idx).filter { !it.percent } else row.tokens.filter { it.amount == null && !it.percent })
            .joinToString(" ") { it.text }
        return text.replace(Regex("""\s+[A-D*]$"""), "")      // Steuerkennzeichen am Ende
            .replace(Regex("""(€|EUR)"""), "")
            .replace(Regex("""^[\s.:\-*]+|[\s.:\-*]+$"""), "")
            .trim()
    }

    /** Überschrift: nur Wörter in großer Schrift, eng stehende Teile ("Restaur" "acj a") zusammengefügt. */
    private fun title(row: Row): String {
        val maxH = row.tokens.maxOf { it.h }
        val big = row.tokens.filter { it.h >= maxH * 0.75 }
        val sb = StringBuilder()
        big.forEachIndexed { i, t ->
            if (i > 0 && t.left - big[i - 1].right > maxH * 0.3) sb.append(' ')
            sb.append(t.text)
        }
        return sb.toString().replace(Regex("""^[^\p{L}\d]+|[^\p{L}\d.)]+$"""), "").trim()
    }

    private fun parseTax(row: Row): TaxInfo? {
        val rate = row.percent
        val amounts = row.amounts.mapNotNull { it.amount }.filter { it > 0 }
        if (amounts.isEmpty()) return null
        if (amounts.size >= 3) {
            for (a in amounts) for (b in amounts) for (c in amounts) {
                if (a != b && abs(a + b - c) <= 1 && b < a && c > a) return TaxInfo(rate, b)
            }
        }
        if (amounts.size >= 2 && rate != null) {
            for (x in amounts) for (y in amounts) if (x != y) {
                if (abs(y * rate / (100 + rate) - x) <= 1.5 || abs(y * rate / 100 - x) <= 1.5) return TaxInfo(rate, x)
            }
            return TaxInfo(rate, amounts.min())
        }
        return TaxInfo(rate, amounts.last())
    }

    // ---------- Summen abgleichen und korrigieren ----------

    private fun finish(
        merchant: String,
        itemsIn: List<ParsedItem>,
        subtotalIn: Long?,
        totalsIn: List<Long>,
        service: Long,
        servicePercent: Double?,
        tip: Long,
        taxesIn: List<TaxInfo>,
    ): ParsedReceipt {
        var items = itemsIn
        val taxes = taxesIn.distinctBy { it.ratePercent to it.amountCents }
            .groupBy { it.ratePercent }.map { (_, list) -> list.first() }
            // "Summe MwSt" ohne Satz wiederholt nur die Einzelbeträge
            .let { all ->
                val rated = all.filter { it.ratePercent != null }
                if (rated.isEmpty()) all else all.filter { t ->
                    t.ratePercent != null || (t.amountCents != rated.sumOf { it.amountCents } && rated.none { it.amountCents == t.amountCents })
                }
            }
        val taxSum = taxes.sumOf { it.amountCents }
        val total = totalsIn.maxOrNull()
        var subtotal = subtotalIn ?: totalsIn.filter { it != total }.maxOrNull()
        val itemsSum = items.sumOf { it.priceCents }
        // Prozentsatz fehlt oder ist unlesbar ("SERWIS 10." ohne %): aus Service und Positionen ableiten
        var servicePercent = servicePercent
        if (servicePercent == null && service > 0 && itemsSum > 0) {
            val p = Math.round(service * 200.0 / itemsSum) / 2.0
            if (p in 0.5..30.0 && abs(Math.round(itemsSum * p / 100.0) - service) <= 1) servicePercent = p
        }

        // Kommt die Steuer obendrauf? Dann ist Summe = Positionen + Service + Trinkgeld + Steuer
        val baseKnown = subtotal ?: itemsSum
        val taxAdded = taxSum > 0 && total != null &&
            abs(total - (baseKnown + service + tip + taxSum)) <= 2 && abs(total - (baseKnown + service + tip)) > 2
        if (subtotal != null && total != null && subtotal == total && (service > 0 || taxAdded)) subtotal = null

        // Mögliche Bezugsgrößen: Trinkgeld und Service können in der Summe stecken oder nicht
        val tax = if (taxAdded) taxSum else 0L
        val refs = listOfNotNull(subtotal) + (total?.let { t ->
            listOf(t - service - tip - tax, t - service - tax, t - tip - tax, t - tax, t)
        } ?: emptyList())
        val reference = refs.firstOrNull { abs(it - itemsSum) <= 1 } ?: refs.firstOrNull()

        var check = SumCheck.UNKNOWN
        var diff = 0L
        if (reference != null && items.isNotEmpty()) {
            diff = reference - itemsSum
            if (abs(diff) <= 1) { check = SumCheck.OK; diff = 0 } else {
                val candidates = corrections(items, reference)
                if (candidates.size == 1) { items = apply(items, candidates.single()); check = SumCheck.CORRECTED; diff = 0 } else {
                    check = SumCheck.MISMATCH
                    val involved = candidates.map { it.first }.toSet()
                    items = items.mapIndexed { i, it -> if (it.uncertain) it else it.copy(uncertain = i in involved || suspicious(it, diff)) }
                }
            }
        }
        return ParsedReceipt(merchant, items, subtotal, total, service, servicePercent, tip, taxes, !taxAdded, check, diff)
    }

    private val confusions = mapOf(
        '0' to "869", '8' to "0369", '6' to "085", '5' to "63", '3' to "85", '1' to "74", '7' to "12", '9' to "80", '4' to "1", '2' to "7",
    )

    /** Sucht Ziffern, deren Änderung die Summe stimmig macht. Nur eine eindeutige wird übernommen. */
    private fun corrections(items: List<ParsedItem>, reference: Long): List<Pair<Int, Long>> {
        val sum = items.sumOf { it.priceCents }
        val candidates = mutableListOf<Pair<Int, Long>>()
        items.forEachIndexed { i, item ->
            val digits = abs(item.priceCents).toString().padStart(3, '0')
            for (pos in digits.indices) for (alt in confusions[digits[pos]].orEmpty()) {
                val changed = digits.substring(0, pos) + alt + digits.substring(pos + 1)
                val value = changed.toLong() * (if (item.priceCents < 0) -1 else 1)
                if (sum - item.priceCents + value == reference) candidates += i to value
            }
        }
        // Unsichere Zeilen zuerst; nur eindeutige Korrekturen übernehmen
        return candidates.filter { items[it.first].uncertain }.ifEmpty { candidates }.distinct()
    }

    private fun apply(items: List<ParsedItem>, fix: Pair<Int, Long>): List<ParsedItem> {
        val (i, value) = fix
        return items.mapIndexed { k, it ->
            if (k == i) it.copy(priceCents = value, uncertain = true,
                note = listOfNotNull(it.note, "automatisch korrigiert (gelesen: ${Money.format(it.priceCents)})").joinToString(", "))
            else it
        }
    }

    /** Bei falscher Summe: Zeilen, die zur Abweichung passen könnten, markieren. */
    private fun suspicious(item: ParsedItem, diff: Long) = item.name == "Position" || abs(diff) == abs(item.priceCents)

    // ---------- Hilfen ----------

    fun similarity(a: String, b: String): Double = textSimilarity(normalize(a), normalize(b))

    private fun textSimilarity(x: String, y: String): Double {
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        val d = Array(x.length + 1) { IntArray(y.length + 1) }
        for (i in 0..x.length) d[i][0] = i
        for (j in 0..y.length) d[0][j] = j
        for (i in 1..x.length) for (j in 1..y.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
        }
        return 1.0 - d[x.length][y.length].toDouble() / maxOf(x.length, y.length)
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 1f
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
