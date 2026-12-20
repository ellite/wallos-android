@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import java.time.LocalDate

/** Asks before an import removes data. */
@Composable
fun ReplaceDialog(title: Int, body: Int, confirm: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = {
            ConfirmButton(confirm, destructive = true, onClick = onConfirm)
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** Backup and restore, through the system's file picker. */
@Composable
fun DataSection(viewModel: AppViewModel, connected: Boolean) {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::export)
    }
    // A picked file waits for a yes: importing removes what is there.
    var picked by rememberSaveable { mutableStateOf<Uri?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked = it }

    picked?.let { uri ->
        ReplaceDialog(
            title = R.string.replace_title,
            body = if (connected) R.string.replace_server_import else R.string.replace_device_import,
            confirm = R.string.replace,
            onConfirm = {
                picked = null
                viewModel.import(uri)
            },
            onDismiss = { picked = null },
        )
    }

    Panel {
        SegmentedListItem(
            onClick = { save.launch("wallos-backup-${LocalDate.now()}.json") },
            shapes = segment(0, 2),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_upload), contentDescription = null) },
            supportingContent = { Text(stringResource(R.string.export_data_hint)) },
        ) { Text(stringResource(R.string.export_data)) }
        SegmentedListItem(
            // Some file apps do not label JSON as JSON.
            onClick = { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
            shapes = segment(1, 2),
            colors = segmentColors(),
            leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
            supportingContent = { Text(stringResource(R.string.import_data_hint)) },
        ) { Text(stringResource(R.string.import_data)) }
    }

    SectionTitle(R.string.export_subscriptions)
    val json = saveList(viewModel, ListFormat.JSON)
    val csv = saveList(viewModel, ListFormat.CSV)
    Panel {
        PanelRow(stringResource(R.string.export_json), R.drawable.ic_upload) { json() }
        PanelRow(stringResource(R.string.export_csv), R.drawable.ic_upload) { csv() }
    }
}

/** Asks where, then writes the list there. */
@Composable
fun saveList(viewModel: AppViewModel, format: ListFormat): () -> Unit {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri ->
        uri?.let { viewModel.exportList(it, format) }
    }
    return { save.launch(format.fileName) }
}

/** What came of an export, an import or a copy to the server. */
@Composable
fun DataNoticeDialog(viewModel: AppViewModel) {
    val notice by viewModel.dataNotice.collectAsStateWithLifecycle()
    notice?.let { current ->
        AlertDialog(
            onDismissRequest = viewModel::dismissNotice,
            text = {
                Text(
                    when (current) {
                        DataNotice.Exported -> stringResource(R.string.export_done)
                        is DataNotice.Imported -> stringResource(R.string.import_done, current.result.added)
                        is DataNotice.Failed -> current.reason ?: stringResource(R.string.data_failed)
                        is DataNotice.Server -> serverProblem(current.error)
                    },
                )
            },
            confirmButton = { ConfirmButton(R.string.ok, onClick = viewModel::dismissNotice) },
        )
    }
}
