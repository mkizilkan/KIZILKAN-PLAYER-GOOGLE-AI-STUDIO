package com.example.ui.tv

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalKizilkanPalette
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface RemoteKeyAction {
    data object ChannelUp : RemoteKeyAction
    data object ChannelDown : RemoteKeyAction
    data class Digit(val digit: Int) : RemoteKeyAction
    data object LongBack : RemoteKeyAction
    data object LastChannel : RemoteKeyAction
    data object Guide : RemoteKeyAction
    data object Info : RemoteKeyAction
    data object PlayPause : RemoteKeyAction
    data object FastForward : RemoteKeyAction
    data object Rewind : RemoteKeyAction
    data object ColorRed : RemoteKeyAction
    data object ColorGreen : RemoteKeyAction
    data object ColorYellow : RemoteKeyAction
    data object ColorBlue : RemoteKeyAction
    data object Menu : RemoteKeyAction
}

/**
 * Centralized hardware remote key dispatcher wired directly to MainActivity.dispatchKeyEvent.
 * Respects text-input focus (digits 0-9 are NOT stolen when user is typing in TextField/PIN!)
 * and detects 700ms Long-Press Back for instant return to channel list from player.
 */
object RemoteKeyDispatcher {
    private val _actions = MutableSharedFlow<RemoteKeyAction>(extraBufferCapacity = 16)
    val actions: SharedFlow<RemoteKeyAction> = _actions.asSharedFlow()

    @Volatile var isTextInputFocused: Boolean = false
    @Volatile var isPlayerOpen: Boolean = false

    private var backDownAtMs: Long = 0L
    private var longBackFired: Boolean = false

    fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode

        // 700ms Long-Press Back detection
        if (code == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0) {
                    backDownAtMs = System.currentTimeMillis()
                    longBackFired = false
                } else if (!longBackFired && isPlayerOpen && System.currentTimeMillis() - backDownAtMs >= 700L) {
                    longBackFired = true
                    _actions.tryEmit(RemoteKeyAction.LongBack)
                    return true
                }
                return false
            } else if (event.action == KeyEvent.ACTION_UP) {
                if (longBackFired) {
                    longBackFired = false
                    return true // consume UP so short back does not double-fire
                }
                return false
            }
        }

        if (event.action != KeyEvent.ACTION_DOWN) return false

        // Do not hijack digits while typing in a form or PIN dialog
        if (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
            if (isTextInputFocused) return false
            _actions.tryEmit(RemoteKeyAction.Digit(code - KeyEvent.KEYCODE_0))
            return true
        }

        val action: RemoteKeyAction? = when (code) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> RemoteKeyAction.ChannelUp
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> RemoteKeyAction.ChannelDown
            KeyEvent.KEYCODE_LAST_CHANNEL -> RemoteKeyAction.LastChannel
            KeyEvent.KEYCODE_GUIDE -> RemoteKeyAction.Guide
            KeyEvent.KEYCODE_INFO -> RemoteKeyAction.Info
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> RemoteKeyAction.PlayPause
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> RemoteKeyAction.FastForward
            KeyEvent.KEYCODE_MEDIA_REWIND -> RemoteKeyAction.Rewind
            KeyEvent.KEYCODE_PROG_RED -> RemoteKeyAction.ColorRed
            KeyEvent.KEYCODE_PROG_GREEN -> RemoteKeyAction.ColorGreen
            KeyEvent.KEYCODE_PROG_YELLOW -> RemoteKeyAction.ColorYellow
            KeyEvent.KEYCODE_PROG_BLUE -> RemoteKeyAction.ColorBlue
            KeyEvent.KEYCODE_MENU -> RemoteKeyAction.Menu
            else -> null
        }
        return if (action != null) {
            _actions.tryEmit(action)
            true
        } else {
            false
        }
    }
}

/**
 * High-visibility ELITE-style TV Box focus modifier:
 * 1) Crisp 4dp accent/white border ring + 18dp focusRing glow shadow
 * 2) Soft brand glow fill
 * 3) Spring scale (1.06f default; pass 1.0f for tight list rows to avoid clipping)
 * Uses a single clickable/combinedClickable focus target (no duplicate trailing focusable).
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvFocusSurface(
    selected: Boolean = false,
    scaleOnFocus: Float = 1.06f,
    shape: Shape = RoundedCornerShape(12.dp),
    baseBackground: Color = Color.Transparent,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val palette = LocalKizilkanPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) scaleOnFocus else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "tvFocusScale"
    )
    val bgColor = when {
        isFocused -> palette.focusFill
        selected -> palette.primarySoft.copy(alpha = 0.45f)
        else -> baseBackground
    }
    val borderColor = when {
        isFocused -> palette.focusRing
        selected -> palette.primary.copy(alpha = 0.65f)
        else -> Color.Transparent
    }
    val borderWidth = if (isFocused) 4.dp else if (selected) 1.dp else 0.dp

    this
        .scale(scale)
        .then(
            if (isFocused) {
                Modifier.shadow(
                    elevation = 18.dp,
                    shape = shape,
                    ambientColor = palette.focusRing,
                    spotColor = palette.focusRing
                )
            } else {
                Modifier
            }
        )
        .clip(shape)
        .background(bgColor, shape)
        .then(if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor, shape) else Modifier)
        .onFocusChanged { state ->
            if (state.isFocused) onFocused?.invoke()
        }
        .then(
            if (onLongClick != null) {
                Modifier.combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick
                )
            } else {
                Modifier.clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            }
        )
}
