package de.paymypart.app.logic

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

/** Offener Betrag (in Euro-Cent): [from] schuldet [to]. */
data class Debt(val from: String, val to: String, val cents: Long, val billId: Long)

/** Eine Überweisung zum Ausgleich. */
data class Transfer(val from: String, val to: String, val cents: Long)

data class Balances(
    /** Offene Schulden aus allen Rechnungen. */
    val debts: List<Debt>,
    /** Saldo je Name: positiv = bekommt Geld, negativ = muss zahlen. */
    val net: Map<String, Long>,
    /** Möglichst wenige Überweisungen, die alles ausgleichen. */
    val transfers: List<Transfer>,
    /** Rechnungen in fremder Währung ohne bekannten Kurs (nicht enthalten). */
    val missingRate: Int,
)

/**
 * Rechnet offene Beträge über mehrere Rechnungen zusammen. Personen werden über ihren Namen erkannt
 * (Groß-/Kleinschreibung egal), alle Beträge werden in Euro umgerechnet.
 */
object Settlement {

    fun debts(bills: List<SavedBill>): List<Debt> = bills.flatMap { b ->
        val payer = b.persons.firstOrNull { it.id == b.payerId } ?: return@flatMap emptyList()
        val rate = b.rateToEur ?: return@flatMap emptyList()
        SplitCalculator.calculate(b.persons, b.receipt).persons
            .filter { it.person.id != payer.id && it.person.id !in b.paid && it.totalCents > 0 }
            .map { Debt(it.person.name.trim(), payer.name.trim(), (it.totalCents * rate).roundToLong(), b.id) }
    }

    fun balances(bills: List<SavedBill>): Balances {
        val debts = debts(bills)
        // Namen vereinheitlichen: erste Schreibweise gewinnt
        val display = mutableMapOf<String, String>()
        fun key(n: String) = display.getOrPut(n.lowercase()) { n }
        val net = mutableMapOf<String, Long>()
        for (d in debts) {
            val f = key(d.from); val t = key(d.to)
            net[f] = (net[f] ?: 0) - d.cents
            net[t] = (net[t] ?: 0) + d.cents
        }
        val missing = bills.count { it.payerId != null && it.rateToEur == null }
        return Balances(debts, net.filterValues { it != 0L }, transfers(net), missing)
    }

    /** Größter Schuldner zahlt an größten Gläubiger, bis alles ausgeglichen ist. */
    fun transfers(net: Map<String, Long>): List<Transfer> {
        val creditors = net.filterValues { it > 0 }.map { it.key to it.value }.toMutableList()
        val debtors = net.filterValues { it < 0 }.map { it.key to -it.value }.toMutableList()
        val out = mutableListOf<Transfer>()
        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            creditors.sortByDescending { it.second }; debtors.sortByDescending { it.second }
            val (c, ca) = creditors[0]; val (d, da) = debtors[0]
            val x = min(ca, da)
            if (x > 0) out += Transfer(d, c, x)
            if (ca - x <= 0) creditors.removeAt(0) else creditors[0] = c to ca - x
            if (da - x <= 0) debtors.removeAt(0) else debtors[0] = d to da - x
        }
        return out.filter { abs(it.cents) > 0 }
    }
}
