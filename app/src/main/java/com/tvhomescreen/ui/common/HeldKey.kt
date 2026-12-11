package com.tvhomescreen.ui.common

import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * For menus opened by holding OK: the button is still down when they appear, so ignore it until it
 * has been let go and pressed again. Otherwise letting go picks the first choice.
 */
fun Modifier.ignoreHeldOk(): Modifier = composed {
    val pressedHere = remember { booleanArrayOf(false) }
    onPreviewKeyEvent { e ->
        if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) pressedHere[0] = true
        !pressedHere[0]
    }
}
