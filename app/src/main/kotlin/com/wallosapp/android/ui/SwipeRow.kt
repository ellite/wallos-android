package com.wallosapp.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop

private enum class Swipe { CLOSED, OPEN }

class SwipeAction(val label: String, val icon: Int, val container: Color, val content: Color, val onClick: () -> Unit)

private val ACTION_WIDTH = 60.dp

/** How far the buttons reach under the row, to show behind its rounded corners. */
private val TUCK = 16.dp

/**
 * Swiping towards the start slides the row off the buttons lying under it, as in
 * the web app. [shape] is the row's own outline.
 */
@Composable
fun SwipeRow(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    actions: List<SwipeAction>,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val width = with(density) { (ACTION_WIDTH * actions.size).toPx() }
    // Anchored, so that however a drag ends the row comes to rest open or closed.
    val state = remember { AnchoredDraggableState(Swipe.CLOSED) }
    // Runs before the effects below, which need the anchors.
    SideEffect {
        state.updateAnchors(
            DraggableAnchors {
                Swipe.CLOSED at 0f
                Swipe.OPEN at -width
            },
        )
    }
    LaunchedEffect(open, width) { state.animateTo(if (open) Swipe.OPEN else Swipe.CLOSED) }
    val report by rememberUpdatedState(onOpenChange)
    LaunchedEffect(state) {
        snapshotFlow { state.settledValue }.drop(1).collect { report(it == Swipe.OPEN) }
    }
    fun offset() = state.offset.takeUnless(Float::isNaN) ?: 0f
    val shown by remember { derivedStateOf { offset() < 0f } }

    Box(
        modifier.semantics {
            // The same actions without swiping, for screen readers.
            customActions = actions.map { CustomAccessibilityAction(it.label) { it.onClick(); true } }
        },
    ) {
        if (shown) {
            val revealed = with(density) { (-offset()).toDp() }
            // The row's footprint, so the far end of the buttons follows its corners.
            Box(Modifier.matchParentSize().clip(shape), Alignment.CenterEnd) {
                // No wider than what is uncovered, and the buttons themselves stay put.
                Box(Modifier.width(revealed + TUCK).fillMaxHeight().clipToBounds()) {
                    Row(
                        Modifier.fillMaxHeight().wrapContentWidth(Alignment.End, unbounded = true)
                            .requiredWidth(ACTION_WIDTH * actions.size + TUCK),
                    ) {
                        actions.forEachIndexed { index, action ->
                            val tuck = if (index == 0) TUCK else 0.dp
                            Surface(
                                onClick = {
                                    onOpenChange(false)
                                    action.onClick()
                                },
                                color = action.container,
                                contentColor = action.content,
                                modifier = Modifier.width(ACTION_WIDTH + tuck).fillMaxHeight(),
                            ) {
                                Column(
                                    Modifier.padding(start = tuck),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(painterResource(action.icon), contentDescription = null)
                                    Text(action.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset().roundToInt(), 0) }
                .anchoredDraggable(
                    state,
                    reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
                    orientation = Orientation.Horizontal,
                    flingBehavior = AnchoredDraggableDefaults.flingBehavior(state, positionalThreshold = { it / 2 }),
                )
                // Solid while swiped, or a faded row would let the buttons show through.
                .then(if (shown) Modifier.background(MaterialTheme.colorScheme.background, shape) else Modifier),
        ) { content() }
    }
}
