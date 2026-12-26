package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.ChoiceMenu
import io.github.scooper4711.scrollkeeper.screens.DetailsState
import io.github.scooper4711.scrollkeeper.screens.TitleActions

/** The type and the game, which can be changed, and what else is known of the title (`FactsGrid`). */
@Composable
internal fun FactsGrid(title: DetailsState.Shown, actions: TitleActions) {
    var isNamingGame by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FactRow(stringResource(R.string.type)) {
            Choices(stringResource(R.string.type), title.type) { actions.chooseType(it, title.id) }
        }
        FactRow(stringResource(R.string.game)) {
            Choices(stringResource(R.string.game), title.game, Modifier.weight(1f, fill = false)) {
                actions.chooseGame(it, title.id)
            }
            IconButton(onClick = { isNamingGame = true }) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.type_a_game))
            }
        }
        for (fact in title.facts) {
            FactRow(fact.label, Modifier.semantics(mergeDescendants = true) {}) { Text(fact.value) }
        }
    }
    if (isNamingGame) {
        GameNameDialog(onDismiss = { isNamingGame = false }) { name -> actions.nameGame(name, title.id) }
    }
}

@Composable
private fun FactRow(
    label: String, modifier: Modifier = Modifier, value: @Composable RowScope.() -> Unit
) {
    val scale = LocalDensity.current.fontScale.coerceIn(1f, WIDEST_LABEL)
    Row(
        modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, Modifier.width(80.dp * scale), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        value()
    }
}

/** A button with what is chosen, which opens every value there is to choose (`ChoiceRow`). */
@Composable
private fun <T> Choices(name: String, menu: ChoiceMenu<T>, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(
            onClick = { isOpen = true }, Modifier.semantics { contentDescription = "$name, ${menu.chosen}" },
            // Large text takes several lines, whose first letters a pill's round ends would cut off.
            shape = MaterialTheme.shapes.small,
        ) {
            Text(menu.chosen, Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for (option in menu.options) {
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        isOpen = false
                        onChoose(option.value)
                    },
                    modifier = Modifier.semantics { selected = option.isChosen },
                    trailingIcon = { if (option.isChosen) Icon(Icons.Default.Check, contentDescription = null) },
                )
            }
        }
    }
}

@Composable
private fun GameNameDialog(onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.game_name_note))
                OutlinedTextField(
                    name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name_of_the_game)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSet(name)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.set)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val WIDEST_LABEL = 1.6f
