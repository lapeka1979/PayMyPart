package de.paymypart.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.paymypart.app.logic.FeeMode
import de.paymypart.app.logic.Money
import de.paymypart.app.logic.SumCheck

@Composable
fun FeesScreen(state: UiState, vm: MainViewModel) {
    val f = state.receipt.fees
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val res = state.result

    AppScaffold(
        title = "Steuern & Gebühren", subtitle = "Vom Bon erkannt – wähle, wie verteilt wird", step = 4, onBack = vm::back,
        bottomBar = { PrimaryButton("Abrechnung anzeigen", { vm.go(Screen.RESULT) }) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard {
                val itemsSum = state.receipt.items.sumOf { it.priceCents }
                Header("Servicegebühr" + (f.servicePercent?.let { " ${Money.percent(it)} %" } ?: ""), Money.format(f.serviceFor(itemsSum))) {
                    dialog = if (f.serviceAsPercent) "servicePercent" else "service"
                }
                Segmented(listOf("Betrag", "Prozent"), if (f.serviceAsPercent) 1 else 0) { i ->
                    when {
                        i == 0 -> vm.setFees { it.copy(serviceAsPercent = false) }
                        !f.serviceAsPercent -> dialog = "servicePercent"
                    }
                }
                if (f.serviceAsPercent && f.servicePercent != null)
                    Hint("${Money.percent(f.servicePercent)} % auf die Summe der Positionen (${Money.format(itemsSum)}).")
                Segmented(listOf("Anteilig", "Gleich", "Ignorieren"), FeeMode.entries.indexOf(f.serviceMode)) { i -> vm.setFees { it.copy(serviceMode = FeeMode.entries[i]) } }
                Hint(when (f.serviceMode) {
                    FeeMode.PROPORTIONAL -> "Wer mehr bestellt hat, zahlt auch mehr Service."
                    FeeMode.EQUAL -> "Jede Person zahlt den gleichen Anteil."
                    FeeMode.IGNORE -> "Service wird nicht berechnet."
                })
            }
            AppCard {
                val itemsSum = state.receipt.items.sumOf { it.priceCents }
                val taxBase = itemsSum + f.serviceFor(itemsSum) - f.discountCents
                Header("Mehrwertsteuer" + (f.taxRatePercent?.let { " ${Money.percent(it)} %" } ?: ""), Money.format(f.taxFor(taxBase))) {
                    dialog = if (f.taxAsPercent) "taxPercent" else "tax"
                }
                Segmented(listOf("Betrag", "Prozent"), if (f.taxAsPercent) 1 else 0) { i ->
                    when {
                        i == 0 -> vm.setFees { it.copy(taxAsPercent = false) }
                        !f.taxAsPercent -> dialog = "taxPercent"
                    }
                }
                Segmented(listOf("In Preisen enthalten", "Kommt obendrauf"), if (f.taxIncluded) 0 else 1) { i -> vm.setFees { it.copy(taxIncluded = i == 0) } }
                Hint(when {
                    f.taxAsPercent && f.taxRatePercent != null && f.taxIncluded ->
                        "${Money.percent(f.taxRatePercent)} % stecken schon im Betrag jeder Person und werden dort als „davon MwSt.“ ausgewiesen."
                    f.taxAsPercent && f.taxRatePercent != null ->
                        "${Money.percent(f.taxRatePercent)} % kommen auf den Betrag jeder Person (Positionen + Service) obendrauf."
                    f.taxIncluded -> "Wird bei jeder Person anteilig ausgewiesen."
                    else -> "Wird anteilig auf alle aufgeschlagen (z. B. USA)."
                })
            }
            AppCard {
                Header("Trinkgeld", Money.format(res.tipCents)) { dialog = "tip" }
                val options = listOf(0.0, 5.0, 10.0, 15.0)
                val sel = if (f.tipCents != 0L) 4 else options.indexOf(f.tipPercent).takeIf { it >= 0 } ?: 0
                Segmented(listOf("Keins", "5 %", "10 %", "15 %", "Betrag"), sel) { i ->
                    if (i == 4) dialog = "tip" else vm.setFees { it.copy(tipPercent = options[i], tipCents = 0) }
                }
                Segmented(listOf("Anteilig", "Gleich"), if (f.tipMode == FeeMode.EQUAL) 1 else 0) { i ->
                    vm.setFees { it.copy(tipMode = if (i == 1) FeeMode.EQUAL else FeeMode.PROPORTIONAL) }
                }
            }
            AppCard {
                Header("Rabatt / Gutschein auf alles", if (f.discountCents == 0L) "keiner" else "−" + Money.format(f.discountCents)) { dialog = "discount" }
                Hint("Wird anteilig von allen abgezogen. Rabatte auf einzelne Positionen stehen schon bei der Position.")
            }

            val total = state.receipt.printedTotalCents
            if (total != null) {
                if (state.sumCheck == SumCheck.OK) Banner(Tone.OK, "Abrechnung ${Money.format(res.grandTotalCents)} passt zum Bon (${Money.format(total)}).", Icons.Rounded.CheckCircle)
                else Banner(Tone.WARN, "Abrechnung ${Money.format(res.grandTotalCents)}, Bon ${Money.format(total)}. Bitte Positionen oder Gebühren prüfen.", Icons.Rounded.Warning)
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    when (dialog) {
        "service" -> MoneyDialog("Servicegebühr", f.serviceCents, { dialog = null }) { v -> vm.setFees { it.copy(serviceCents = v ?: 0, servicePercent = null, serviceAsPercent = false) }; dialog = null }
        "servicePercent" -> PercentDialog("Servicegebühr in Prozent", f.servicePercent, { dialog = null }) { p ->
            vm.setFees { it.copy(servicePercent = p, serviceAsPercent = p != null) }; dialog = null
        }
        "tax" -> MoneyDialog("Mehrwertsteuer", f.taxCents, { dialog = null }) { v -> vm.setFees { it.copy(taxCents = v ?: 0, taxAsPercent = false) }; dialog = null }
        "taxPercent" -> PercentDialog("Mehrwertsteuer in Prozent", f.taxRatePercent, { dialog = null },
            "Wird auf den Betrag jeder Person gerechnet (Positionen + Service).") { p ->
            vm.setFees { it.copy(taxRatePercent = p ?: it.taxRatePercent, taxAsPercent = p != null) }; dialog = null
        }
        "tip" -> MoneyDialog("Trinkgeld (Betrag)", f.tipCents, { dialog = null }) { v -> vm.setFees { it.copy(tipCents = v ?: 0, tipPercent = 0.0) }; dialog = null }
        "discount" -> MoneyDialog("Rabatt auf alles", f.discountCents, { dialog = null }) { v -> vm.setFees { it.copy(discountCents = kotlin.math.abs(v ?: 0)) }; dialog = null }
    }
}

@Composable
private fun Header(title: String, value: String, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** Eingabe eines Prozentsatzes, z. B. „10“ oder „12,5“. Leer = kein Prozent. */
@Composable
private fun PercentDialog(
    title: String, value: Double?, onDismiss: () -> Unit,
    info: String = "Wird auf die Summe aller Positionen gerechnet.", onSave: (Double?) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(value?.let { Money.percent(it) } ?: "") }
    val parsed = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, singleLine = true, suffix = { Text("%") }, isError = text.isNotBlank() && parsed == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { if (text.isBlank() || parsed != null) onSave(parsed) }) { Text("Übernehmen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Umschalter wie im Entwurf: graue Leiste, gewählte Option als weiße Fläche. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant, label = "seg")
            Box(
                Modifier.weight(1f).height(42.dp)
                    .then(if (on) Modifier.shadow(2.dp, RoundedCornerShape(10.dp)) else Modifier)
                    .clip(RoundedCornerShape(10.dp)).background(bg)
                    .then(if (on) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)) else Modifier)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 1,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
