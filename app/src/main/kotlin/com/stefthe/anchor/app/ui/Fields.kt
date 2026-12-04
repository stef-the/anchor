package com.stefthe.anchor.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun anchorFieldColors(accent: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary) =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedLabelColor = accent,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        cursorColor = accent,
        focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.4f),
        unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.3f),
    )

/** Search box styled for the block list. */
@Composable
internal fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(label) },
    singleLine = true,
    shape = MaterialTheme.shapes.large,
    colors = anchorFieldColors(),
    modifier = Modifier.fillMaxWidth(),
)

private const val MIN_DOTS = 6
private const val MAX_DOTS = 16

/** PIN entry: masked amber field plus dot indicators that show only how many digits are typed. */
@Composable
internal fun PinEntry(
    label: String,
    value: String,
    onChange: (String) -> Unit,
) {
    val amber = MaterialTheme.colorScheme.tertiary
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = MaterialTheme.shapes.large,
            colors = anchorFieldColors(amber),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(maxOf(MIN_DOTS, value.length.coerceAtMost(MAX_DOTS))) { i ->
                val on = i < value.length
                Box(
                    Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(if (on) amber else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
    }
}
