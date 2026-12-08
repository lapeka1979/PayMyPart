package de.paymypart.app.logic

/** Eine Person am Tisch. [colorIndex] wählt die feste Farbe in der Oberfläche. */
data class Person(val id: Int, val name: String, val colorIndex: Int)

/**
 * Eine Position auf dem Bon. [priceCents] ist der Gesamtpreis der Zeile (bei Menge 3 also alle drei zusammen)
 * und kann negativ sein (z. B. Leergut).
 */
data class Item(
    val id: Long,
    val name: String,
    val priceCents: Long,
    val quantity: Int = 1,
    /** Wer teilt sich die Position: Person-ID zu Gewicht (1 = gleicher Anteil). */
    val shares: Map<Int, Int> = emptyMap(),
    /** Die Erkennung war sich nicht sicher: bitte prüfen. */
    val uncertain: Boolean = false,
    /** Hinweis für die Anzeige, z. B. "inkl. Pfand 0,25 €" oder "automatisch korrigiert". */
    val note: String? = null,
)

/** Wie ein Zuschlag (Service, Trinkgeld) auf die Personen verteilt wird. */
enum class FeeMode { PROPORTIONAL, EQUAL, IGNORE }

data class Fees(
    /** Servicegebühr vom Bon. */
    val serviceCents: Long = 0,
    val servicePercent: Double? = null,
    /** true: Service wird als [servicePercent] Prozent der Positionen berechnet statt als fester Betrag. */
    val serviceAsPercent: Boolean = false,
    val serviceMode: FeeMode = FeeMode.PROPORTIONAL,
    /** Mehrwertsteuer vom Bon (Summe aller Steuersätze). */
    val taxCents: Long = 0,
    /** Steuersatz, falls nur einer erkannt wurde (nur zur Anzeige). */
    val taxRatePercent: Double? = null,
    /** true: Steuer steckt schon in den Preisen (Deutschland). false: kommt obendrauf (z. B. USA). */
    val taxIncluded: Boolean = true,
    /** true: MwSt. wird als [taxRatePercent] Prozent berechnet statt als fester Betrag vom Bon. */
    val taxAsPercent: Boolean = false,
    /** Trinkgeld in Prozent der Rechnung plus fester Betrag. */
    val tipPercent: Double = 0.0,
    val tipCents: Long = 0,
    val tipMode: FeeMode = FeeMode.PROPORTIONAL,
    /** Rabatt oder Gutschein auf die ganze Rechnung (positiver Betrag), wird anteilig abgezogen. */
    val discountCents: Long = 0,
) {
    /** Servicegebühr in Cent; bei Prozent-Angabe aus der Summe der Positionen [itemsCents] berechnet. */
    fun serviceFor(itemsCents: Long): Long =
        if (serviceAsPercent && servicePercent != null) Math.round(itemsCents * servicePercent / 100.0) else serviceCents

    /**
     * MwSt. in Cent. Bei Prozent-Angabe aus [baseCents] (Positionen + Service − Rabatt) berechnet:
     * obendrauf = Basis × Satz, enthalten = der in der Basis steckende Anteil.
     */
    fun taxFor(baseCents: Long): Long {
        val rate = taxRatePercent
        if (!taxAsPercent || rate == null) return taxCents
        return if (taxIncluded) Math.round(baseCents * rate / (100.0 + rate)) else Math.round(baseCents * rate / 100.0)
    }
}

/** Ein Bon mit allem, was zur Abrechnung gehört. */
data class Receipt(
    val merchant: String = "",
    val items: List<Item> = emptyList(),
    val fees: Fees = Fees(),
    /** Summe laut Bon, falls erkannt. Dient zur Kontrolle. */
    val printedTotalCents: Long? = null,
)

/** Eine gespeicherte Rechnung mit allem, was zur Abrechnung gehört. */
data class SavedBill(
    val id: Long,
    val createdAt: Long,
    val currency: String,
    val persons: List<Person>,
    val receipt: Receipt,
    val payerId: Int?,
    /** Personen, die ihren Anteil schon bezahlt haben. */
    val paid: Set<Int>,
    /** Gruppe, z. B. "Warschau-Trip" oder "WG". */
    val group: String? = null,
    /** Wert von 1 Einheit der Währung in Euro am Tag der Rechnung (null = noch unbekannt). */
    val eurRate: Double? = null,
    /** Dateinamen der gespeicherten Bon-Fotos. */
    val photos: List<String> = emptyList(),
) {
    /** Kurs für Umrechnung in Euro; bei Euro immer 1. */
    val rateToEur: Double? get() = if (currency == "EUR") 1.0 else eurRate
}
