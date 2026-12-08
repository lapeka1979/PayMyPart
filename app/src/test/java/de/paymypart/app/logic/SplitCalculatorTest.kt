package de.paymypart.app.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitCalculatorTest {
    private val anna = Person(1, "Anna", 0)
    private val ben = Person(2, "Ben", 1)
    private val clara = Person(3, "Clara", 2)
    private val david = Person(4, "David", 3)
    private val all = listOf(anna, ben, clara, david)

    private fun item(name: String, cents: Long, vararg ids: Int) =
        Item(name.hashCode().toLong(), name, cents, shares = ids.associateWith { 1 })

    private val dinner = listOf(
        item("Pizza Margherita", 950, 1),
        item("Spaghetti Carbonara", 1290, 2),
        item("Risotto ai Funghi", 1350, 4),
        item("Insalata Caprese", 840, 3),
        item("Bruschetta", 690, 1, 2, 3, 4),
        item("Rotwein", 2400, 1, 2, 3),
        item("Wasser", 450, 4),
        item("Tiramisu", 720, 2, 4),
    )

    @Test
    fun beispielAusDemEntwurf() {
        val r = SplitCalculator.calculate(all, Receipt(items = dinner, fees = Fees(serviceCents = 869, taxCents = 1526, taxRatePercent = 19.0)))
        assertEquals(9559, r.grandTotalCents)
        assertEquals(listOf(2115L, 2885L, 1994L, 2565L), r.persons.map { it.totalCents })
        assertEquals(r.grandTotalCents, r.persons.sumOf { it.totalCents })
        val ben = r.persons[1]
        assertEquals(262, ben.serviceCents)
        assertEquals(461, ben.taxIncludedCents)
        assertEquals("÷ 3", ben.lines.first { it.itemName == "Rotwein" }.divisor)
    }

    @Test
    fun serviceInProzentAufDieSumme() {
        // 10 % auf 86,90 € Positionen = 8,69 €, gleiches Ergebnis wie der feste Betrag im Entwurf
        val fees = Fees(serviceCents = 0, servicePercent = 10.0, serviceAsPercent = true, taxCents = 1526, taxRatePercent = 19.0)
        val r = SplitCalculator.calculate(all, Receipt(items = dinner, fees = fees))
        assertEquals(869, r.serviceCents)
        assertEquals(9559, r.grandTotalCents)
        assertEquals(listOf(2115L, 2885L, 1994L, 2565L), r.persons.map { it.totalCents })
        assertEquals(869, fees.serviceFor(8690))
        assertEquals(0, fees.copy(serviceAsPercent = false).serviceFor(8690))
    }

    @Test
    fun mwstInProzentObendrauf() {
        // 10 % MwSt. auf Positionen + 10 % Service jeder Person
        val fees = Fees(servicePercent = 10.0, serviceAsPercent = true, taxRatePercent = 10.0, taxAsPercent = true, taxIncluded = false)
        val items = listOf(item("Barszcz", 1800, 1), item("Placek", 5299, 1), item("Pierogi", 3000, 2))
        val r = SplitCalculator.calculate(listOf(anna, ben), Receipt(items = items, fees = fees))
        assertEquals(1010, r.serviceCents)
        assertEquals(1111, r.taxAddedCents)
        assertEquals(listOf(781L, 330L), r.persons.map { it.taxAddedCents })
        assertEquals(10099 + 1010 + 1111L, r.grandTotalCents)
        assertEquals(r.grandTotalCents, r.persons.sumOf { it.totalCents })
        // Anna: 70,99 + 7,10 Service + 7,81 MwSt.
        assertEquals(8590, r.persons[0].totalCents)
    }

    @Test
    fun mwstInProzentEnthalten() {
        val fees = Fees(taxRatePercent = 10.0, taxAsPercent = true, taxIncluded = true)
        val r = SplitCalculator.calculate(listOf(anna), Receipt(items = listOf(item("Essen", 1100, 1)), fees = fees))
        assertEquals(1100, r.grandTotalCents)
        assertEquals(100, r.persons[0].taxIncludedCents)
    }

    @Test
    fun serviceGleichVerteilt() {
        val r = SplitCalculator.calculate(all, Receipt(items = dinner, fees = Fees(serviceCents = 800, serviceMode = FeeMode.EQUAL)))
        assertEquals(listOf(200L, 200L, 200L, 200L), r.persons.map { it.serviceCents })
        assertEquals(8690 + 800L, r.persons.sumOf { it.totalCents })
    }

    @Test
    fun serviceIgnoriert() {
        val r = SplitCalculator.calculate(all, Receipt(items = dinner, fees = Fees(serviceCents = 869, serviceMode = FeeMode.IGNORE)))
        assertEquals(8690, r.grandTotalCents)
    }

    @Test
    fun steuerObendrauf() {
        val items = listOf(item("Burger", 1000, 1), item("Salad", 3000, 2))
        val r = SplitCalculator.calculate(listOf(anna, ben), Receipt(items = items, fees = Fees(taxCents = 355, taxIncluded = false)))
        assertEquals(4355, r.grandTotalCents)
        assertEquals(listOf(1089L, 3266L), r.persons.map { it.totalCents })
    }

    @Test
    fun trinkgeldUndRabatt() {
        val items = listOf(item("A", 1000, 1), item("B", 1000, 2))
        val r = SplitCalculator.calculate(listOf(anna, ben), Receipt(items = items, fees = Fees(tipPercent = 10.0, discountCents = 200)))
        // (2000 - 200) * 1,10 = 1980
        assertEquals(1980, r.grandTotalCents)
        assertEquals(listOf(990L, 990L), r.persons.map { it.totalCents })
    }

    @Test
    fun gewichtetGeteilt() {
        val wine = Item(1, "Wein", 3000, shares = mapOf(1 to 2, 2 to 1))
        val r = SplitCalculator.calculate(listOf(anna, ben), Receipt(items = listOf(wine)))
        assertEquals(listOf(2000L, 1000L), r.persons.map { it.totalCents })
        assertEquals("2/3", r.persons[0].lines.single().divisor)
    }

    @Test
    fun offenePositionenWerdenGemeldet() {
        val items = listOf(item("A", 500, 1), item("B", 700))
        val r = SplitCalculator.calculate(listOf(anna, ben), Receipt(items = items))
        assertEquals(500, r.grandTotalCents)
        assertEquals("B", r.unassigned.single().name)
    }

    @Test
    fun rundungErgibtImmerDieSumme() {
        val items = listOf(item("Pizza", 1000, 1, 2, 3))
        val r = SplitCalculator.calculate(listOf(anna, ben, clara), Receipt(items = items))
        assertEquals(1000, r.persons.sumOf { it.totalCents })
        assertTrue(r.persons.all { it.totalCents in 333..334 })
    }

    @Test
    fun geldFormat() {
        assertEquals("1.234,50 €", Money.format(123450))
        assertEquals("−0,05 €", Money.format(-5))
        assertEquals(1290L, Money.parse("12,90"))
        assertEquals(123450L, Money.parse("1.234,50"))
        assertEquals(-350L, Money.parse("3,50-"))
        assertEquals(700L, Money.parse("7"))
        assertEquals(1250L, Money.parse("12.5"))
    }
}
