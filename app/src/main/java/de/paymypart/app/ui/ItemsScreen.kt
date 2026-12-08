package de.paymypart.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.paymypart.app.logic.Item
import de.paymypart.app.logic.Money
import de.paymypart.app.logic.SumCheck

@Composable
fun ItemsScreen(state: UiState, vm: MainViewModel) {
    var editing by remember { mutableStateOf<Item?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editTotal by rememberSaveable { mutableStateOf(false) }
    val r = state.receipt
    val sum = r.items.sumOf { it.priceCents }
    val uncertain = r.items.count { it.uncertain }

    AppScaffold(
        title = r.merchant.ifBlank { "Positionen prüfen" },
        subtitle = "${r.items.size} Positionen · ${Money.format(sum)}",
        step = 1, onBack = vm::back,
        bottomBar = { PrimaryButton("Weiter zu den Personen", { vm.go(Screen.PEOPLE) }, enabled = r.items.isNotEmpty()) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                val total = r.printedTotalCents
                when {
                    r.items.isEmpty() -> Banner(Tone.INFO, "Füge die Positionen vom Bon hinzu.", Icons.Rounded.Info)
                    state.sumCheck == SumCheck.OK -> Banner(Tone.OK, "Summe geprüft: stimmt mit dem Bon überein (${Money.format(total ?: sum)}).", Icons.Rounded.CheckCircle)
                    state.sumCheck == SumCheck.CORRECTED -> Banner(Tone.WARN, "Eine unleserliche Ziffer wurde anhand der Summe korrigiert. Bitte kurz prüfen.", Icons.Rounded.AutoFixHigh)
                    state.sumCheck == SumCheck.MISMATCH -> Banner(Tone.BAD, "Positionen ergeben nicht die Bonsumme ${Money.format(total ?: 0)}. Bitte gelb markierte Zeilen prüfen.", Icons.Rounded.Warning)
                    else -> Banner(Tone.INFO, "Keine Summe erkannt. Tippe hier, um die Bonsumme zur Kontrolle einzugeben.", Icons.Rounded.Info,
                        Modifier.clickable { editTotal = true })
                }
            }
            if (uncertain > 0) item { Pill("$uncertain unsicher – antippen zum Prüfen", Status.warn.container, Status.warn.content) }
            items(r.items, key = { it.id }) { item -> ItemRow(item) { editing = item } }
            item {
                Spacer(Modifier.padding(2.dp))
                SecondaryButton("Position hinzufügen", { adding = true }, Modifier.fillMaxWidth(), Icons.Rounded.Add)
            }
            item {
                AppCard {
                    TotalLine("Summe Positionen", Money.format(sum))
                    r.fees.serviceFor(sum).takeIf { it != 0L }?.let { TotalLine("Service", Money.format(it)) }
                    r.fees.taxFor(sum + r.fees.serviceFor(sum) - r.fees.discountCents).takeIf { it != 0L }?.let {
                        TotalLine(if (r.fees.taxIncluded) "MwSt. (enthalten)" else "MwSt. (obendrauf)", Money.format(it))
                    }
                    if (r.fees.tipCents != 0L) TotalLine("Trinkgeld", Money.format(r.fees.tipCents))
                    Row(Modifier.fillMaxWidth().clickable { editTotal = true }, verticalAlignment = Alignment.CenterVertically) {
                        Text("Summe laut Bon", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(r.printedTotalCents?.let { Money.format(it) } ?: "eingeben", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    editing?.let { item ->
        ItemDialog(item, onDismiss = { editing = null },
            onSave = { n, p, q -> vm.saveItem(item.id, n, p, q); editing = null },
            onDelete = { vm.deleteItem(item.id); editing = null },
            onSplit = { vm.splitItem(item.id); editing = null })
    }
    if (adding) ItemDialog(null, onDismiss = { adding = false }, onSave = { n, p, q -> vm.saveItem(null, n, p, q); adding = false })
    if (editTotal) MoneyDialog("Summe laut Bon", r.printedTotalCents, onDismiss = { editTotal = false }) { vm.setPrintedTotal(it); editTotal = false }
}

@Composable
private fun TotalLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ItemRow(item: Item, onClick: () -> Unit) {
    val warn = Status.warn
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (item.uncertain) warn.container else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.quantity > 1) {
            Text("${item.quantity}×", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.note != null) Text(item.note, style = MaterialTheme.typography.bodySmall,
                color = if (item.uncertain) warn.content else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Text(Money.format(item.priceCents), style = MaterialTheme.typography.titleMedium,
            color = if (item.uncertain) warn.content else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun ItemDialog(
    item: Item?,
    onDismiss: () -> Unit,
    onSave: (String, Long, Int) -> Unit,
    onDelete: (() -> Unit)? = null,
    onSplit: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(item?.name ?: "") }
    var price by rememberSaveable { mutableStateOf(item?.let { Money.format(it.priceCents, false) } ?: "") }
    var qty by rememberSaveable { mutableStateOf((item?.quantity ?: 1).toString()) }
    val cents = Money.parse(price)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Neue Position" else "Position bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Bezeichnung") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(qty, { qty = it.filter(Char::isDigit).take(3) }, label = { Text("Menge") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(0.4f))
                    OutlinedTextField(price, { price = it }, label = { Text("Preis gesamt") }, singleLine = true, suffix = { Text("€") },
                        isError = price.isNotBlank() && cents == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(0.6f))
                }
                if (item?.note != null) Text(item.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (onSplit != null && (qty.toIntOrNull() ?: 1) > 1) TextButton(onClick = onSplit) { Text("In ${qty} einzelne Positionen aufteilen") }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Position löschen", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = cents != null, onClick = { onSave(name.trim(), cents ?: 0, qty.toIntOrNull() ?: 1) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun MoneyDialog(title: String, value: Long?, onDismiss: () -> Unit, onSave: (Long?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value?.let { Money.format(it, false) } ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it }, singleLine = true, suffix = { Text("€") }, isError = text.isNotBlank() && Money.parse(text) == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onSave(Money.parse(text)) }) { Text("Übernehmen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
