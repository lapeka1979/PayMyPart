package de.paymypart.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeopleScreen(state: UiState, vm: MainViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    fun add() { vm.addPerson(name); name = "" }
    val suggestions = state.recentNames.filter { n -> state.persons.none { it.name.equals(n, true) } }

    AppScaffold(
        title = "Wer ist dabei?", subtitle = "${state.persons.size} Personen", step = 2, onBack = vm::back,
        bottomBar = { PrimaryButton("Weiter zum Zuweisen", { vm.go(Screen.ASSIGN) }, enabled = state.persons.isNotEmpty()) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    name, { name = it }, placeholder = { Text("Name eingeben") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }), modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                FilledIconButton(onClick = { add() }, enabled = name.isNotBlank(), modifier = Modifier.size(56.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = "Hinzufügen")
                }
            }
            if (suggestions.isNotEmpty()) {
                SectionLabel("Zuletzt dabei")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { n ->
                        AssistChip(onClick = { vm.addPerson(n) }, label = { Text(n) }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                            shape = RoundedCornerShape(12.dp), colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface))
                    }
                }
            }
            if (state.persons.isEmpty()) {
                Banner(Tone.INFO, "Füge alle hinzu, die mitbezahlen – auch dich selbst.", Icons.Rounded.Groups)
            } else {
                SectionLabel("Am Tisch")
                state.persons.forEach { p ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(p)
                            Spacer(Modifier.width(14.dp))
                            Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.removePerson(p.id) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "${p.name} entfernen", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth())
        }
    }
}
