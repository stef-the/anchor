package com.stefthe.anchor.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.stefthe.anchor.app.ui.CheckBadge
import com.stefthe.anchor.app.ui.GradientButton
import com.stefthe.anchor.app.ui.ScreenHeader
import com.stefthe.anchor.app.ui.SearchField

@Composable
fun BlockListScreen(
    selection: BlockListSelection,
    onSave: (Set<String>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val rowFill = { on: Boolean -> if (on) scheme.primary.copy(alpha = 0.16f) else scheme.surface.copy(alpha = 0.45f) }
    Column(Modifier.page(scroll = false), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Choose apps to block", "Block list")
        SearchField(query, { query = it }, "Search apps")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(selection.filter(query), key = { it.packageName }) { app ->
                val checked = version >= 0 && selection.isSelected(app.packageName)
                Row(
                    Modifier
                        .heightIn(min = 56.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(rowFill(checked))
                        .border(1.dp, if (checked) scheme.primary.copy(alpha = 0.7f) else scheme.outlineVariant, shape)
                        .toggleable(value = checked, role = Role.Checkbox) {
                            selection.toggle(app.packageName)
                            version++
                        }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CheckBadge(checked)
                    Text(app.label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        GradientButton("Save block list", { onSave(selection.selected) }, Modifier.padding(top = 4.dp))
    }
}
