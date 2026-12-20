package com.wallosapp.android.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R

class CardAction(val label: String, val icon: Int, val destructive: Boolean = false, val onClick: () -> Unit)

/** Turns the card over to show what can be done with it. */
@Composable
fun FlipCard(
    flipped: Boolean,
    title: String,
    actions: List<CardAction>,
    onClose: () -> Unit,
    front: @Composable () -> Unit,
) {
    val angle = animateFloatAsState(if (flipped) 180f else 0f, tween(350), label = "flip")
    // Past a quarter turn the other face is the one towards the reader.
    val back by remember { derivedStateOf { angle.value > 90f } }
    Box(
        Modifier.graphicsLayer {
            rotationY = angle.value
            cameraDistance = 14 * density
        },
    ) {
        // The front stays in place while hidden: it gives the card its size.
        Box(if (back) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier) { front() }
        if (back) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.matchParentSize().graphicsLayer { rotationY = 180f },
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title, Modifier.weight(1f).padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.close))
                        }
                    }
                    // Two to a row; an odd one out takes a row of its own.
                    actions.chunked(2).forEach { pair ->
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { action ->
                                Surface(
                                    onClick = {
                                        onClose()
                                        action.onClick()
                                    },
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = if (action.destructive) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Icon(painterResource(action.icon), contentDescription = null)
                                        Text(
                                            action.label, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
