@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.android.data.Defaults

@Composable
fun SetupScreen(onConnect: () -> Unit, onDone: (currencyCode: String, ownerName: String) -> Unit) {
    var choosingCurrency by rememberSaveable { mutableStateOf(false) }
    if (choosingCurrency) {
        BackHandler { choosingCurrency = false }
        CurrencyStep(onBack = { choosingCurrency = false }, onDone = onDone)
    } else {
        ModeStep(onStandalone = { choosingCurrency = true }, onConnect = onConnect)
    }
}

@Composable
private fun ModeStep(onStandalone: () -> Unit, onConnect: () -> Unit) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WallosLogo(82.dp)
                Text(
                    stringResource(R.string.welcome_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.welcome_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge)
            Card(onClick = onStandalone, modifier = Modifier.fillMaxWidth(), colors = filledCard()) {
                ModeContent(R.drawable.ic_device, R.string.mode_standalone, R.string.mode_standalone_body)
            }
            Card(onClick = onConnect, modifier = Modifier.fillMaxWidth(), colors = filledCard()) {
                ModeContent(R.drawable.ic_cloud, R.string.mode_connect, R.string.mode_connect_body)
            }
        }
    }
}

@Composable
private fun ModeContent(icon: Int, title: Int, body: Int) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(icon), contentDescription = null)
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CurrencyStep(onBack: () -> Unit, onDone: (String, String) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val localCode = runCatching { java.util.Currency.getInstance(locale).currencyCode }.getOrNull()
    // The likely choice first.
    val currencies = Defaults.currencies.sortedWith(compareBy({ it.first != localCode }, { it.second }))
    var selected by rememberSaveable { mutableStateOf(currencies.first().first) }
    var name by rememberSaveable { mutableStateOf("") }

    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(R.string.choose_currency)) }, navigationIcon = { BackButton(onBack) }) },
        bottomBar = {
            Button(
                onClick = { onDone(selected, name.trim()) },
                // The name is the first member of the household, and every subscription can be assigned to one.
                enabled = name.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            ) { Text(stringResource(R.string.get_started)) }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            item {
                Field(name, { name = it }, R.string.your_name, Modifier.fillMaxWidth())
                Text(stringResource(R.string.your_name_body), Modifier.padding(top = 8.dp, bottom = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { Text(stringResource(R.string.choose_currency_body), Modifier.padding(bottom = 12.dp)) }
            itemsIndexed(currencies, key = { _, it -> it.first }) { index, (code, name, symbol) ->
                SegmentedListItem(
                    onClick = { selected = code },
                    shapes = segment(index, currencies.size), colors = segmentColors(),
                    leadingContent = { RadioButton(selected = selected == code, onClick = null) },
                    trailingContent = { Text(symbol) },
                    supportingContent = { Text(code) },
                ) { Text(name) }
            }
        }
    }
}
