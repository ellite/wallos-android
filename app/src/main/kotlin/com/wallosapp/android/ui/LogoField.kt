@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wallosapp.android.R
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.core.LogoHit
import com.wallosapp.core.LogoSource
import kotlinx.coroutines.Job

/** The logo beside the name; tapping it offers a picture or a logo search. */
@Composable
fun LogoField(
    viewModel: AppViewModel,
    name: String,
    logo: String?,
    removable: Boolean = true,
    onChange: (String?) -> Unit,
) {
    val focus = LocalFocusManager.current
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.logo)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.large).clickable {
            focus.clearFocus()
            open = true
        }
            .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (logo == null) {
                Icon(painterResource(R.drawable.ic_image), contentDescription = null)
            } else {
                SubscriptionIcon(name, logo, size = 56.dp)
            }
        }
    }
    if (open) LogoSheet(viewModel, name, logo, removable, onChange) { open = false }
}

@Composable
private fun LogoSheet(
    viewModel: AppViewModel,
    name: String,
    logo: String?,
    removable: Boolean,
    onChange: (String?) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val connected = viewModel.settings.collectAsStateWithLifecycle().value?.isConnected == true
    var query by rememberSaveable { mutableStateOf(name) }
    var sources by remember { mutableStateOf<List<LogoSource>>(emptyList()) }
    // A source without an entry is still searching.
    val results = remember { mutableStateMapOf<LogoSource, Result<List<LogoHit>>>() }
    // Pictures that would not load are left out, as on the web.
    val broken = remember { mutableStateMapOf<String, Boolean>() }
    var running by remember { mutableStateOf<Job?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()

    fun use(stored: String?) {
        saving = false
        if (stored == null) {
            failed = true
        } else {
            onChange(stored)
            onClose()
        }
    }
    fun search() {
        val term = query.trim()
        if (term.isEmpty()) return
        keyboard?.hide()
        failed = false
        running?.cancel()
        results.clear()
        broken.clear()
        running = scope.launch {
            val chosen = viewModel.logoSources()
            sources = chosen
            grid.scrollToItem(0)
            // Side by side, each section filling as its answer arrives.
            chosen.forEach { source -> launch { results[source] = viewModel.searchLogos(source, term) } }
        }
    }
    // The system photo picker needs no permission.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            saving = true
            scope.launch { use(viewModel.importLogo(uri)) }
        }
    }

    fun shown(source: LogoSource) = results[source]?.getOrNull()?.filter { it.thumbnail !in broken }
    /** Where a source's heading sits in the grid: after the headings and tiles before it. */
    fun position(source: LogoSource) = sources.takeWhile { it != source }.sumOf { 1 + (shown(it)?.size?.takeIf { n -> n > 0 } ?: 1) }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxHeight(0.92f).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.logo), style = MaterialTheme.typography.titleLargeEmphasized)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.choose_picture)) }
                if (logo != null && removable) {
                    TextButton(onClick = { onChange(null); onClose() }) { Text(stringResource(R.string.remove_logo)) }
                }
            }
            Field(
                query, { query = it }, R.string.search_logos, Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                trailingIcon = {
                    IconButton(onClick = ::search) {
                        Icon(painterResource(R.drawable.ic_search), contentDescription = stringResource(R.string.search_logos))
                    }
                },
            )
            if (failed) Text(stringResource(R.string.logo_failed), color = MaterialTheme.colorScheme.error)
            if (saving) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            }
            if (sources.isEmpty()) {
                Text(
                    stringResource(if (connected) R.string.search_logos_hint_server else R.string.search_logos_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                // The web popup's way of jumping to a source.
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.forEach { source ->
                        FilledTonalButton(
                            onClick = { scope.launch { grid.animateScrollToItem(position(source)) } },
                            shapes = ButtonDefaults.shapes(),
                        ) { Text(source.label) }
                    }
                }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(96.dp),
                Modifier.fillMaxWidth().weight(1f),
                state = grid,
                contentPadding = PaddingValues(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sources.forEach { source ->
                    item(key = source.id, span = { GridItemSpan(maxLineSpan) }) {
                        Text(source.label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmallEmphasized)
                    }
                    val answer = results[source]
                    val found = shown(source)
                    if (found.isNullOrEmpty()) {
                        item(key = "${source.id} state", span = { GridItemSpan(maxLineSpan) }) {
                            when {
                                answer == null -> LoadingIndicator()
                                answer.isFailure -> Text(stringResource(R.string.search_failed), color = MaterialTheme.colorScheme.error)
                                else -> Text(stringResource(R.string.no_results))
                            }
                        }
                    } else {
                        items(found, key = { "${source.id} ${it.thumbnail} ${it.image}" }) { hit ->
                            val title = stringResource(R.string.result_from, found.indexOf(hit) + 1, source.label)
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = Color.White,
                                modifier = Modifier.aspectRatio(4f / 3f).clip(MaterialTheme.shapes.large)
                                    .clickable(enabled = !saving) {
                                        saving = true
                                        failed = false
                                        scope.launch { use(viewModel.downloadLogo(hit)) }
                                    }.semantics { contentDescription = title },
                            ) {
                                AsyncImage(
                                    hit.thumbnail, contentDescription = null, Modifier.padding(10.dp),
                                    contentScale = ContentScale.Fit, onError = { broken[hit.thumbnail] = true },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
