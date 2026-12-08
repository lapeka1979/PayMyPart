package de.paymypart.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.paymypart.app.data.BillStore
import de.paymypart.app.data.SavedBill
import de.paymypart.app.logic.Fees
import de.paymypart.app.logic.Item
import de.paymypart.app.logic.Money
import de.paymypart.app.logic.ParsedReceipt
import de.paymypart.app.logic.Person
import de.paymypart.app.logic.Receipt
import de.paymypart.app.logic.ReceiptParser
import de.paymypart.app.logic.SplitCalculator
import de.paymypart.app.logic.SplitResult
import de.paymypart.app.logic.SumCheck
import de.paymypart.app.scan.ReceiptScanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { START, ITEMS, PEOPLE, ASSIGN, FEES, RESULT }

data class UiState(
    val screen: Screen = Screen.START,
    val persons: List<Person> = emptyList(),
    val receipt: Receipt = Receipt(),
    val scanning: Boolean = false,
    val scanError: String? = null,
    val sumCheck: SumCheck = SumCheck.UNKNOWN,
    val differenceCents: Long = 0,
    /** Ausgewählte Person im Schnellmodus: Antippen einer Position ordnet sie direkt zu. */
    val quickPersonId: Int? = null,
    val payerId: Int? = null,
    /** Zuletzt benutzte Namen für schnelles Hinzufügen. */
    val recentNames: List<String> = emptyList(),
    /** Gespeicherte Rechnungen, neueste zuerst. */
    val bills: List<SavedBill> = emptyList(),
    /** ID der aktuellen Rechnung, sobald sie gespeichert wurde. */
    val billId: Long? = null,
    val createdAt: Long = 0,
    /** Personen, die ihren Anteil schon bezahlt haben. */
    val paid: Set<Int> = emptySet(),
) {
    val result: SplitResult get() = SplitCalculator.calculate(persons, receipt)
    val openItems get() = receipt.items.count { it.shares.isEmpty() && it.priceCents != 0L }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("paymypart", Context.MODE_PRIVATE)
    private val store = BillStore(app)
    private val _state = MutableStateFlow(UiState(recentNames = loadRecent(), bills = store.load()))
    val state: StateFlow<UiState> = _state
    private var nextId = 1L

    fun go(screen: Screen) {
        _state.update { it.copy(screen = screen) }
        if (screen == Screen.RESULT) persist()
    }

    fun back() = _state.update {
        val prev = when (it.screen) {
            Screen.START -> Screen.START
            Screen.ITEMS -> Screen.START
            Screen.PEOPLE -> Screen.ITEMS
            Screen.ASSIGN -> Screen.PEOPLE
            Screen.FEES -> Screen.ASSIGN
            Screen.RESULT -> Screen.FEES
        }
        it.copy(screen = prev)
    }

    fun newBill() = _state.update { UiState(recentNames = it.recentNames, persons = it.persons, bills = it.bills, screen = Screen.START) }

    // ---------- Gespeicherte Rechnungen ----------

    /** Aktuelle Rechnung speichern (neu oder aktualisieren). */
    private fun persist() {
        val s = _state.value
        if (s.receipt.items.isEmpty()) return
        val id = s.billId ?: System.currentTimeMillis()
        val created = if (s.createdAt > 0) s.createdAt else System.currentTimeMillis()
        val bill = SavedBill(id, created, Money.currency, s.persons, s.receipt, s.payerId, s.paid)
        val bills = (listOf(bill) + s.bills.filterNot { it.id == id }).sortedByDescending { it.createdAt }
        _state.update { it.copy(billId = id, createdAt = created, bills = bills) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { store.save(bills) } }
    }

    fun openBill(b: SavedBill) {
        Money.currency = b.currency
        nextId = maxOf(nextId, (b.receipt.items.maxOfOrNull { it.id } ?: 0) + 1)
        _state.update {
            it.copy(screen = Screen.RESULT, persons = b.persons, receipt = b.receipt, payerId = b.payerId, paid = b.paid,
                billId = b.id, createdAt = b.createdAt, quickPersonId = null, sumCheck = recheck(b.receipt), scanError = null)
        }
    }

    fun deleteBill(id: Long) {
        val bills = _state.value.bills.filterNot { it.id == id }
        _state.update { if (it.billId == id) it.copy(bills = bills, billId = null, createdAt = 0) else it.copy(bills = bills) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { store.save(bills) } }
    }

    fun togglePaid(personId: Int) {
        _state.update { it.copy(paid = if (personId in it.paid) it.paid - personId else it.paid + personId) }
        persist()
    }

    // ---------- Scannen ----------

    fun scan(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { it.copy(scanning = true, scanError = null) }
        viewModelScope.launch {
            runCatching { ReceiptParser.parse(ReceiptScanner.read(getApplication(), uris)) }
                .onSuccess { applyParsed(it) }
                .onFailure { e -> _state.update { it.copy(scanning = false, scanError = "Der Bon konnte nicht gelesen werden (${e.message ?: "unbekannter Fehler"}).") } }
        }
    }

    private fun applyParsed(p: ParsedReceipt) {
        if (p.items.isEmpty()) {
            _state.update { it.copy(scanning = false, scanError = "Auf dem Foto wurden keine Positionen gefunden. Bitte näher ran, gerade halten und für gutes Licht sorgen.") }
            return
        }
        Money.currency = p.currency
        val items = p.items.map { Item(nextId++, it.name, it.priceCents, it.quantity, uncertain = it.uncertain, note = it.note) }
        val fees = Fees(
            serviceCents = p.serviceCents,
            servicePercent = p.servicePercent,
            taxCents = p.taxCents,
            taxRatePercent = p.taxes.singleOrNull()?.ratePercent,
            taxIncluded = p.taxIncluded,
            tipCents = p.tipCents,
        )
        _state.update {
            it.copy(
                scanning = false, screen = Screen.ITEMS, billId = null, createdAt = 0, paid = emptySet(), payerId = null,
                receipt = Receipt(p.merchant, items, fees, p.totalCents),
                sumCheck = p.sumCheck, differenceCents = p.differenceCents,
            )
        }
    }

    fun startManual() = _state.update {
        it.copy(screen = Screen.ITEMS, receipt = Receipt(), sumCheck = SumCheck.UNKNOWN, scanError = null,
            billId = null, createdAt = 0, paid = emptySet(), payerId = null)
    }

    fun clearError() = _state.update { it.copy(scanError = null) }

    // ---------- Positionen ----------

    private fun updateItems(f: (List<Item>) -> List<Item>) = _state.update { s ->
        val r = s.receipt.copy(items = f(s.receipt.items))
        s.copy(receipt = r, sumCheck = recheck(r), differenceCents = (r.printedTotalCents ?: 0) - reference(r))
    }

    private fun reference(r: Receipt): Long {
        val f = r.fees
        return r.items.sumOf { it.priceCents } + f.serviceCents + f.tipCents + (if (f.taxIncluded) 0 else f.taxCents)
    }

    private fun recheck(r: Receipt): SumCheck {
        val total = r.printedTotalCents ?: return SumCheck.UNKNOWN
        val items = r.items.sumOf { it.priceCents }
        val f = r.fees
        val tax = if (f.taxIncluded) 0 else f.taxCents
        val ok = listOf(items + f.serviceCents + f.tipCents + tax, items + f.serviceCents + tax, items + tax).any { kotlin.math.abs(it - total) <= 1 }
        return if (ok) SumCheck.OK else SumCheck.MISMATCH
    }

    fun saveItem(id: Long?, name: String, priceCents: Long, quantity: Int) = updateItems { list ->
        if (id == null) list + Item(nextId++, name.ifBlank { "Position" }, priceCents, quantity.coerceAtLeast(1))
        else list.map { if (it.id == id) it.copy(name = name.ifBlank { "Position" }, priceCents = priceCents, quantity = quantity.coerceAtLeast(1), uncertain = false) else it }
    }

    fun deleteItem(id: Long) = updateItems { list -> list.filterNot { it.id == id } }

    /** "3 × Bier 13,50" wird zu drei einzelnen Positionen, die man verschiedenen Personen geben kann. */
    fun splitItem(id: Long) = updateItems { list ->
        list.flatMap { item ->
            if (item.id != id || item.quantity < 2) listOf(item) else {
                val n = item.quantity
                val base = item.priceCents / n
                val rest = item.priceCents - base * n
                (0 until n).map { k -> Item(nextId++, item.name, base + if (k < rest) 1 else 0, 1, item.shares, item.uncertain, item.note) }
            }
        }
    }

    fun setPrintedTotal(cents: Long?) = _state.update { s ->
        val r = s.receipt.copy(printedTotalCents = cents)
        s.copy(receipt = r, sumCheck = recheck(r))
    }

    fun setMerchant(name: String) = _state.update { it.copy(receipt = it.receipt.copy(merchant = name)) }

    // ---------- Personen ----------

    fun addPerson(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        _state.update { s ->
            if (s.persons.any { it.name.equals(n, true) }) return@update s
            val id = (s.persons.maxOfOrNull { it.id } ?: 0) + 1
            val color = (0 until PersonColors.size).firstOrNull { c -> s.persons.none { it.colorIndex == c } } ?: (id % PersonColors.size)
            val recent = (listOf(n) + s.recentNames.filterNot { it.equals(n, true) }).take(12)
            saveRecent(recent)
            s.copy(persons = s.persons + Person(id, n, color), recentNames = recent)
        }
    }

    fun removePerson(id: Int) = _state.update { s ->
        s.copy(
            persons = s.persons.filterNot { it.id == id },
            receipt = s.receipt.copy(items = s.receipt.items.map { it.copy(shares = it.shares - id) }),
            payerId = s.payerId.takeIf { it != id },
            quickPersonId = s.quickPersonId.takeIf { it != id },
        )
    }

    // ---------- Zuweisen ----------

    fun setQuickPerson(id: Int?) = _state.update { it.copy(quickPersonId = if (it.quickPersonId == id) null else id) }

    fun toggleShare(itemId: Long, personId: Int) = updateItems { list ->
        list.map { if (it.id != itemId) it else it.copy(shares = if (personId in it.shares) it.shares - personId else it.shares + (personId to 1)) }
    }

    fun setShares(itemId: Long, shares: Map<Int, Int>) = updateItems { list ->
        list.map { if (it.id == itemId) it.copy(shares = shares.filterValues { w -> w > 0 }) else it }
    }

    fun assignAllOpenTo(ids: Collection<Int>) = updateItems { list ->
        list.map { if (it.shares.isEmpty()) it.copy(shares = ids.associateWith { 1 }) else it }
    }

    // ---------- Gebühren und Ergebnis ----------

    fun setFees(f: (Fees) -> Fees) = _state.update { s ->
        val r = s.receipt.copy(fees = f(s.receipt.fees))
        s.copy(receipt = r, sumCheck = recheck(r))
    }

    fun setPayer(id: Int?) {
        _state.update { it.copy(payerId = id, paid = if (id != null) it.paid - id else it.paid) }
        persist()
    }

    private fun loadRecent() = prefs.getString("namen", "")!!.split("\n").filter { it.isNotBlank() }
    private fun saveRecent(names: List<String>) = prefs.edit().putString("namen", names.joinToString("\n")).apply()
}
