package de.paymypart.app.logic

import kotlin.math.floor
import kotlin.math.roundToLong

/** Anteil einer Person an einer Position. [divisor] z. B. "÷ 3" oder "2/3", null wenn allein. */
data class ShareLine(val itemName: String, val divisor: String?, val cents: Long)

data class PersonResult(
    val person: Person,
    val lines: List<ShareLine>,
    val itemsCents: Long,
    val serviceCents: Long,
    val taxAddedCents: Long,
    val tipCents: Long,
    val discountCents: Long,
    /** Davon enthaltene Mehrwertsteuer (nur Information, wenn die Steuer im Preis steckt). */
    val taxIncludedCents: Long,
    /** Zu zahlender Betrag. Alle Beträge zusammen ergeben genau [SplitResult.grandTotalCents]. */
    val totalCents: Long,
    /** Cent, die beim Runden dazugekommen (+) oder weggefallen (−) sind. */
    val roundingCents: Long,
)

data class SplitResult(
    val persons: List<PersonResult>,
    val grandTotalCents: Long,
    val itemsCents: Long,
    val serviceCents: Long,
    val taxAddedCents: Long,
    val tipCents: Long,
    val discountCents: Long,
    /** Positionen, die noch niemandem zugewiesen sind. Sie fehlen in der Abrechnung. */
    val unassigned: List<Item>,
)

/**
 * Rechnet aus, wer wie viel zahlt. Alles wird zuerst genau (mit Bruchteilen von Cent) gerechnet und
 * am Ende so gerundet, dass die Beträge zusammen exakt die Gesamtsumme ergeben.
 */
object SplitCalculator {

    fun calculate(persons: List<Person>, receipt: Receipt): SplitResult {
        val fees = receipt.fees
        val exactItems = persons.associate { it.id to 0.0 }.toMutableMap()
        val lines = persons.associate { it.id to mutableListOf<ShareLine>() }
        val unassigned = mutableListOf<Item>()
        var itemsTotal = 0L

        for (item in receipt.items) {
            val shares = item.shares.filter { (id, w) -> w > 0 && id in exactItems }
            if (shares.isEmpty()) {
                if (item.priceCents != 0L) unassigned += item
                continue
            }
            itemsTotal += item.priceCents
            val weightSum = shares.values.sum()
            val equal = shares.values.toSet().size == 1
            for ((id, w) in shares) {
                val part = item.priceCents.toDouble() * w / weightSum
                exactItems[id] = exactItems.getValue(id) + part
                val divisor = when {
                    shares.size == 1 -> null
                    equal -> "÷ ${shares.size}"
                    else -> "$w/$weightSum"
                }
                lines.getValue(id) += ShareLine(item.name, divisor, part.roundToLong())
            }
        }

        val participants = persons.filter { p -> receipt.items.any { (it.shares[p.id] ?: 0) > 0 } }
        val serviceUsed = if (fees.serviceMode == FeeMode.IGNORE) 0L else fees.serviceFor(itemsTotal)
        val discount = fees.discountCents.coerceAtLeast(0)
        val taxTotal = fees.taxFor(itemsTotal + serviceUsed - discount)
        val taxAdded = if (fees.taxIncluded) 0L else taxTotal
        val billBeforeTip = itemsTotal + serviceUsed + taxAdded - discount
        val tipTotal = if (fees.tipMode == FeeMode.IGNORE) 0L
        else (billBeforeTip * fees.tipPercent / 100.0).roundToLong() + fees.tipCents
        val grandTotal = billBeforeTip + tipTotal

        val service = distribute(serviceUsed, fees.serviceMode, participants, exactItems, itemsTotal)
        val tax = distribute(taxAdded, FeeMode.PROPORTIONAL, participants, exactItems, itemsTotal)
        val tip = distribute(tipTotal, fees.tipMode, participants, exactItems, itemsTotal)
        val disc = distribute(discount, FeeMode.PROPORTIONAL, participants, exactItems, itemsTotal)

        val exactTotals = persons.map { p ->
            exactItems.getValue(p.id) + service.getValue(p.id) + tax.getValue(p.id) +
                tip.getValue(p.id) - disc.getValue(p.id)
        }
        val rounded = roundToTotal(exactTotals, grandTotal, persons.map { it.id in participants.map { q -> q.id } })

        // Enthaltene Steuer: bei bekanntem Satz aus dem Betrag, sonst anteilig wie auf dem Bon
        val includedTax = persons.indices.map { i ->
            if (!fees.taxIncluded || taxTotal == 0L || grandTotal == 0L) 0L
            else {
                val rate = fees.taxRatePercent
                // Prozent-Angabe: Trinkgeld enthält keine MwSt.
                if (rate != null && fees.taxAsPercent) ((rounded[i] - tip.getValue(persons[i].id)) * rate / (100.0 + rate)).roundToLong()
                else if (rate != null) (rounded[i] * rate / (100.0 + rate)).roundToLong()
                else (fees.taxCents.toDouble() * rounded[i] / grandTotal).roundToLong()
            }
        }

        val results = persons.mapIndexed { i, p ->
            PersonResult(
                person = p,
                lines = lines.getValue(p.id),
                itemsCents = exactItems.getValue(p.id).roundToLong(),
                serviceCents = service.getValue(p.id).roundToLong(),
                taxAddedCents = tax.getValue(p.id).roundToLong(),
                tipCents = tip.getValue(p.id).roundToLong(),
                discountCents = disc.getValue(p.id).roundToLong(),
                taxIncludedCents = includedTax[i],
                totalCents = rounded[i],
                roundingCents = rounded[i] - exactTotals[i].roundToLong(),
            )
        }
        return SplitResult(results, grandTotal, itemsTotal, serviceUsed, taxAdded, tipTotal, discount, unassigned)
    }

    private fun distribute(
        amount: Long,
        mode: FeeMode,
        participants: List<Person>,
        exactItems: Map<Int, Double>,
        itemsTotal: Long,
    ): Map<Int, Double> {
        val out = exactItems.keys.associateWith { 0.0 }.toMutableMap()
        if (amount == 0L || participants.isEmpty() || mode == FeeMode.IGNORE) return out
        val proportional = mode == FeeMode.PROPORTIONAL && itemsTotal != 0L
        for (p in participants) {
            out[p.id] = if (proportional) amount * exactItems.getValue(p.id) / itemsTotal
            else amount.toDouble() / participants.size
        }
        return out
    }

    /**
     * Rundet so, dass die Summe genau [total] ergibt (Verfahren des größten Rests). Übrige Cent gehen an
     * die Personen mit dem größten abgeschnittenen Rest; bei Gleichstand an die weiter vorne.
     */
    fun roundToTotal(exact: List<Double>, total: Long, eligible: List<Boolean> = exact.map { true }): List<Long> {
        if (exact.isEmpty()) return emptyList()
        val floors = exact.map { floor(it + 1e-9).toLong() }.toMutableList()
        var rest = total - floors.sum()
        val order = exact.indices
            .filter { eligible[it] }
            .ifEmpty { exact.indices.toList() }
            .sortedWith(compareByDescending<Int> { exact[it] - floors[it] }.thenBy { it })
        var k = 0
        while (rest > 0 && order.isNotEmpty()) { floors[order[k % order.size]]++; rest--; k++ }
        val reverse = order.reversed()
        k = 0
        while (rest < 0 && reverse.isNotEmpty()) { floors[reverse[k % reverse.size]]--; rest++; k++ }
        return floors
    }
}
