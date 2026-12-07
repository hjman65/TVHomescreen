package com.tvhomescreen.ui.common

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.tvhomescreen.ui.theme.LocalAccent
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.TextTertiary
import com.tvhomescreen.ui.theme.onAccent

/** What sits at the right end of a [MenuRow]. */
sealed interface Trailing {
    data object None : Trailing
    data object Chevron : Trailing
    data class Toggle(val on: Boolean) : Trailing
    data class Radio(val selected: Boolean) : Trailing
    data class Check(val checked: Boolean) : Trailing
    data class Value(val text: String) : Trailing
}

/** A full-width focusable row: the building block for menus and the settings panel. */
@Composable
fun MenuRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: Trailing = Trailing.None,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color.White.copy(alpha = 0.4f),
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f).smoothSize()) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                        color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.65f),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            TrailingContent(trailing)
        }
    }
}

@Composable
private fun TrailingContent(trailing: Trailing) {
    val accent = LocalAccent.current
    val content = androidx.tv.material3.LocalContentColor.current
    when (trailing) {
        Trailing.None -> Unit
        Trailing.Chevron -> Icon(Icons.Default.ChevronRight, null, modifier = Modifier.size(20.dp))
        is Trailing.Value -> AnimatedContent(
            trailing.text,
            transitionSpec = { with(Motion) { valueTransform() }.using(SizeTransform(clip = false)) },
            contentAlignment = Alignment.CenterEnd,
            label = "value",
        ) { text ->
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
                color = content.copy(alpha = 0.7f),
            )
        }
        is Trailing.Toggle -> {
            val on = trailing.on
            val activeTrack = if (accent == Color.White) Color(0xFF34C759) else accent
            val track by animateColorAsState(if (on) activeTrack else content.copy(alpha = 0.25f), Motion.move(), label = "track")
            val knobX by animateDpAsState(if (on) 18.dp else 2.dp, Motion.soft(), label = "knob")
            Box(Modifier.width(42.dp).height(26.dp).clip(CircleShape).background(track)) {
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(knobX.roundToPx(), 2.dp.roundToPx()) }
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
        is Trailing.Radio -> SelectMark(trailing.selected, CircleShape, accent, content)
        is Trailing.Check -> SelectMark(trailing.checked, RoundedCornerShape(6.dp), accent, content)
    }
}

/** The filled circle or box with a tick: the fill eases in and the tick pops. */
@Composable
private fun SelectMark(on: Boolean, shape: androidx.compose.ui.graphics.Shape, accent: Color, content: Color) {
    val fill by animateColorAsState(if (on) accentOrBlue(accent) else content.copy(alpha = 0.2f), Motion.move(), label = "fill")
    Box(Modifier.size(22.dp).clip(shape).background(fill), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            on,
            enter = scaleIn(Motion.soft(), initialScale = 0.3f) + fadeIn(Motion.enter(Motion.Short)),
            exit = scaleOut(Motion.exit(), targetScale = 0.3f) + fadeOut(Motion.exit()),
        ) {
            Icon(Icons.Default.Check, null, tint = accentOrBlue(accent).onAccent(), modifier = Modifier.size(15.dp))
        }
    }
}

private fun accentOrBlue(accent: Color) = if (accent == Color.White) Color(0xFF0A84FF) else accent

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = TextTertiary,
        modifier = modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
fun HintText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

/**
 * Asks for a line of text with a classic Android dialog. On TV this reliably brings up the
 * system keyboard (including voice input and phone-keyboard features some remotes offer).
 */
fun promptText(
    context: Context,
    title: String,
    initial: String = "",
    hint: String = "",
    password: Boolean = false,
    name: Boolean = false,
    number: Boolean = false,
    onResult: (String) -> Unit,
) {
    val input = EditText(context).apply {
        setText(initial)
        this.hint = hint
        setSingleLine()
        inputType = if (number) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        } else if (name) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        } else if (password) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        imeOptions = EditorInfo.IME_ACTION_DONE
        setSelection(text.length)
    }
    val container = FrameLayout(context).apply {
        val pad = (20 * context.resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
    }
    val dialog = AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(title)
        .setView(container)
        .setPositiveButton("OK") { _, _ -> onResult(input.text.toString().trim()) }
        .setNegativeButton("Cancel", null)
        .create()
    input.setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_DONE) {
            onResult(input.text.toString().trim())
            dialog.dismiss()
            true
        } else {
            false
        }
    }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    dialog.show()
    input.requestFocus()
}
