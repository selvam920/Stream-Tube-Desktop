package com.streamtube.app.ui

import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** True on Android TV / Google TV and other leanback devices: remote control, no touch. */
val LocalIsTv = staticCompositionLocalOf { false }

fun Context.isTelevision(): Boolean {
    val ui = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/**
 * Android TV lays apps out on a 960 x 540 dp screen whatever the panel's resolution. Boxes
 * report all sorts of densities (160, 213, 240, 320...), which made the UI tiny on some and huge
 * on others, so on TV the density is set from the screen width to give that standard size.
 * Also gives focused items a clear outline, since a remote has nothing else to show where it is.
 */
@Composable
fun TvFrame(isTv: Boolean, content: @Composable () -> Unit) {
    if (!isTv) {
        CompositionLocalProvider(LocalIsTv provides false, content = content)
        return
    }
    val base = LocalDensity.current
    val outline = MaterialTheme.colorScheme.onSurface
    val indication = remember(outline) { TvFocusIndication(outline) }
    // Buttons and chips draw Material ripples: tint their focus in the accent colour, which shows
    // on light (selected) and dark items alike.
    val accent = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val longSide = maxOf(constraints.maxWidth, constraints.maxHeight).takeIf { it in 1 until Int.MAX_VALUE }
        val density = if (longSide != null) Density(longSide / TV_WIDTH_DP, base.fontScale) else base
        CompositionLocalProvider(
            LocalIsTv provides true,
            LocalDensity provides density,
            LocalIndication provides indication,
            LocalRippleConfiguration provides RippleConfiguration(color = accent, rippleAlpha = TvRippleAlpha),
            content = content,
        )
    }
}

/** Width of the standard Android TV screen, in dp. */
const val TV_WIDTH_DP = 960f

// Material ripples show focus as a faint 10% layer: far too weak across a room.
private val TvRippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.45f, hoveredAlpha = 0.08f, pressedAlpha = 0.3f)

/** Grid columns: the user's fixed count, else as many as fit (smaller cards on TV, as on YouTube's TV app). */
@Composable
fun autoGridCells(fixed: Int): GridCells = when {
    fixed <= 0 -> GridCells.Adaptive(if (LocalIsTv.current) 260.dp else 340.dp)
    LocalIsTv.current -> GridCells.Fixed(fixed)
    // Off TV a fixed count never squeezes a card under ~300dp: a 3-4 column setting is 1 column on a phone.
    else -> FixedAtLeast(fixed, 300.dp)
}

/** [fixed] columns, fewer when the width can't give each one [minSize]. */
private class FixedAtLeast(private val fixed: Int, private val minSize: androidx.compose.ui.unit.Dp) : GridCells {
    override fun androidx.compose.ui.unit.Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val fit = ((availableSize + spacing) / (minSize.roundToPx() + spacing)).coerceAtLeast(1)
        val count = fixed.coerceAtMost(fit)
        val total = availableSize - spacing * (count - 1)
        val base = total / count
        val extra = total % count
        return List(count) { base + if (it < extra) 1 else 0 }
    }
    override fun equals(other: Any?) = other is FixedAtLeast && other.fixed == fixed && other.minSize == minSize
    override fun hashCode() = fixed * 31 + minSize.hashCode()
}

/**
 * TV: a white ring round a focused button and a light tint instead of the accent layer, which drew
 * over the label and made it hard to read. Does nothing off TV.
 */
@Composable
fun Modifier.tvFocusRing(shape: androidx.compose.ui.graphics.Shape): Modifier {
    if (!LocalIsTv.current) return this
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val ring = MaterialTheme.colorScheme.onSurface
    return this.onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(3.dp, ring, shape) else Modifier)
}

/** TV: button focus as a light layer in the text colour, for pages that ring their buttons. */
@Composable
fun TvPlainFocus(content: @Composable () -> Unit) {
    if (!LocalIsTv.current) { content(); return }
    CompositionLocalProvider(
        LocalRippleConfiguration provides RippleConfiguration(color = MaterialTheme.colorScheme.onSurface, rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.14f, hoveredAlpha = 0.08f, pressedAlpha = 0.24f)),
        content = content,
    )
}

/** The remote's select / OK key (and Enter on a keyboard or game pad). */
fun KeyEvent.isSelect(): Boolean = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter || key == Key.ButtonA

private class TvFocusIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color)
    override fun equals(other: Any?) = other is TvFocusIndication && other.color == color
    override fun hashCode() = color.hashCode()

    private class Node(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
        private var focused = false
        private var pressed = false

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect { i ->
                    when (i) {
                        is FocusInteraction.Focus -> focused = true
                        is FocusInteraction.Unfocus -> focused = false
                        is PressInteraction.Press -> pressed = true
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                    }
                    invalidateDraw()
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (pressed) drawRect(color.copy(alpha = 0.16f))
            if (focused) {
                drawRect(color.copy(alpha = 0.10f))
                val w = 3.dp.toPx()
                val r = 8.dp.toPx()
                drawRoundRect(
                    color, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
                    cornerRadius = CornerRadius(r, r), style = Stroke(w),
                )
            }
        }
    }
}
