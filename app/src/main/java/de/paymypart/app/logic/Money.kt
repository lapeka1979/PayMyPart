package de.paymypart.app.logic

import kotlin.math.abs

object Money {
    /** Währung des aktuellen Bons (ISO-Code). Wird beim Einlesen gesetzt. */
    var currency: String = "EUR"

    val symbol get() = symbolOf(currency)

    fun symbolOf(code: String) = when (code) {
        "EUR" -> "€"; "PLN" -> "zł"; "TRY" -> "₺"; "USD" -> "$"; "GBP" -> "£"; "CZK" -> "Kč"; else -> code
    }

    /** 1290 -> "12,90 €" */
    fun format(cents: Long, withSymbol: Boolean = true, currency: String? = null): String {
        val sign = if (cents < 0) "−" else ""
        val a = abs(cents)
        val euros = (a / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        val s = "$sign$euros,${(a % 100).toString().padStart(2, '0')}"
        return if (withSymbol) "$s ${currency?.let { symbolOf(it) } ?: symbol}" else s
    }

    /** "12,90", "12.90", "1.234,50", "-3,5", "7" -> Cent. Null, wenn keine Zahl. */
    fun parse(text: String): Long? {
        var t = text.trim().replace("€", "").replace(" ", "").replace('−', '-')
        if (t.isEmpty()) return null
        val negative = t.startsWith("-") || t.endsWith("-")
        t = t.trim('-')
        val lastSep = maxOf(t.lastIndexOf(','), t.lastIndexOf('.'))
        val (whole, frac) = if (lastSep >= 0 && t.length - lastSep - 1 in 1..2) {
            t.substring(0, lastSep).replace(".", "").replace(",", "") to t.substring(lastSep + 1).padEnd(2, '0')
        } else t.replace(".", "").replace(",", "") to "00"
        if (whole.isNotEmpty() && !whole.all { it.isDigit() }) return null
        if (!frac.all { it.isDigit() }) return null
        val cents = (whole.ifEmpty { "0" }.toLongOrNull() ?: return null) * 100 + frac.toLong()
        return if (negative) -cents else cents
    }

    /** 19.0 -> "19", 7.5 -> "7,5" */
    fun percent(p: Double): String =
        if (p == p.toLong().toDouble()) p.toLong().toString() else p.toString().replace('.', ',')
}
