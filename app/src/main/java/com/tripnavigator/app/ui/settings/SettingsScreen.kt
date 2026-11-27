package com.tripnavigator.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tripnavigator.app.data.ApiSku
import com.tripnavigator.app.data.net.AppIdentity
import com.tripnavigator.app.ui.common.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { SettingsViewModel(it.settings, it.db.usage(), it.budget, it.repository) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val identity = remember { AppIdentity.of(context) }

    var keyInput by rememberSaveable { mutableStateOf("") }
    var showKey by rememberSaveable { mutableStateOf(false) }
    var limitInput by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(settings?.monthlyLimit) {
        settings?.let { if (limitInput.isEmpty()) limitInput = it.monthlyLimit.toString() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Google Maps Platform key", style = MaterialTheme.typography.titleMedium)
            val s = settings
            Text(
                when {
                    s == null -> ""
                    s.keyFromSettings -> "A key is saved, encrypted on this phone."
                    s.apiKey.isNotBlank() -> "Using the key built into this app."
                    else -> "No key. Places, facts and photos still come from Wikipedia, but there are no drive times " +
                        "and fewer exact locations."
                },
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it.trim() },
                label = { Text(if (s?.keyFromSettings == true) "Replace key" else "API key") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show key")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.saveKey(keyInput); keyInput = "" }, enabled = keyInput.isNotBlank()) { Text("Save key") }
                if (s?.keyFromSettings == true) OutlinedButton(onClick = { vm.saveKey("") }) { Text("Remove key") }
            }
            TextButton(onClick = { showHelp = !showHelp }) { Text(if (showHelp) "Hide setup steps" else "How do I get a key?") }
            if (showHelp) KeyHelp(identity)

            HorizontalDivider()
            Text("Monthly limit", style = MaterialTheme.typography.titleMedium)
            Text(
                "The app stops calling each Google API after this many calls in a calendar month. Google's free calls " +
                    "per month: 5,000 for Text Search (Pro) and 10,000 for Compute Routes (Essentials). A 7-day trip with " +
                    "40 stops uses about 80 calls, and opening a saved trip again uses none.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = limitInput,
                    onValueChange = { limitInput = it.filter(Char::isDigit).take(6) },
                    label = { Text("Calls per API per month") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { limitInput.toIntOrNull()?.let(vm::setLimit) },
                    enabled = limitInput.toIntOrNull() != null && limitInput.toIntOrNull() != s?.monthlyLimit,
                ) { Text("Set") }
            }

            Text("Usage in ${vm.month}", style = MaterialTheme.typography.titleSmall)
            ApiSku.entries.forEach { sku ->
                val count = usage.firstOrNull { it.sku == sku.name }?.count ?: 0
                Column {
                    Text(sku.label, style = MaterialTheme.typography.bodyMedium)
                    val cap = sku.freeMonthlyCalls
                    if (cap != null) {
                        LinearProgressIndicator(progress = { (count.toFloat() / cap).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        Text("$count of $cap free calls", style = MaterialTheme.typography.labelSmall)
                    } else {
                        Text("$count places looked up", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            HorizontalDivider()
            Text("Reading dates", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Day first (05/06 = 5 June)")
                    Text("Turn off for US-style month first (05/06 = May 6).", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = s?.dayFirst ?: true, onCheckedChange = vm::setDayFirst)
            }

            HorizontalDivider()
            Text("Storage", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { confirmClear = true }) { Text("Delete downloaded photos and facts") }

            HorizontalDivider()
            Text(
                "Facts and photos: Wikipedia and Wikimedia Commons contributors, shared under their licenses " +
                    "(mostly CC BY-SA). Locations and drive times: Google Maps Platform. Your trips stay on this phone.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Delete photos and facts?") },
            text = { Text("They are downloaded again the next time you refresh a trip. Map locations and drive times are kept.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearPhotos() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun KeyHelp(identity: AppIdentity) {
    val steps = listOf(
        "Open console.cloud.google.com, create a project and add a billing account (pay as you go).",
        "In APIs & Services → Library, enable \"Places API (New)\" and \"Routes API\".",
        "In APIs & Services → Credentials, create an API key.",
        "Restrict the key: Application restrictions → Android apps → add the package name and SHA-1 below. " +
            "API restrictions → Places API (New) and Routes API only.",
        "Optional: in Billing → Budgets & alerts, set a small budget (e.g. \$5) with email alerts. In each API's " +
            "Quotas page you can also cap requests per day.",
        "Paste the key above and tap Save key, then open a trip and tap Refresh.",
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodySmall) }
        Text("Package name", style = MaterialTheme.typography.labelMedium)
        Text(identity.packageName, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        Text("SHA-1 certificate fingerprint", style = MaterialTheme.typography.labelMedium)
        Text(
            identity.certSha1?.chunked(2)?.joinToString(":") ?: "unknown",
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
