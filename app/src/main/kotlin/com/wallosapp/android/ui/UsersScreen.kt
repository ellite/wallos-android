@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.core.ServerUser
import com.wallosapp.core.addUser
import com.wallosapp.core.deleteUser
import com.wallosapp.core.users

/** The administrator's list of accounts. */
@Composable
fun UsersScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ServerUser?>(null) }

    ServerPage(viewModel, stringResource(R.string.users), onBack, load = { it.users() }) { users, calls ->
        Group {
            users.forEachIndexed { index, user ->
                // The first account is the administrator and stays.
                val removable = user.id != 1
                SegmentedListItem(
                    shapes = segment(index, users.size),
                    colors = segmentColors(),
                    supportingContent = { Text(user.email) },
                    trailingContent = {
                        if (removable) {
                            TextButton(
                                onClick = { removing = user },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) { Text(stringResource(R.string.delete)) }
                        } else {
                            Text(stringResource(R.string.administrator))
                        }
                    },
                ) { Text(user.username) }
            }
        }
        FilledTonalButton(onClick = { adding = true }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.add_user))
        }

        val saved = stringResource(R.string.saved)
        if (adding) {
            AddUserDialog({ adding = false }) { name, email, password, own ->
                adding = false
                calls.run({ it.addUser(name, email, password, own) }, saved)
            }
        }
        removing?.let { user ->
            var own by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { removing = null },
                title = { Text(stringResource(R.string.delete_user_title, user.username)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.delete_user_body))
                        SecretField(own, { own = it }, R.string.your_password, Modifier.fillMaxWidth(), container = MaterialTheme.colorScheme.surfaceContainerHighest)
                    }
                },
                confirmButton = {
                    ConfirmButton(R.string.delete, enabled = own.isNotEmpty(), destructive = true) {
                        val password = own
                        removing = null
                        calls.run({ it.deleteUser(user.id, password) })
                    }
                },
                dismissButton = { CancelButton { removing = null } },
            )
        }
    }
}

@Composable
private fun AddUserDialog(onDismiss: () -> Unit, onSave: (String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var own by remember { mutableStateOf("") }
    val container = MaterialTheme.colorScheme.surfaceContainerHighest

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_user)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(
                    name, { name = it }, R.string.username, Modifier.fillMaxWidth(), container = container,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
                Field(
                    email, { email = it }, R.string.email, Modifier.fillMaxWidth(), container = container,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                SecretField(password, { password = it }, R.string.their_password, Modifier.fillMaxWidth(), container = container)
                SecretField(own, { own = it }, R.string.your_password, Modifier.fillMaxWidth(), container = container)
            }
        },
        confirmButton = {
            ConfirmButton(
                R.string.save,
                enabled = name.isNotBlank() && email.isNotBlank() && password.isNotEmpty() && own.isNotEmpty(),
            ) { onSave(name.trim(), email.trim(), password, own) }
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}
