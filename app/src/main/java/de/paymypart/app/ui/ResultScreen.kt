package de.paymypart.app.ui

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.graphics.BitmapFactory
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import de.paymypart.app.logic.PersonResult
import de.paymypart.app.logic.SplitResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultScreen(state: UiState, vm: MainViewModel) {
    val res = state.result
    val context = LocalContext.current
    val payer = state.persons.firstOrNull { it.id == state.payerId }
    var expanded by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var groupDialog by rememberSaveable { mutableStateOf(false) }
    var showPhoto by rememberSaveable { mutableStateOf(false) }
    val debtors = res.persons.filter { it.person.id != state.payerId && it.totalCents > 0 }
    val open = debtors.filter { it.person.id !in state.paid }

    AppScaffold(
        title = "Wer zahlt was?", subtitle = state.receipt.merchant.ifBlank { null }, step = 5, onBack = vm::back,
        trailing = {
            if (state.billId != null) IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Rechnung löschen", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        bottomBar = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Neuer Bon", { vm.newBill() }, Modifier.weight(1f), Icons.Rounded.Receipt)
                PrimaryButton("Teilen", {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText(state, res))
                    context.startActivity(Intent.createChooser(send, "Abrechnung teilen"))
                }, Modifier.weight(1f), icon = Icons.Rounded.Share)
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Gesamt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f))
                        Text(Money.format(res.grandTotalCents), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.height(4.dp))
                        val parts = listOfNotNull(
                            "Positionen ${Money.format(res.itemsCents)}",
                            res.serviceCents.takeIf { it != 0L }?.let { "Service ${Money.format(it)}" },
                            res.taxAddedCents.takeIf { it != 0L }?.let { "Steuer ${Money.format(it)}" },
                            res.tipCents.takeIf { it != 0L }?.let { "Trinkgeld ${Money.format(it)}" },
                            res.discountCents.takeIf { it != 0L }?.let { "Rabatt −${Money.format(it)}" },
                        )
                        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f))
                        if (Money.currency != "EUR" && state.eurRate != null) Text(
                            "≈ ${Money.format((res.grandTotalCents * state.eurRate).toLong(), currency = "EUR")} (Kurs am Tag der Rechnung)",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f))
                    }
                }
            }
            if (res.unassigned.isNotEmpty()) item {
                Banner(Tone.WARN, "${res.unassigned.size} Positionen (${Money.format(res.unassigned.sumOf { it.priceCents })}) sind niemandem zugewiesen und fehlen.", Icons.Rounded.Warning,
                    Modifier.clickable { vm.go(Screen.ASSIGN) })
            }
            item {
                AppCard(border = if (payer == null) MaterialTheme.colorScheme.secondary else null) {
                    Text("Wer hat die Rechnung bezahlt?", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.persons.forEach { p ->
                        val on = p.id == state.payerId
                        Surface(
                            onClick = { vm.setPayer(if (on) null else p.id) }, shape = RoundedCornerShape(14.dp),
                            color = if (on) personColor(p.colorIndex).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(if (on) 2.dp else 1.dp, if (on) personColor(p.colorIndex) else MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(p, 28.dp); Spacer(Modifier.width(8.dp)); Text(p.name, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(state.group ?: "Gruppe wählen", { groupDialog = true }, Modifier.weight(1f), Icons.Rounded.Folder)
                    if (state.photos.isNotEmpty()) SecondaryButton("Bon-Foto", { showPhoto = true }, Modifier.weight(1f), Icons.Rounded.Image)
                }
            }
            item {
                when {
                    payer == null -> Banner(Tone.INFO, "Wähle, wer bezahlt hat. Dann kannst du abhaken, wer schon zurückgezahlt hat.", Icons.Rounded.Info)
                    open.isEmpty() -> Banner(Tone.OK, "Alles beglichen – alle haben ${payer.name} bezahlt.", Icons.Rounded.CheckCircle)
                    else -> Banner(Tone.WARN, "Noch offen: ${open.joinToString { it.person.name }} (${Money.format(open.sumOf { it.totalCents })}).", Icons.Rounded.Schedule)
                }
            }
            item { SectionLabel("Anteile") }
            items(res.persons, key = { it.person.id }) { pr ->
                PersonCard(pr, payerName = payer?.name, isPayer = pr.person.id == payer?.id, open = expanded == pr.person.id,
                    paid = pr.person.id in state.paid, onPaid = { vm.togglePaid(pr.person.id) }) {
                    expanded = if (expanded == pr.person.id) null else pr.person.id
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Text("Summe aller Anteile", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(Money.format(res.persons.sumOf { it.totalCents }), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    if (groupDialog) GroupDialog(state.group, state.groups, { groupDialog = false }) { vm.setGroup(it); groupDialog = false }
    if (showPhoto) PhotoDialog(state.photos.map { vm.photoFile(it) }) { showPhoto = false }
    if (confirmDelete) DeleteDialog({ confirmDelete = false }) { confirmDelete = false; state.billId?.let { vm.deleteBill(it) }; vm.newBill() }
}

@Composable
private fun PersonCard(pr: PersonResult, payerName: String?, isPayer: Boolean, open: Boolean, paid: Boolean, onPaid: () -> Unit, onToggle: () -> Unit) {
    val color = personColor(pr.person.colorIndex)
    Surface(
        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
        border = if (open) BorderStroke(2.dp, color) else null, onClick = onToggle,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(pr.person)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(pr.person.name, style = MaterialTheme.typography.titleMedium)
                    val sub = when {
                        isPayer -> "hat die Rechnung bezahlt"
                        paid && payerName != null -> "hat $payerName bezahlt"
                        payerName != null && pr.totalCents > 0 -> "schuldet $payerName"
                        else -> "${pr.lines.size} Positionen"
                    }
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(Money.format(pr.totalCents), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!isPayer && payerName != null && pr.totalCents > 0) {
                Spacer(Modifier.height(12.dp))
                val c = if (paid) Status.ok else Status.warn
                Surface(onClick = onPaid, shape = RoundedCornerShape(12.dp), color = c.container, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (paid) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = c.content)
                        Spacer(Modifier.width(10.dp))
                        Text(if (paid) "Bezahlt" else "Offen – antippen, wenn bezahlt", style = MaterialTheme.typography.titleSmall, color = c.content)
                    }
                }
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(2.dp))
                    pr.lines.forEach { Line(it.itemName + (it.divisor?.let { d -> " ($d)" } ?: ""), Money.format(it.cents)) }
                    if (pr.serviceCents != 0L) Line("Service", Money.format(pr.serviceCents), MaterialTheme.colorScheme.secondary)
                    if (pr.taxAddedCents != 0L) Line("Steuer", Money.format(pr.taxAddedCents), MaterialTheme.colorScheme.secondary)
                    if (pr.tipCents != 0L) Line("Trinkgeld", Money.format(pr.tipCents), MaterialTheme.colorScheme.secondary)
                    if (pr.discountCents != 0L) Line("Rabatt", "−" + Money.format(pr.discountCents), MaterialTheme.colorScheme.secondary)
                    if (pr.roundingCents != 0L) Line("Rundung", Money.format(pr.roundingCents))
                    if (pr.taxIncludedCents != 0L) Line("davon MwSt.", Money.format(pr.taxIncludedCents))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupDialog(current: String?, groups: List<String>, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(current ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gruppe") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Rechnungen einer Gruppe (z. B. Urlaub, WG) werden gemeinsam abgerechnet.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, placeholder = { Text("z. B. Warschau-Trip") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (groups.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { g -> FilterChip(selected = g == text, onClick = { text = g }, label = { Text(g) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Übernehmen") } },
        dismissButton = { TextButton(onClick = { onSave(null) }) { Text("Keine Gruppe") } },
    )
}

/** Bon-Fotos bildschirmfüllend, verkleinert geladen. */
@Composable
private fun PhotoDialog(files: List<java.io.File>, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 56.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(files) { f ->
                    val bmp = remember(f) {
                        runCatching {
                            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(f.path, o)
                            var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > 2000) s *= 2
                            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
                        }.getOrNull()
                    }
                    if (bmp != null) Image(bmp, contentDescription = "Bon-Foto", modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    else Text("Foto nicht gefunden", color = Color.White, modifier = Modifier.padding(24.dp))
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Schließen", tint = Color.White)
            }
        }
    }
}

@Composable
private fun DeleteDialog(onDismiss: () -> Unit, onDelete: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rechnung löschen?") },
    text = { Text("Die Rechnung wird aus der Liste entfernt.") },
    confirmButton = { TextButton(onClick = onDelete) { Text("Löschen", color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
)

@Composable
private fun Line(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

private fun shareText(state: UiState, res: SplitResult): String = buildString {
    val payer = state.persons.firstOrNull { it.id == state.payerId }
    appendLine("🧾 ${state.receipt.merchant.ifBlank { "Rechnung" }}: ${Money.format(res.grandTotalCents)}")
    appendLine()
    res.persons.forEach { pr ->
        val who = if (payer != null && pr.person.id != payer.id) " → an ${payer.name}" else if (pr.person.id == payer?.id) " (hat bezahlt)" else ""
        val done = if (pr.person.id in state.paid) " ✓ bezahlt" else ""
        appendLine("${pr.person.name}: ${Money.format(pr.totalCents)}$who$done")
        pr.lines.forEach { appendLine("  · ${it.itemName}${it.divisor?.let { d -> " ($d)" } ?: ""} ${Money.format(it.cents)}") }
        if (pr.serviceCents != 0L) appendLine("  · Service ${Money.format(pr.serviceCents)}")
        if (pr.taxAddedCents != 0L) appendLine("  · Steuer ${Money.format(pr.taxAddedCents)}")
        if (pr.tipCents != 0L) appendLine("  · Trinkgeld ${Money.format(pr.tipCents)}")
        if (pr.discountCents != 0L) appendLine("  · Rabatt −${Money.format(pr.discountCents)}")
    }
    appendLine()
    append("Erstellt mit PayMyPart")
}
