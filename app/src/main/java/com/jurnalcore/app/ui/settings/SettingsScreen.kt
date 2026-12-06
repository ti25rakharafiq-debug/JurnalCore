@file:OptIn(ExperimentalMaterial3Api::class)

package com.jurnalcore.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jurnalcore.domain.model.AiMode

private fun modeTitle(mode: AiMode): String = when (mode) {
    AiMode.OFFLINE_ONLY -> "Offline only"
    AiMode.HYBRID_AUTO -> "Hybrid (auto)"
    AiMode.ONLINE_PRIORITY -> "Online priority"
}

private fun modeDescription(mode: AiMode): String = when (mode) {
    AiMode.OFFLINE_ONLY -> "Never uses the network. Local summaries, glossary-based translation and heuristics only."
    AiMode.HYBRID_AUTO -> "Local first; Gemini is used for translation and research gaps when online and a key is set."
    AiMode.ONLINE_PRIORITY -> "Gemini for every AI task when online; falls back to the local engine automatically."
}

@Composable
fun SettingsScreen(vm: SettingsViewModel, voiceState: VoiceUiState, onVoice: () -> Unit, onBack: () -> Unit) {
    val mode by vm.mode.collectAsStateWithLifecycle()
    val apiKey by vm.apiKey.collectAsStateWithLifecycle()
    val model by vm.model.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("AI mode", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            AiMode.entries.forEach { m ->
                Row(verticalAlignment = Alignment.Top) {
                    RadioButton(selected = mode == m, onClick = { vm.setMode(m) })
                    Column(Modifier.padding(top = 12.dp)) {
                        Text(modeTitle(m), style = MaterialTheme.typography.bodyLarge)
                        Text(modeDescription(m), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Text("Gemini", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = apiKey,
                onValueChange = vm::setApiKey,
                label = { Text("API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = model,
                onValueChange = vm::setModel,
                label = { Text("Model") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = vm::save, modifier = Modifier.fillMaxWidth()) { Text(if (saved) "Saved" else "Save") }

            Text("Voice-to-action", style = MaterialTheme.typography.titleMedium)
            Text(
                "Try: \"cari machine learning\", \"buka SLR\", \"impor paper\", \"ekspor word\", \"mode offline\".",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = onVoice, modifier = Modifier.fillMaxWidth()) { Text("Start listening") }
            if (voiceState.listening) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (voiceState.text.isNotBlank()) Text(voiceState.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
