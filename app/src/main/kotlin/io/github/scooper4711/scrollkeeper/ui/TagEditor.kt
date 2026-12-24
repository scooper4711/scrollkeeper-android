package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.DetailsState
import io.github.scooper4711.scrollkeeper.screens.TitleActions

const val TAG_FIELD = "tag-field"

/** The title's tags, to add to and to take away from (`TagEditor`). */
@Composable
internal fun TagEditor(title: DetailsState.Shown, actions: TitleActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                title.tags.forEach { tag -> TagChip(tag) { actions.removeTag(tag, title.id) } }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NewTag(title.id, Modifier.weight(1f)) { actions.addTag(it, title.id) }
            if (title.suggestedTags.isNotEmpty()) {
                UsedTags(title.suggestedTags) { actions.addTag(it, title.id) }
            }
        }
        Note(stringResource(R.string.tags_note))
    }
}

/** A tag; a tap anywhere on it takes it away, so the target is as large as the chip. */
@Composable
private fun TagChip(tag: String, onRemove: () -> Unit) {
    val hint = stringResource(R.string.remove_tag, tag)
    InputChip(
        selected = false,
        onClick = onRemove,
        label = { Text(tag) },
        modifier = Modifier.semantics { onClick(label = hint, action = null) },
        trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
    )
}

@Composable
private fun NewTag(titleID: String, modifier: Modifier, onAdd: (String) -> Unit) {
    var tag by rememberSaveable(titleID) { mutableStateOf("") }
    val add = {
        onAdd(tag)
        tag = ""
    }
    OutlinedTextField(
        value = tag,
        onValueChange = { tag = it },
        modifier = modifier.testTag(TAG_FIELD),
        label = { Text(stringResource(R.string.add_a_tag)) },
        trailingIcon = {
            if (tag.isNotBlank()) {
                IconButton(onClick = add) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_tag_button))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { add() }),
        singleLine = true,
    )
}

@Composable
private fun UsedTags(tags: List<String>, onAdd: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(painterResource(R.drawable.ic_tag), contentDescription = stringResource(R.string.add_used_tag))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for (tag in tags) {
                DropdownMenuItem(
                    text = { Text(tag) },
                    onClick = {
                        isOpen = false
                        onAdd(tag)
                    },
                )
            }
        }
    }
}
