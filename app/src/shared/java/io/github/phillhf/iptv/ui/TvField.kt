package io.github.phillhf.iptv.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import io.github.phillhf.iptv.platform.LocalAppContext
import io.github.phillhf.iptv.platform.isKeyRepeat
import io.github.phillhf.iptv.platform.isTv

/**
 * Einzeiliges Textfeld für alle Geräte.
 *
 * Am Fernseher öffnet Android sonst die Tastatur, sobald der Fokus auf dem Feld landet; sie fängt dann alle Pfeiltasten
 * ab und man bleibt beim Durchgehen hängen. Deshalb ist das Feld dort nur anwählbar, bis man OK drückt.
 * [startEditing] gilt für Dialoge, die nur zum Eintippen da sind.
 */
@Composable
fun KlarTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
    startEditing: Boolean = false,
) {
    val context = LocalAppContext.current
    val tv = remember(context) { isTv(context) }
    var editing by remember { mutableStateOf(startEditing) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = if (tv) modifier.remoteEditing(editing) { editing = it } else modifier.leaveWithArrows(),
        readOnly = tv && !editing,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = if (tv) keyboardActions.closing { editing = false } else keyboardActions,
        singleLine = true,
        shape = shape,
        colors = colors,
    )
}

@Composable
private fun Modifier.remoteEditing(editing: Boolean, setEditing: (Boolean) -> Unit): Modifier {
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var onField by remember { mutableStateOf(false) }
    return onFocusChanged {
        if (onField && !it.isFocused) setEditing(false)
        onField = it.isFocused
    }.onPreviewKeyEvent {
        val down = it.type == KeyEventType.KeyDown
        // Solange die Tastatur offen ist, bekommt sie die Pfeile. Kommen sie hier an, will man weiter.
        val direction = when (it.key) {
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            else -> null
        }
        when {
            direction != null -> {
                if (down) manager.moveFocus(direction)
                true
            }
            !onField -> false
            it.key == Key.DirectionCenter || (!editing && (it.key == Key.Enter || it.key == Key.NumPadEnter)) -> {
                // Eine noch gehaltene Taste (etwa von „Fertig“ auf der Tastatur) zählt nicht
                if (down && !isKeyRepeat(it)) {
                    if (editing) keyboard?.show() else setEditing(true)
                }
                true
            }
            else -> false
        }
    }.pointerInput(Unit) {
        // Maus oder Touch am Fernseher: Antippen heißt eintippen
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (waitForUpOrCancellation(PointerEventPass.Initial) != null) setEditing(true)
        }
    }
}

/** Nach „Fertig“ oder „Suchen“ schließt sich die Tastatur immer, auch wenn das Feld eine eigene Aktion hat. */
private fun KeyboardActions.closing(close: () -> Unit): KeyboardActions {
    fun wrap(own: (KeyboardActionScope.() -> Unit)?, action: ImeAction): KeyboardActionScope.() -> Unit = {
        if (own != null) own() else defaultKeyboardAction(action)
        close()
    }
    return KeyboardActions(
        onDone = wrap(onDone, ImeAction.Done),
        onGo = wrap(onGo, ImeAction.Go),
        onNext = wrap(onNext, ImeAction.Next),
        onPrevious = wrap(onPrevious, ImeAction.Previous),
        onSearch = wrap(onSearch, ImeAction.Search),
        onSend = wrap(onSend, ImeAction.Send),
    )
}
