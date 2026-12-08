package de.paymypart.app.data

import android.content.Context
import de.paymypart.app.logic.FeeMode
import de.paymypart.app.logic.Fees
import de.paymypart.app.logic.Item
import de.paymypart.app.logic.Person
import de.paymypart.app.logic.Receipt
import de.paymypart.app.logic.SavedBill
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Speichert die Rechnungen als JSON-Datei im App-Speicher. */
class BillStore(context: Context) {
    private val file = File(context.filesDir, "rechnungen.json")

    val photoDir = File(context.filesDir, "bons").apply { mkdirs() }

    fun load(): List<SavedBill> = runCatching { if (file.exists()) fromJson(file.readText()) else emptyList() }.getOrDefault(emptyList())

    @Synchronized
    fun save(bills: List<SavedBill>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(toJson(bills))
        tmp.renameTo(file)
    }

    /** Für Backup: alle Rechnungen als JSON-Text. */
    fun toJson(bills: List<SavedBill>): String {
        val arr = JSONArray()
        bills.forEach { arr.put(json(it)) }
        return arr.toString(1)
    }

    fun fromJson(text: String): List<SavedBill> {
        val arr = JSONArray(text)
        return (0 until arr.length()).mapNotNull { runCatching { bill(arr.getJSONObject(it)) }.getOrNull() }.sortedByDescending { it.createdAt }
    }

    private fun json(b: SavedBill) = JSONObject().apply {
        put("id", b.id); put("createdAt", b.createdAt); put("currency", b.currency)
        put("payerId", b.payerId ?: -1)
        put("paid", JSONArray(b.paid.toList()))
        put("group", b.group ?: ""); put("eurRate", b.eurRate ?: -1.0)
        put("photos", JSONArray(b.photos))
        put("persons", JSONArray().apply { b.persons.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("color", it.colorIndex)) } })
        put("merchant", b.receipt.merchant)
        put("printedTotal", b.receipt.printedTotalCents ?: Long.MIN_VALUE)
        put("items", JSONArray().apply {
            b.receipt.items.forEach { i ->
                put(JSONObject().put("id", i.id).put("name", i.name).put("price", i.priceCents).put("qty", i.quantity)
                    .put("uncertain", i.uncertain).put("note", i.note ?: "")
                    .put("shares", JSONObject().apply { i.shares.forEach { (k, v) -> put(k.toString(), v) } }))
            }
        })
        val f = b.receipt.fees
        put("fees", JSONObject().put("service", f.serviceCents).put("servicePercent", f.servicePercent ?: -1.0).put("serviceMode", f.serviceMode.name)
            .put("serviceAsPercent", f.serviceAsPercent)
            .put("tax", f.taxCents).put("taxRate", f.taxRatePercent ?: -1.0).put("taxIncluded", f.taxIncluded)
            .put("taxAsPercent", f.taxAsPercent)
            .put("tipPercent", f.tipPercent).put("tip", f.tipCents).put("tipMode", f.tipMode.name).put("discount", f.discountCents))
    }

    private fun bill(o: JSONObject): SavedBill {
        val persons = o.getJSONArray("persons").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Person(it.getInt("id"), it.getString("name"), it.getInt("color")) } }
        val items = o.getJSONArray("items").let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { j ->
                val sh = j.getJSONObject("shares")
                Item(j.getLong("id"), j.getString("name"), j.getLong("price"), j.getInt("qty"),
                    sh.keys().asSequence().associate { it.toInt() to sh.getInt(it) }, j.optBoolean("uncertain"), j.optString("note").ifBlank { null })
            }
        }
        val f = o.getJSONObject("fees")
        val fees = Fees(
            serviceCents = f.getLong("service"), servicePercent = f.getDouble("servicePercent").takeIf { it >= 0 },
            serviceMode = FeeMode.valueOf(f.getString("serviceMode")),
            serviceAsPercent = f.optBoolean("serviceAsPercent", false), taxCents = f.getLong("tax"),
            taxRatePercent = f.getDouble("taxRate").takeIf { it >= 0 }, taxIncluded = f.getBoolean("taxIncluded"),
            taxAsPercent = f.optBoolean("taxAsPercent", false),
            tipPercent = f.getDouble("tipPercent"), tipCents = f.getLong("tip"), tipMode = FeeMode.valueOf(f.getString("tipMode")),
            discountCents = f.getLong("discount"),
        )
        val paid = o.getJSONArray("paid").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }
        return SavedBill(
            o.getLong("id"), o.getLong("createdAt"), o.getString("currency"), persons,
            Receipt(o.getString("merchant"), items, fees, o.getLong("printedTotal").takeIf { it != Long.MIN_VALUE }),
            o.getInt("payerId").takeIf { it >= 0 }, paid,
            group = o.optString("group").ifBlank { null },
            eurRate = o.optDouble("eurRate", -1.0).takeIf { it > 0 },
            photos = o.optJSONArray("photos")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
        )
    }
}
