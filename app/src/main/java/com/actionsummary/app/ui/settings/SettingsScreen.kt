package com.actionsummary.app.ui.settings

import android.app.TimePickerDialog
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import com.actionsummary.app.data.repo.PromptSaveOutcome
import com.actionsummary.app.llm.GeminiResult
import com.actionsummary.app.ui.components.ApiKeyGuideCard
import com.actionsummary.app.worker.DigestScheduler
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenOnboarding: () -> Unit,
    onOpenWebDiagnostics: () -> Unit = {}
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
    var isCompilingPrompt by remember { mutableStateOf(false) }
    var promptFeedback by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var showClearDigestsDialog by remember { mutableStateOf(false) }
    var showLimits by remember { mutableStateOf(false) }
    var showCompanionGuide by remember { mutableStateOf(false) }
    var showCompiledDetails by remember { mutableStateOf(false) }

    val apiSettingsDirty = apiKeyDraft.trim() != settings.apiKey.trim() ||
        modelDraft.trim() != settings.modelName.trim()
    val promptDirty = promptDraft.trim() != settings.promptCriteria.trim()

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                container.settingsStore.setWhatsAppImagesTreeUri(uri.toString())
                container.settingsStore.setImageOcrEnabled(true)
            }
        }
    }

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
                    ApiKeyGuideCard()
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
                    Text(
                        text = "Quick guide: say what messages to catch, who they're aimed at (e.g., \"me or my group\"), and details to extract. Saving automatically generates smart filter keywords & guardrails.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsStore.PROMPT_PRESETS.forEach { (label, presetPrompt) ->
                            FilterChip(
                                selected = promptDraft.trim() == presetPrompt.trim(),
                                onClick = { promptDraft = presetPrompt },
                                label = { Text(label) }
                            )
                        }
                    }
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
                            enabled = !isCompilingPrompt,
                            onClick = {
                                scope.launch {
                                    isCompilingPrompt = true
                                    promptFeedback = null
                                    promptFeedback = when (val res = container.digestRepository.saveAndCompilePrompt(promptDraft)) {
                                        is PromptSaveOutcome.Compiled ->
                                            "Saved! Synced ${res.keywordCount} filter keywords & ${res.guardrailCount} guardrails."
                                        is PromptSaveOutcome.SavedWithoutCompile -> res.note
                                    }
                                    isCompilingPrompt = false
                                }
                            }
                        ) {
                            if (isCompilingPrompt) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Updating…")
                            } else {
                                Text("Save Prompt")
                            }
                        }
                        TextButton(
                            enabled = !isCompilingPrompt,
                            onClick = {
                                promptDraft = SettingsStore.DEFAULT_CRITERIA
                                scope.launch {
                                    isCompilingPrompt = true
                                    promptFeedback = when (val res = container.digestRepository.saveAndCompilePrompt(SettingsStore.DEFAULT_CRITERIA)) {
                                        is PromptSaveOutcome.Compiled ->
                                            "Reset & synced ${res.keywordCount} keywords."
                                        is PromptSaveOutcome.SavedWithoutCompile -> res.note
                                    }
                                    isCompilingPrompt = false
                                }
                            }
                        ) {
                            Text("Reset Default")
                        }
                    }
                    promptFeedback?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (settings.signalKeywords.isNotEmpty() || settings.antiPatterns.isNotEmpty()) {
                        Text(
                            text = "Smart filter active: ${settings.signalKeywords.size} keywords, ${settings.antiPatterns.size} guardrails (${if (showCompiledDetails) "hide" else "view"})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { showCompiledDetails = !showCompiledDetails }
                        )
                        AnimatedVisibility(visible = showCompiledDetails) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (settings.signalKeywords.isNotEmpty()) {
                                    Text(
                                        text = "Keywords: ${settings.signalKeywords.joinToString(", ")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (settings.antiPatterns.isNotEmpty()) {
                                    Text(
                                        text = "Guardrails:\n" + settings.antiPatterns.joinToString("\n") { "• $it" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 7, 14, 30).forEach { days ->
                            FilterChip(
                                selected = settings.retentionDays == days,
                                onClick = { scope.launch { container.settingsStore.setRetentionDays(days) } },
                                label = { Text("${days}d") }
                            )
                        }
                    }
                    OutlinedButton(onClick = onOpenWebDiagnostics, modifier = Modifier.fillMaxWidth()) {
                        val webStatus = if (settings.webCaptureEnabled) "ON" else "OFF"
                        Text("WhatsApp Web & Diagnostics ($webStatus)")
                    }
                    OutlinedButton(onClick = onOpenOnboarding, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Permissions & Setup Checklist")
                    }
                }
            }
        }

        // Offline Image Poster Scanning (ML Kit OCR — zero broad gallery permission)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Scan Image Posters (Offline OCR)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "100% on-device text reading. Only scans images arriving near a tracked group's photo notification—no image ever leaves your phone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.imageOcrEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && settings.whatsappImagesTreeUri.isBlank()) {
                                    folderPickerLauncher.launch(null)
                                } else {
                                    scope.launch { container.settingsStore.setImageOcrEnabled(enabled) }
                                }
                            }
                        )
                    }
                    val folderConnected = settings.whatsappImagesTreeUri.isNotBlank()
                    Text(
                        text = if (folderConnected) {
                            "Folder connected • ${settings.pendingPhotoEvents.size} pending photo alert(s) • ${settings.processedImageUris.size} scanned"
                        } else {
                            "No photo access yet — pick: Internal Storage → Android → media → com.whatsapp → WhatsApp → Media → WhatsApp Images"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (folderConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (settings.imageOcrEnabled || settings.lastOcrStatus != "No OCR scan run yet") {
                        Text(
                            text = "Last OCR check: ${settings.lastOcrStatus}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { folderPickerLauncher.launch(null) }) {
                            Text(if (folderConnected) "Change Folder" else "Pick Folder")
                        }
                        if (folderConnected) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        container.settingsStore.setImageOcrEnabled(false)
                                        container.settingsStore.setWhatsAppImagesTreeUri("")
                                    }
                                }
                            ) {
                                Text("Disconnect")
                            }
                        }
                    }
                    Text(
                        text = "Required: Turn ON Photo auto-download in WhatsApp (WhatsApp → Settings → Storage and data → Media auto-download → Photos) so images are saved to this folder automatically. Works on phones and Companion Mode tablets too.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        // Companion Mode Guide (collapsible — for iPhone users & SIM-less tablets)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCompanionGuide = !showCompanionGuide },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "iPhone or No-SIM Tablet? (Companion Mode)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "When to use it & 4-step setup guide.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showCompanionGuide) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showCompanionGuide) "Collapse" else "Expand"
                        )
                    }
                    AnimatedVisibility(visible = showCompanionGuide) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LimitBullet(
                                title = "When to use Companion Mode",
                                detail = "• Your main phone is an iPhone (iOS blocks apps from reading WhatsApp notifications).\n" +
                                    "• You have a Wi-Fi-only Android tablet or spare Android phone (no SIM card needed).\n" +
                                    "• You want reliable overnight notifications, longer message capture, and WhatsApp Channels support (better than WhatsApp Web in Chrome)."
                            )
                            LimitBullet(
                                title = "How to set it up (4 steps)",
                                detail = "1. Install the official WhatsApp app from Play Store on your Android tablet/spare phone.\n" +
                                    "2. On the welcome screen, skip entering a phone number and tap 'Link as companion device' (or ⋮ menu) to show a QR code.\n" +
                                    "3. On your iPhone: WhatsApp → Settings → Linked Devices → Link a Device → scan the QR code.\n" +
                                    "4. Install Action Summary on that Android device, grant Notification Access, and pick your groups/channels."
                            )
                            LimitBullet(
                                title = "Good to know",
                                detail = "• Your primary iPhone only needs internet once every 14 days to keep the linked device active.\n" +
                                    "• Uses 1 of your 4 WhatsApp linked-device slots.\n" +
                                    "• Prefer using WhatsApp Web in Chrome instead? Tap below to enable browser capture and run diagnostics."
                            )
                            OutlinedButton(
                                onClick = onOpenWebDiagnostics,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open WhatsApp Web & Diagnostics")
                            }
                        }
                    }
                }
            }
        }

        // Limits & Corner Cases (collapsible so Settings stays clean)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showLimits = !showLimits },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Limitations & Corner Cases",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Tap to view how capture, long posts, quotas, and privacy behave.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showLimits) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showLimits) "Collapse" else "Expand"
                        )
                    }
                    AnimatedVisibility(visible = showLimits) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LimitBullet(
                                title = "Very long WhatsApp posts",
                                detail = "WhatsApp may cut off long notifications before Android exposes them. If a post looks like a job/opportunity, it still appears as a 'POSSIBLE • CUT OFF' card with an Open WhatsApp button."
                            )
                            LimitBullet(
                                title = "Muted chats & notifications off",
                                detail = "Chats muted with notifications disabled won't appear because Android only exposes active notifications."
                            )
                            LimitBullet(
                                title = "Quoted replies & attachments",
                                detail = "Notifications do not include the quoted parent message, images, PDFs, or voice notes—only the visible reply text."
                            )
                            LimitBullet(
                                title = "Not retroactive",
                                detail = "Only new messages received after you toggle a group ON are captured."
                            )
                            LimitBullet(
                                title = "Swiped/dismissed vs. already-open chats",
                                detail = "If you already have a specific WhatsApp chat open on screen, WhatsApp may suppress its notification."
                            )
                            LimitBullet(
                                title = "Free-tier API quotas (429)",
                                detail = "Google AI Studio free tier has daily/per-minute limits. Stick with gemini-3.5-flash-lite (or try a preset chip if a model changes or hits quota)."
                            )
                            LimitBullet(
                                title = "No internet at digest time",
                                detail = "If you're offline at your scheduled time, Android waits and retries automatically once you reconnect (or tap Run Digest Now)."
                            )
                            LimitBullet(
                                title = "Battery savers & Play Protect",
                                detail = "Keep Battery set to Unrestricted on Samsung/Xiaomi/OnePlus/Vivo. For sideloaded updates, install using the same signed release APK so your settings stay intact."
                            )
                            LimitBullet(
                                title = "Privacy & network scope",
                                detail = "Banking, UPI, and SMS notifications are ignored in code. The app only connects to generativelanguage.googleapis.com over HTTPS—and never sends text from chats switched OFF."
                            )
                        }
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

@Composable
private fun LimitBullet(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "• $title",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
