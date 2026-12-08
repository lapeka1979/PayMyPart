package de.paymypart.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Wechselkurse der Europäischen Zentralbank über frankfurter.app (kostenlos, ohne Schlüssel). */
object Rates {
    /** Wert von 1 Einheit [currency] in Euro am Tag [time] (oder dem letzten Handelstag davor). */
    suspend fun eurRate(currency: String, time: Long): Double? = withContext(Dispatchers.IO) {
        if (currency == "EUR") return@withContext 1.0
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))
        val urls = listOf(
            "https://api.frankfurter.dev/v1/$day?base=$currency&symbols=EUR",
            "https://api.frankfurter.app/$day?from=$currency&to=EUR",
        )
        for (u in urls) {
            val rate = runCatching {
                val con = URL(u).openConnection() as HttpURLConnection
                con.connectTimeout = 8000; con.readTimeout = 8000
                con.instanceFollowRedirects = true
                try {
                    if (con.responseCode != 200) null
                    else JSONObject(con.inputStream.bufferedReader().readText()).getJSONObject("rates").getDouble("EUR")
                } finally { con.disconnect() }
            }.getOrNull()
            if (rate != null && rate > 0) return@withContext rate
        }
        null
    }
}
