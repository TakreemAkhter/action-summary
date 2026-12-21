package com.actionsummary.app.ui.settings

import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.actionsummary.app.AppContainer
import com.actionsummary.app.data.prefs.AppSettings
import com.actionsummary.app.data.prefs.SettingsStore
import com.actionsummary.app.llm.GeminiResult
import com.actionsummary.app.worker.DigestScheduler
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenOnboarding: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings by container.settingsStore.settings.collectAsStateWithLifecycle(AppSettings())
    val runs by container.digestRepository.observeRuns().collectAsStateWithLifecycle(emptyList())

    var apiKeyDraft by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var modelDraft by remember(settings.modelName) { mutableStateOf(settings.modelName) }
    var promptDraft by remember(settings.promptCriteria) { mutableStateOf(settings.promptCriteria) }

    var isTesting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var showClearDigestsDialog by remember { mutableStateOf(false) }

    val apiSettingsDirty = apiKeyDraft.trim() != settings.apiKey.trim() ||
        modelDraft.trim() != settings.modelName.trim()
    val promptDirty = promptDraft.trim() != settings.promptCriteria.trim()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        // Gemini API & Model
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Google AI Studio (Gemini)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Free key: aistudio.google.com/apikey",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Google AI Studio", "https://aistudio.google.com/apikey"))
                                Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                    }
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("API Key (stored encrypted)") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        label = { Text("Model Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsStore.MODEL_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = modelDraft == preset,
                                onClick = { modelDraft = preset },
                                label = { Text(preset) }
                            )
                        }
                    }
                    if (promptDirty) {
                        Text(
                            text = "Unsaved prompt changes — tap Save Prompt to apply.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    container.settingsStore.setApiKey(apiKeyDraft)
                                    container.settingsStore.setModelName(modelDraft)
                                    feedbackIsError = false
                                    feedback = "Saved API key & model ($modelDraft)."
                                }
                            }
                        ) {
                            Text("Save")
                        }
                        OutlinedButton(
                            enabled = !isTesting && apiKeyDraft.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    isTesting = true
                                    feedback = null
                                    when (val res = container.digestRepository.testApiKey(apiKeyDraft, modelDraft)) {
                                        is GeminiResult.Success -> {
                                            feedbackIsError = false
                                            feedback = res.data
                                        }
                                        is GeminiResult.Error -> {
                                            feedbackIsError = true
                                            feedback = res.message
                                        }
                                    }
                                    isTesting = false
                                }
                            }
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Test Key")
                        }
                    }
                    if (apiSettingsDirty) {
                        Text(
                            text = "Unsaved changes — tap Save to apply.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    feedback?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Extraction Prompt
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "What to look for",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = promptDraft,
                        onValueChange = { promptDraft = it },
                        label = { Text("Digest criteria / instructions") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (promptDirty) {
                        Text(
                            text = "Unsaved prompt changes — tap Save Prompt to apply.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    container.settingsStore.setPromptCriteria(promptDraft)
                                    feedbackIsError = false
                                    feedback = "Saved search criteria."
                                }
                            }
                        ) {
                            Text("Save Prompt")
                        }
                        TextButton(
                            onClick = {
                                promptDraft = SettingsStore.DEFAULT_CRITERIA
                                scope.launch { container.settingsStore.setPromptCriteria(SettingsStore.DEFAULT_CRITERIA) }
                            }
                        ) {
                            Text("Reset Default")
                        }
                    }
                }
            }
        }

        // Schedule & Preferences
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Schedule & Capture",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val formattedTime = remember(settings.digestHour, settings.digestMinute) {
                        val cal = Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, settings.digestHour)
                            set(Calendar.MINUTE, settings.digestMinute)
                        }
                        SimpleDateFormat("h:mm a", Locale.getDefault()).format(cal.time)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Daily Digest Time", style = MaterialTheme.typography.bodyMedium)
                            Text("Runs automatically at $formattedTime", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute ->
                                        scope.launch {
                                            container.settingsStore.setDigestTime(hour, minute)
                                            DigestScheduler.scheduleNextAlarm(context, hour, minute)
                                        }
                                    },
                                    settings.digestHour,
                                    settings.digestMinute,
                                    false
                                ).show()
                            }
                        ) {
                            Text(formattedTime)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Notify even when 0 items found", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.notifyWhenEmpty,
                            onCheckedChange = { scope.launch { container.settingsStore.setNotifyWhenEmpty(it) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Track WhatsApp Business", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.trackWhatsAppBusiness,
                            onCheckedChange = { scope.launch { container.settingsStore.setTrackWhatsAppBusiness(it) } }
                        )
                    }
                    Text("Auto-delete processed raw messages after:", style = MaterialTheme.typography.bodySmall)
                    if (promptDirty) {
                        Text(
                            text = "Unsaved prompt changes — tap Save Prompt to apply.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 7, 14, 30).forEach { days ->
                            FilterChip(
                                selected = settings.retentionDays == days,
                                onClick = { scope.launch { container.settingsStore.setRetentionDays(days) } },
                                label = { Text("${days}d") }
                            )
                        }
                    }
                    OutlinedButton(onClick = onOpenOnboarding, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Permissions & Setup Checklist")
                    }
                }
            }
        }

        // Run History / Diagnostics
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Runs & Error Log",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (runs.isNotEmpty()) {
                    TextButton(onClick = { showClearDigestsDialog = true }) {
                        Text("Clear History", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (runs.isEmpty()) {
            item {
                Text(
                    text = "No digest runs recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(runs, key = { it.id }) { run ->
                val startedText = remember(run.startedAt) {
                    SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault()).format(Date(run.startedAt))
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${run.status} • $startedText • ${run.modelUsed}",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (run.status == "ERROR") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Scanned ${run.messagesScanned}, kept ${run.messagesKeptAfterFilter}, chunks ${run.chunksSent}, found ${run.itemsFound} (~${run.inputTokensEstimate} tok)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        run.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearDigestsDialog) {
        AlertDialog(
            onDismissRequest = { showClearDigestsDialog = false },
            title = { Text("Clear digest history?") },
            text = { Text("This deletes all past digest cards and run logs on your phone. Queued raw messages are kept.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDigestsDialog = false
                        scope.launch { container.digestRepository.clearAllDigests() }
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDigestsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
