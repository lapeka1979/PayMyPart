package de.paymypart.app.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class SettlementTest {
    private fun bill(id: Long, payer: String, shares: Map<String, Long>, currency: String = "EUR", rate: Double? = null, paid: Set<String> = emptySet()): SavedBill {
        val persons = shares.keys.mapIndexed { i, n -> Person(i + 1, n, i) }
        val items = shares.entries.mapIndexed { i, (n, c) -> Item(i.toLong(), "X", c, shares = mapOf(persons.first { it.name == n }.id to 1)) }
        return SavedBill(id, id, currency, persons, Receipt(items = items), persons.first { it.name == payer }.id,
            persons.filter { it.name in paid }.map { it.id }.toSet(), eurRate = rate)
    }

    @Test
    fun mehrereRechnungenWerdenVerrechnet() {
        val bills = listOf(
            bill(1, "Anna", mapOf("Anna" to 1000, "Ben" to 2000, "Clara" to 3000)),
            bill(2, "ben", mapOf("Anna" to 1500, "ben" to 500)),
        )
        val b = Settlement.balances(bills)
        // Ben schuldet Anna 20, Clara schuldet Anna 30, Anna schuldet Ben 15 -> Anna +35, Ben -5, Clara -30
        assertEquals(mapOf("Anna" to 3500L, "Ben" to -500L, "Clara" to -3000L), b.net)
        assertEquals(listOf(Transfer("Clara", "Anna", 3000), Transfer("Ben", "Anna", 500)), b.transfers)
    }

    @Test
    fun bezahlteUndFremdwaehrung() {
        val bills = listOf(
            bill(1, "Anna", mapOf("Anna" to 1000, "Ben" to 2000), paid = setOf("Ben")),
            bill(2, "Anna", mapOf("Anna" to 1000, "Ben" to 10000), currency = "PLN", rate = 0.235),
            bill(3, "Anna", mapOf("Anna" to 1000, "Ben" to 5000), currency = "PLN"),
        )
        val b = Settlement.balances(bills)
        assertEquals(listOf(Transfer("Ben", "Anna", 2350)), b.transfers)
        assertEquals(1, b.missingRate)
    }
}
