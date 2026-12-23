package com.actionsummary.app.ui.digest

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.actionsummary.app.AppContainer
import com.actionsummary.app.data.db.DigestItemEntity
import com.actionsummary.app.data.db.RawMessageEntity
import com.actionsummary.app.data.repo.DigestExecutionOutcome
import com.actionsummary.app.util.PermissionUtils
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class DigestFilter(val label: String) {
    ALL("All"),
    TODO("To-Do"),
    POSSIBLE("Possible"),
    BOOKMARKED("Saved")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigestScreen(
    container: AppContainer,
    onOpenGroups: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenOnboarding: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val json = remember { Json { ignoreUnknownKeys = true } }

    val settings by container.settingsStore.settings.collectAsStateWithLifecycle(
        initialValue = com.actionsummary.app.data.prefs.AppSettings()
    )
    val items by container.digestRepository.observeDigestItems().collectAsStateWithLifecycle(emptyList())
    val pendingCount by container.digestRepository.observePendingCount().collectAsStateWithLifecycle(0)
    val filters by container.digestRepository.observeChatFilters().collectAsStateWithLifecycle(emptyList())

    var listenerEnabled by remember { mutableStateOf(PermissionUtils.isNotificationListenerEnabled(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = PermissionUtils.isNotificationListenerEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val trackedGroupCount = remember(filters) { filters.count { it.isTracked } }
    val todoCount = remember(items) { items.count { !it.isDone } }
    val doneCount = remember(items) { items.count { it.isDone } }
    val possibleCount = remember(items) { items.count { it.category == "possible" } }
    val savedCount = remember(items) { items.count { it.isBookmarked } }

    var pendingDeleteItem by remember { mutableStateOf<DigestItemEntity?>(null) }
    var showClearDoneDialog by remember { mutableStateOf(false) }

    var selectedFilter by remember { mutableStateOf(DigestFilter.ALL) }
    var isRunning by remember { mutableStateOf(false) }
    var runFeedback by remember { mutableStateOf<String?>(null) }

    var sheetMessages by remember { mutableStateOf<List<RawMessageEntity>?>(null) }
    var sheetTitle by remember { mutableStateOf("") }

    val filtered = remember(items, selectedFilter) {
        when (selectedFilter) {
            DigestFilter.ALL -> items
            DigestFilter.TODO -> items.filter { !it.isDone }
            DigestFilter.POSSIBLE -> items.filter { it.category == "possible" }
            DigestFilter.BOOKMARKED -> items.filter { it.isBookmarked }
        }
    }

    val groupedByDate = remember(filtered) {
        val fmt = SimpleDateFormat("EEE, MMM dd", Locale.getDefault())
        filtered.groupBy { fmt.format(Date(it.createdAt)) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                val timeText = remember(settings.digestHour, settings.digestMinute) {
                    val cal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, settings.digestHour)
                        set(Calendar.MINUTE, settings.digestMinute)
                    }
                    SimpleDateFormat("h:mm a", Locale.getDefault()).format(cal.time)
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Action Summary",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        val trackingText = if (settings.trackAllChats) {
                            "Tracking all"
                        } else {
                            "$trackedGroupCount tracked"
                        }
                        Text(
                            text = "Next digest at $timeText • $pendingCount queued message(s) • $trackingText",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Last run: ${settings.lastRunStatus}" +
                                if (settings.lastRunError.isNotBlank()) " — ${settings.lastRunError}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (settings.lastRunError.isNotBlank()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        )
                        Button(
                            enabled = !isRunning,
                            onClick = {
                                scope.launch {
                                    isRunning = true
                                    runFeedback = null
                                    runFeedback = when (val outcome = container.digestRepository.runDigest()) {
                                        is DigestExecutionOutcome.Success ->
                                            "Done! Found ${outcome.itemsFound} item(s) from ${outcome.messagesKept}/${outcome.messagesScanned} messages."
                                        is DigestExecutionOutcome.NoMessages -> outcome.reason
                                        is DigestExecutionOutcome.Failure -> "Error: ${outcome.error}"
                                    }
                                    isRunning = false
                                }
                            }
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Analyzing…")
                            } else {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Run Digest Now")
                            }
                        }
                        runFeedback?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (it.startsWith("Error:")) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        }
                    }
                }
            }

            // Helpful 1-tap setup banner so friends immediately know what's missing
            val setupIssue: Triple<String, String, () -> Unit>? = when {
                !listenerEnabled -> Triple(
                    "Notification Access is turned off — WhatsApp messages can't be captured yet.",
                    "Fix Setup",
                    onOpenOnboarding
                )
                settings.apiKey.isBlank() -> Triple(
                    "No Google AI Studio API key saved yet.",
                    "Add Key",
                    onOpenSettings
                )
                trackedGroupCount == 0 && !settings.trackAllChats -> Triple(
                    "No WhatsApp chats, groups, or channels enabled yet.",
                    "Pick Groups",
                    onOpenGroups
                )
                else -> null
            }
            setupIssue?.let { (message, actionLabel, onAction) ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onAction) {
                                Text(actionLabel)
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DigestFilter.entries
                        .filter { it != DigestFilter.POSSIBLE || possibleCount > 0 || selectedFilter == DigestFilter.POSSIBLE }
                        .forEach { filter ->
                            val count = when (filter) {
                                DigestFilter.ALL -> items.size
                                DigestFilter.TODO -> todoCount
                                DigestFilter.POSSIBLE -> possibleCount
                                DigestFilter.BOOKMARKED -> savedCount
                            }
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                                label = { Text("${filter.label} ($count)") }
                            )
                        }
                    if (doneCount > 0) {
                        AssistChip(
                            onClick = { showClearDoneDialog = true },
                            label = { Text("Clear Done ($doneCount)") },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when (selectedFilter) {
                                    DigestFilter.ALL -> "No action items yet"
                                    DigestFilter.TODO -> "All caught up!"
                                    DigestFilter.POSSIBLE -> "No cut-off posts flagged"
                                    DigestFilter.BOOKMARKED -> "Nothing bookmarked yet"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Enable groups in the Groups tab, wait for new messages, then tap Run Digest Now or wait for your morning summary.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                groupedByDate.forEach { (dateLabel, dateItems) ->
                    item(key = "header_$dateLabel") {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(dateItems, key = { it.id }) { item ->
                        DigestItemCard(
                            item = item,
                            json = json,
                            onToggleDone = {
                                scope.launch { container.digestRepository.setItemDone(item.id, !item.isDone) }
                            },
                            onToggleBookmark = {
                                scope.launch {
                                    container.digestRepository.setItemBookmarked(item.id, !item.isBookmarked)
                                }
                            },
                            onOpenOriginal = {
                                val ids = runCatching {
                                    json.decodeFromString<List<Long>>(item.sourceMessageIdsJson)
                                }.getOrDefault(emptyList())
                                scope.launch {
                                    val sources = container.digestRepository.getMessagesByIds(ids)
                                    sheetTitle = item.title
                                    sheetMessages = sources
                                }
                            },
                            onCopy = { text -> copyToClipboard(context, text) },
                            onDelete = { pendingDeleteItem = item }
                        )
                    }
                }
            }
        }
    }

    sheetMessages?.let { messages ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetMessages = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Original Message(s)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = sheetTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (messages.isEmpty()) {
                    Text(
                        text = "Original raw messages were cleared by retention cleanup or manually deleted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val timeFmt = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
                    messages.forEach { msg ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${msg.chatTitle} • ${msg.sender} • ${timeFmt.format(Date(msg.timestamp))}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (msg.isPossiblyTruncated) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "May be truncated by WhatsApp — check full chat.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                                Text(text = msg.text, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { copyToClipboard(context, msg.text) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy text")
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    pendingDeleteItem?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            title = { Text("Delete this item?") },
            text = { Text("Removes \"${target.title}\" from your digest list.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteItem = null
                        scope.launch {
                            container.digestRepository.deleteDigestItem(target.id)
                            Toast.makeText(context, "Item deleted", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearDoneDialog) {
        AlertDialog(
            onDismissRequest = { showClearDoneDialog = false },
            title = { Text("Clear $doneCount completed item(s)?") },
            text = { Text("Removes all items marked done from your digest. Pending items stay untouched.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDoneDialog = false
                        scope.launch {
                            val removed = container.digestRepository.clearDoneItems()
                            Toast.makeText(context, "Cleared $removed completed item(s)", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDoneDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DigestItemCard(
    item: DigestItemEntity,
    json: Json,
    onToggleDone: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenOriginal: () -> Unit,
    onCopy: (String) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val links = remember(item.actionLinksJson) {
        runCatching { json.decodeFromString<List<String>>(item.actionLinksJson) }.getOrDefault(emptyList())
    }
    val contacts = remember(item.contactsJson) {
        runCatching { json.decodeFromString<List<String>>(item.contactsJson) }.getOrDefault(emptyList())
    }
    val sourceIds = remember(item.sourceMessageIdsJson) {
        runCatching { json.decodeFromString<List<Long>>(item.sourceMessageIdsJson) }.getOrDefault(emptyList())
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val isPossible = item.category == "possible"
                Surface(
                    color = when {
                        isPossible -> MaterialTheme.colorScheme.secondaryContainer
                        item.priority == "high" -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = if (isPossible) {
                            "POSSIBLE • CUT OFF"
                        } else {
                            "${item.category.uppercase()} • ${item.priority.uppercase()}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleBookmark, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (item.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = "Bookmark",
                        tint = if (item.isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleDone, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (item.isDone) Icons.Default.CheckCircle else Icons.Outlined.Circle,
                        contentDescription = "Mark done",
                        tint = if (item.isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete item",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None
            )
            if (item.chatTitle.isNotBlank()) {
                Text(
                    text = "From: ${item.chatTitle}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = item.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (links.isNotEmpty() || contacts.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    links.forEach { rawLink ->
                        val url = if (rawLink.startsWith("http://", ignoreCase = true) ||
                            rawLink.startsWith("https://", ignoreCase = true)
                        ) {
                            rawLink
                        } else {
                            "https://$rawLink"
                        }
                        AssistChip(
                            onClick = {
                                val parsedUri = Uri.parse(url)
                                val scheme = parsedUri.scheme?.lowercase()
                                if (scheme == "http" || scheme == "https") {
                                    val intent = Intent(Intent.ACTION_VIEW, parsedUri).apply {
                                        addCategory(Intent.CATEGORY_BROWSABLE)
                                    }
                                    runCatching { context.startActivity(intent) }.onFailure { onCopy(rawLink) }
                                } else {
                                    onCopy(rawLink)
                                }
                            },
                            label = {
                                Text(
                                    text = rawLink.removePrefix("https://").removePrefix("http://").take(28),
                                    maxLines = 1
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                    contacts.forEach { contact ->
                        val isEmail = contact.contains("@")
                        AssistChip(
                            onClick = {
                                val intent = if (isEmail) {
                                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$contact"))
                                } else {
                                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.filter { it.isDigit() || it == '+' }}"))
                                }
                                runCatching { context.startActivity(intent) }.onFailure { onCopy(contact) }
                            },
                            label = { Text(contact, maxLines = 1) },
                            leadingIcon = {
                                Icon(
                                    if (isEmail) Icons.Default.Email else Icons.Default.Phone,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }

            val showOpenWhatsApp = item.category == "possible" ||
                item.summary.contains("cut off", ignoreCase = true) ||
                item.summary.contains("truncated", ignoreCase = true)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (sourceIds.isNotEmpty()) "View original (${sourceIds.size})" else "No linked source",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable(enabled = sourceIds.isNotEmpty(), onClick = onOpenOriginal)
                        .padding(vertical = 4.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showOpenWhatsApp) {
                        TextButton(
                            onClick = {
                                val launchIntent = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                                    ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
                                    ?: context.packageManager.getLaunchIntentForPackage("com.android.chrome")
                                    ?: context.packageManager.getLaunchIntentForPackage("com.microsoft.emmx")
                                    ?: context.packageManager.getLaunchIntentForPackage("com.sec.android.app.sbrowser")
                                    ?: context.packageManager.getLaunchIntentForPackage("com.brave.browser")
                                    ?: context.packageManager.getLaunchIntentForPackage("org.mozilla.firefox")
                                if (launchIntent != null) {
                                    context.startActivity(launchIntent)
                                } else {
                                    Toast.makeText(context, "WhatsApp / Browser not found", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("Open WhatsApp")
                        }
                    }
                    TextButton(
                        onClick = {
                            val copyBlock = buildString {
                                appendLine(item.title)
                                appendLine(item.summary)
                                if (links.isNotEmpty()) appendLine("Links: ${links.joinToString(", ")}")
                                if (contacts.isNotEmpty()) appendLine("Contacts: ${contacts.joinToString(", ")}")
                            }.trim()
                            onCopy(copyBlock)
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Action Summary", text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
