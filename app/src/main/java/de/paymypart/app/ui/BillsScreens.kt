package de.paymypart.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.paymypart.app.logic.Money
import de.paymypart.app.logic.SavedBill
import de.paymypart.app.logic.Settlement
import de.paymypart.app.logic.SplitCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Filter: null = alle, "__offen" = nur offene, sonst Gruppenname. */
private const val OPEN = "__offen"

private fun isOpen(b: SavedBill): Boolean {
    if (b.payerId == null) return true
    return SplitCalculator.calculate(b.persons, b.receipt).persons.any { it.person.id != b.payerId && it.totalCents > 0 && it.person.id !in b.paid }
}

@Composable
private fun FilterRow(groups: List<String>, selected: String?, withOpen: Boolean, onSelect: (String?) -> Unit) {
    val options = listOf<Pair<String?, String>>(null to "Alle") + (if (withOpen) listOf(OPEN to "Offen") else emptyList()) + groups.map { it to it }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { (key, label) ->
            FilterChip(selected = selected == key, onClick = { onSelect(key) }, label = { Text(label) }, shape = RoundedCornerShape(12.dp))
        }
    }
}

@Composable
fun BillsScreen(state: UiState, vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by rememberSaveable { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportBackup) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importBackup) }
    val q = query.trim().lowercase()
    val list = state.bills.filter { b ->
        (filter == null || (filter == OPEN && isOpen(b)) || b.group == filter) &&
            (q.isEmpty() || b.receipt.merchant.lowercase().contains(q) || b.group?.lowercase()?.contains(q) == true ||
                b.persons.any { it.name.lowercase().contains(q) } || b.receipt.items.any { it.name.lowercase().contains(q) })
    }
    val months = SimpleDateFormat("MMMM yyyy", Locale.GERMANY)

    AppScaffold(
        title = "Rechnungen", subtitle = "${state.bills.size} gespeichert", onBack = vm::back,
        trailing = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Menü") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Backup speichern") }, onClick = {
                        menu = false; export.launch("PayMyPart-Backup-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.json")
                    })
                    DropdownMenuItem(text = { Text("Backup laden") }, onClick = { menu = false; importer.launch(arrayOf("application/json", "*/*")) })
                }
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(query, { query = it }, placeholder = { Text("Suche: Geschäft, Person, Gruppe, Position") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            }
            item { FilterRow(state.groups, filter, true) { filter = it } }
            if (list.isEmpty()) item { Banner(Tone.INFO, "Keine Rechnungen gefunden.", Icons.Rounded.Info) }
            var lastMonth = ""
            list.forEach { b ->
                val m = months.format(Date(b.createdAt))
                if (m != lastMonth) { lastMonth = m; item(key = "m$m") { SectionLabel(m) } }
                item(key = b.id) { BillRow(b) { vm.openBill(b) } }
            }
        }
    }
    state.message?.let { msg ->
        AlertDialog(onDismissRequest = vm::clearMessage, text = { Text(msg) }, confirmButton = { TextButton(onClick = vm::clearMessage) { Text("OK") } })
    }
}

@Composable
fun BalanceScreen(state: UiState, vm: MainViewModel) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val bills = state.bills.filter { filter == null || it.group == filter }
    val bal = Settlement.balances(bills)
    val eur = { c: Long -> Money.format(c, currency = "EUR") }
    val bar: (@Composable ColumnScope.() -> Unit)? =
        if (bal.transfers.isEmpty()) null else { { PrimaryButton("Alles als beglichen markieren", { confirm = true }, icon = Icons.Rounded.CheckCircle) } }

    AppScaffold(
        title = "Salden", subtitle = if (filter == null) "Alle Rechnungen" else "Gruppe $filter", onBack = vm::back,
        bottomBar = bar,
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.groups.isNotEmpty()) item { FilterRow(state.groups, filter, false) { filter = it } }
            if (bal.transfers.isEmpty()) item { Banner(Tone.OK, "Alles beglichen – niemand schuldet jemandem etwas.", Icons.Rounded.CheckCircle) }
            else {
                item { SectionLabel("So wird alles ausgeglichen") }
                items(bal.transfers) { t ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NameDot(t.from); Spacer(Modifier.width(8.dp))
                            Text(t.from, style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
                            NameDot(t.to); Spacer(Modifier.width(8.dp))
                            Text(t.to, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(eur(t.cents), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                item { SectionLabel("Stand je Person") }
                items(bal.net.entries.sortedByDescending { it.value }.toList()) { (name, cents) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        NameDot(name); Spacer(Modifier.width(10.dp))
                        Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        val c = if (cents > 0) Status.ok else Status.warn
                        Pill(if (cents > 0) "bekommt ${eur(cents)}" else "zahlt ${eur(-cents)}", c.container, c.content)
                    }
                }
            }
            if (bal.missingRate > 0) item {
                Banner(Tone.WARN, "${bal.missingRate} Rechnung(en) in fremder Währung ohne Wechselkurs sind nicht enthalten. Der Kurs wird geladen, sobald Internet da ist.", Icons.Rounded.Info)
            }
            if (bal.transfers.isNotEmpty()) item {
                Text("Alle Beträge in Euro, umgerechnet zum Kurs am Tag der jeweiligen Rechnung.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Alles beglichen?") },
        text = { Text("Alle offenen Anteile ${if (filter == null) "aller Rechnungen" else "der Gruppe $filter"} werden als bezahlt markiert.") },
        confirmButton = { TextButton(onClick = { vm.settle(bal.debts.map { it.billId }.toSet()); confirm = false }) { Text("Beglichen") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } },
    )
}

/** Farbiger Kreis für einen Namen (gleiche Farbe für gleichen Namen). */
@Composable
private fun NameDot(name: String) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(personColor(name.lowercase().hashCode())), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}
