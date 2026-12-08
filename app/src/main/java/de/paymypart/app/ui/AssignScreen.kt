package de.paymypart.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.paymypart.app.logic.Item
import de.paymypart.app.logic.Money
import de.paymypart.app.logic.Person

@Composable
fun AssignScreen(state: UiState, vm: MainViewModel) {
    var sheetFor by remember { mutableStateOf<Long?>(null) }
    val items = state.receipt.items
    val done = items.size - state.openItems
    val quick = state.persons.firstOrNull { it.id == state.quickPersonId }

    AppScaffold(
        title = "Wer hatte was?", subtitle = state.receipt.merchant.ifBlank { "${items.size} Positionen" }, step = 3, onBack = vm::back,
        trailing = { Pill("$done/${items.size}") },
        bottomBar = {
            if (state.openItems > 0) TextButton(onClick = { vm.assignAllOpenTo(state.persons.map { it.id }) }, modifier = Modifier.fillMaxWidth()) {
                Text("${state.openItems} offene Positionen auf alle aufteilen")
            }
            PrimaryButton("Weiter zu Steuern & Gebühren", { vm.go(Screen.FEES) })
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(state.persons, key = { it.id }) { p ->
                        val selected = p.id == state.quickPersonId
                        Column(
                            Modifier.clip(RoundedCornerShape(16.dp)).clickable { vm.setQuickPerson(p.id) }.padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Avatar(p, 48.dp, ring = if (selected) MaterialTheme.colorScheme.onBackground else null)
                            Spacer(Modifier.height(4.dp))
                            Text(p.name, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                if (quick != null) Banner(Tone.INFO, "Schnellmodus: Tippe alle Positionen von ${quick.name} an. Person nochmal antippen zum Beenden.", Icons.Rounded.TouchApp)
                else Banner(Tone.INFO, "Position antippen und Personen wählen – oder oben eine Person wählen und ihre Positionen nacheinander antippen.", Icons.Rounded.TouchApp)
            }
            items(items, key = { it.id }) { item ->
                AssignRow(item, state.persons, quick) {
                    if (quick != null) vm.toggleShare(item.id, quick.id) else sheetFor = item.id
                }
            }
        }
    }

    val item = items.firstOrNull { it.id == sheetFor }
    if (item != null) ShareSheet(item, state.persons, onDismiss = { sheetFor = null }) { vm.setShares(item.id, it); sheetFor = null }
}

@Composable
private fun AssignRow(item: Item, persons: List<Person>, quick: Person?, onClick: () -> Unit) {
    val sharers = persons.filter { (item.shares[it.id] ?: 0) > 0 }
    val open = sharers.isEmpty()
    val highlight = quick != null && quick in sharers
    val border by animateColorAsState(
        when { highlight -> personColor(quick!!.colorIndex); open -> MaterialTheme.colorScheme.outline; else -> MaterialTheme.colorScheme.surface },
        label = "rand",
    )
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(if (open) 1.dp else 2.dp, border)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text((if (item.quantity > 1) "${item.quantity}× " else "") + item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(splitText(item, sharers, persons.size), style = MaterialTheme.typography.bodySmall,
                    color = if (open) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (sharers.isNotEmpty()) { AvatarStack(sharers); Spacer(Modifier.width(8.dp)) }
            Text(Money.format(item.priceCents), style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun splitText(item: Item, sharers: List<Person>, total: Int): String = when {
    sharers.isEmpty() -> "Noch offen"
    sharers.size == 1 -> sharers.single().name
    item.shares.values.toSet().size > 1 -> sharers.joinToString { "${it.name} ${item.shares[it.id]}" } + " Teile"
    else -> (if (sharers.size == total) "Alle" else sharers.joinToString { it.name }) +
        " · ÷ ${sharers.size} = je ${Money.format(item.priceCents / sharers.size)}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareSheet(item: Item, persons: List<Person>, onDismiss: () -> Unit, onSave: (Map<Int, Int>) -> Unit) {
    val weights = remember(item.id) { mutableStateMapOf<Int, Int>().apply { putAll(item.shares) } }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Money.format(item.priceCents), style = MaterialTheme.typography.titleLarge)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Wer teilt sich das?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val all = persons.all { (weights[it.id] ?: 0) > 0 }
                    persons.forEach { p -> if (all) weights.remove(p.id) else weights[p.id] = weights[p.id]?.takeIf { it > 0 } ?: 1 }
                }) { Text(if (persons.all { (weights[it.id] ?: 0) > 0 }) "Keiner" else "Alle") }
            }
            // Personenliste scrollt, damit „Übernehmen“ bei vielen Personen sichtbar bleibt
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            persons.forEach { p ->
                val w = weights[p.id] ?: 0
                val color = personColor(p.colorIndex)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(if (w > 0) color.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { if (w > 0) weights.remove(p.id) else weights[p.id] = 1 }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(p, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (w > 0) {
                        // Gewicht: z. B. 2 Teile, wenn jemand doppelt so viel hatte
                        FilledTonalIconButton(onClick = { if (w > 1) weights[p.id] = w - 1 else weights.remove(p.id) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Weniger")
                        }
                        Text("$w×", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 8.dp))
                        FilledTonalIconButton(onClick = { weights[p.id] = w + 1 }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "Mehr")
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(26.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            }
            val sum = weights.values.filter { it > 0 }.sum()
            if (sum > 0) {
                val n = weights.count { it.value > 0 }
                val text = if (weights.values.filter { it > 0 }.toSet().size == 1) "${Money.format(item.priceCents)} ÷ $n = je ${Money.format(item.priceCents / n)}"
                else "Aufteilung nach Teilen: 1 Teil = ${Money.format(item.priceCents / sum)}"
                Banner(Tone.OK, text, Icons.Rounded.Check)
            }
            PrimaryButton("Übernehmen", { onSave(weights.toMap()) })
        }
    }
}
