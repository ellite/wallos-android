@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import com.wallosapp.core.Usage
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ListItemShapes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wallosapp.android.R
import com.wallosapp.android.data.BUNDLED_ICONS
import com.wallosapp.android.data.Subscription
import java.io.File

@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
    }
}

/** Where [SubscriptionIcon] finds logo files. */
val LocalLogoFile = staticCompositionLocalOf<(String) -> File> { error("No logo folder") }

/** A subscription's logo, in the version that suits the theme where there are two. */
@Composable
fun SubscriptionIcon(subscription: Subscription, modifier: Modifier = Modifier, size: Dp = 44.dp, alignment: Alignment = Alignment.Center) {
    // "dark" ink is the version for a light page, and the other way round.
    val native = when (subscription.logoTextColor) {
        "dark" -> false
        "light" -> true
        else -> null
    }
    val darkPage = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val variant = subscription.logoVariant?.takeIf { native != null && LocalLogoFile.current(it).isFile }
    if (variant == null) {
        SubscriptionIcon(subscription.name, subscription.logo, modifier, size, alignment)
        return
    }
    val shown = if (darkPage == native) subscription.logo else variant
    SubscriptionIcon(subscription.name, shown, modifier, size, alignment)
}

/** The logo, or the first letter of the name without one. */
@Composable
fun SubscriptionIcon(name: String, logo: String?, modifier: Modifier = Modifier, size: Dp = 44.dp, alignment: Alignment = Alignment.Center) {
    // Either one of the app's files, or a payment icon that comes with it.
    val file: Any? = when {
        logo == null -> null
        logo.startsWith(BUNDLED_ICONS) -> "file:///android_asset/payment_icons/" + logo.removePrefix(BUNDLED_ICONS)
        else -> LocalLogoFile.current(logo).takeIf { it.isFile }
    }
    if (file == null) {
        Monogram(name, modifier.size(size))
        return
    }
    // Straight on the card, as in the web app.
    AsyncImage(file, contentDescription = null, modifier.size(size).padding(2.dp), alignment = alignment, contentScale = ContentScale.Fit)
}

/** A logo given room to be wide, against the left edge as the web app's cards have it. */
@Composable
fun SubscriptionLogo(subscription: Subscription, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    // Without a logo the monogram stays square.
    val frame = if (subscription.logo == null) modifier.size(height) else modifier.width(width).height(height)
    SubscriptionIcon(subscription, frame, height, Alignment.CenterStart)
}

/** The first letter of a name. */
@Composable
fun Monogram(name: String, modifier: Modifier = Modifier.size(44.dp)) {
    Surface(
        shape = RoundedCornerShape(percent = 30),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMediumEmphasized)
        }
    }
}

/** Shapes for one row of a group. */
@Composable
fun segment(index: Int, count: Int): ListItemShapes {
    // Every row is a card of its own, so it keeps its corners whatever it does.
    val shape = MaterialTheme.shapes.large
    return ListItemDefaults.segmentedShapes(index = index, count = count).copy(
        shape = shape, selectedShape = shape, pressedShape = shape, focusedShape = shape, hoveredShape = shape, draggedShape = shape,
    )
}

val CARD_GAP = 8.dp

/** A row of segmented buttons is as tall as a row of a group, not the default 40dp. */
val CHOICE_HEIGHT = 56.dp

/*
 * A dialog's buttons: its action is the primary one, filled red where it destroys
 * something, and the way out the secondary one. Text buttons are for what should
 * stay quiet beside those.
 */
@Composable
fun ConfirmButton(label: Int, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = if (destructive) {
        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
    } else {
        ButtonDefaults.buttonColors()
    }
    Button(onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes(), colors = colors) { Text(stringResource(label)) }
}

@Composable
fun CancelButton(onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.cancel)) }
}

@Composable
fun AddButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        // Flat, as everything else.
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
        content = content,
    )
}

/** A row inside a [Panel]. */
@Composable
fun PanelRow(text: String, icon: Int? = null, overline: String? = null, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon?.let { Icon(painterResource(it), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        Column(Modifier.weight(1f)) {
            overline?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
        if (onClick != null) {
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Cards are a fill on the page, nothing more. */
@Composable
fun filledCard() = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)

/** The top bar is part of the page, also once something has scrolled under it. */
@Composable
fun barColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.background,
    scrolledContainerColor = MaterialTheme.colorScheme.background,
)

/** Rows get a container of their own against the page. */
@Composable
fun segmentColors() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)

/** A plan's monthly allowance and how much of it is gone. */
@Composable
fun UsageBar(usage: Usage) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.usage_this_month, usage.used, usage.total), style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(
            progress = { (usage.used.toFloat() / usage.total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            drawStopIndicator = {},
        )
    }
}
