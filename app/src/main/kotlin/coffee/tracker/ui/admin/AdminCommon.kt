package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Max content width of an admin page on large screens. */
internal val AdminMaxWidth = 900.dp

/** True when the admin UI is laid out for a narrow (phone) window; provided by [AdminRoot]. */
internal val LocalAdminCompact = compositionLocalOf { false }

/**
 * Standard page of an admin tab: capped at [AdminMaxWidth], full width on phones.
 * [scroll] = false is for pages that contain a LazyColumn (give it Modifier.weight(1f)).
 */
@Composable
internal fun AdminPage(scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val base = Modifier.widthIn(max = AdminMaxWidth).fillMaxWidth()
    Column(
        modifier = if (scroll) base.verticalScroll(rememberScrollState()) else base.fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

// Colour helpers. Primary (#003963) is unreadable as text/icon colour on the dark background, so
// everything that is not a filled primary button uses tertiary (light blue tint) or onSurface.

@Composable
internal fun adminTextButtonColors(): ButtonColors =
    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)

@Composable
internal fun adminOutlinedButtonColors(): ButtonColors =
    ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)

@Composable
internal fun adminTonalButtonColors(): ButtonColors = ButtonDefaults.filledTonalButtonColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor = MaterialTheme.colorScheme.onSurface,
)

@Composable
internal fun adminTextFieldColors(): TextFieldColors {
    val accent = MaterialTheme.colorScheme.tertiary
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        focusedLabelColor = accent,
        cursorColor = accent,
    )
}

@Composable
internal fun adminSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedTrackColor = MaterialTheme.colorScheme.tertiary,
    checkedThumbColor = MaterialTheme.colorScheme.onTertiary,
    checkedBorderColor = MaterialTheme.colorScheme.tertiary,
)

/** Card used for list rows. */
@Composable
internal fun AdminCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        content = content,
    )
}

/** Called on any user activity so [AdminRoot] can restart its idle timer. */
internal val LocalActivityPing = compositionLocalOf<() -> Unit> { {} }

/** Reports every touch (without consuming it) to the idle timer. Works inside dialogs too. */
@Composable
internal fun Modifier.trackTouch(): Modifier {
    val ping = LocalActivityPing.current
    return pointerInput(ping) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                ping()
            }
        }
    }
}

@Composable
internal fun AdminTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val ping = LocalActivityPing.current
    OutlinedTextField(
        value = value,
        onValueChange = { ping(); onValueChange(it) },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        colors = adminTextFieldColors(),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Digits-only PIN field, masked unless the user chooses to reveal it. */
@Composable
internal fun PinField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    length: Int,
    onGenerate: (() -> Unit)? = null,
) {
    var reveal by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminTextField(
                value = value,
                onValueChange = { onValueChange(it.filter(Char::isDigit).take(length)) },
                label = label,
                keyboardType = KeyboardType.NumberPassword,
                visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { reveal = !reveal }, colors = adminTextButtonColors(), modifier = Modifier.height(56.dp)) {
                Text(if (reveal) "Verbergen" else "Anzeigen")
            }
        }
        if (onGenerate != null) {
            // The generated PIN is shown in plain text so the admin can tell it to the user.
            TonalButton("PIN generieren", { reveal = true; onGenerate() })
        }
    }
}

@Composable
internal fun AdminDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    error: String? = null,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.trackTouch().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.height(52.dp)) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, colors = adminTextButtonColors(), modifier = Modifier.height(52.dp)) { Text("Abbrechen") }
        },
    )
}

@Composable
internal fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.height(56.dp)) { Text(text) }
}

@Composable
internal fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, colors = adminTonalButtonColors(),
        modifier = modifier.height(48.dp),
    ) { Text(text, maxLines = 1) }
}

/** Row of dots used by the setup keypad. */
@Composable
internal fun PinDots(filled: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(total) { i ->
            val color = MaterialTheme.colorScheme.secondary
            Spacer(
                Modifier.size(20.dp).let {
                    if (i < filled) it.background(color, CircleShape) else it.border(2.dp, color, CircleShape)
                },
            )
        }
    }
}

