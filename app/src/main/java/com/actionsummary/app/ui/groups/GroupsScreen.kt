package com.actionsummary.app.ui.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.actionsummary.app.AppContainer
import com.actionsummary.app.data.db.ChatFilterEntity
import com.actionsummary.app.data.prefs.AppSettings
import com.actionsummary.app.service.WebNotificationParser
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GroupsScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle(AppSettings())
    val filters by container.digestRepository.observeChatFilters().collectAsStateWithLifecycle(emptyList())
    var query by remember { mutableStateOf("") }

    val visible = remember(filters, query) {
        if (query.isBlank()) filters
        else filters.filter { it.chatTitle.contains(query.trim(), ignoreCase = true) }
    }
    val tracked = remember(visible) { visible.filter { it.isTracked } }
    val discovered = remember(visible) { visible.filterNot { it.isTracked } }
    val totalTrackedCount = remember(filters) { filters.count { it.isTracked } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "Tracked Groups, Channels & Chats",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))

            // Master "Track all" toggle
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (settings.trackAllChats) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Track all WhatsApp notifications",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (settings.trackAllChats) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                            Text(
                                text = if (settings.trackAllChats) {
                                    "ON — auto-capturing every new group, channel & chat. Switch off any private or bank/OTP chat below."
                                } else {
                                    "OFF (opt-in privacy) — only chats you switch ON below are saved."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (settings.trackAllChats) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.trackAllChats,
                            onCheckedChange = { enabled ->
                                scope.launch { container.digestRepository.setTrackAllChats(enabled) }
                            }
                        )
                    }
                    if (totalTrackedCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { scope.launch { container.digestRepository.disableAllChats() } }
                            ) {
                                Text("Turn all off")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tip: WhatsApp Channels are often muted by default—enable notifications inside a Channel in WhatsApp for Action Summary to capture its posts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search groups, channels & chats…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (filters.isEmpty()) {
            item {
                Text(
                    text = "No WhatsApp chats, groups, or channels discovered yet.\n\nMake sure Notification Access is enabled. As soon as a notification arrives, it will appear here (and be captured right away if 'Track all' is ON).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        }

        if (tracked.isNotEmpty()) {
            item {
                Text(
                    text = "Tracking ON (${tracked.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(tracked, key = { it.chatKey }) { filter ->
                ChatFilterRow(
                    filter = filter,
                    onToggle = { enabled ->
                        scope.launch { container.digestRepository.setChatTracked(filter.chatKey, enabled) }
                    }
                )
            }
        }

        if (discovered.isNotEmpty()) {
            item {
                Text(
                    text = "Not Tracked (${discovered.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(discovered, key = { it.chatKey }) { filter ->
                ChatFilterRow(
                    filter = filter,
                    onToggle = { enabled ->
                        scope.launch { container.digestRepository.setChatTracked(filter.chatKey, enabled) }
                    }
                )
            }
        }
    }
}

@Composable
private fun ChatFilterRow(
    filter: ChatFilterEntity,
    onToggle: (Boolean) -> Unit
) {
    val timeText = remember(filter.lastSeenAt) {
        SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault()).format(Date(filter.lastSeenAt))
    }
    val appBadge = when {
        filter.packageName == "com.whatsapp.w4b" -> "WA Business"
        WebNotificationParser.isSupportedBrowser(filter.packageName) ->
            "WA Web (${WebNotificationParser.browserLabel(filter.packageName)})"
        else -> "WhatsApp"
    }
    val typeLabel = when (filter.chatType) {
        ChatFilterEntity.TYPE_CHANNEL -> "Channel"
        ChatFilterEntity.TYPE_GROUP -> "Group"
        else -> "Chat"
    }
    val typeIcon = when (filter.chatType) {
        ChatFilterEntity.TYPE_CHANNEL -> Icons.Default.Campaign
        ChatFilterEntity.TYPE_GROUP -> Icons.Default.Group
        else -> Icons.Default.Person
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = typeIcon,
                contentDescription = typeLabel,
                tint = if (filter.isTracked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = filter.chatTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "$typeLabel • $appBadge • $timeText • ${filter.capturedCount} saved",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (filter.isTracked && filter.capturedCount == 0) {
                    Text(
                        text = "Tracking ON — waiting for the next new message.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Switch(
                checked = filter.isTracked,
                onCheckedChange = onToggle
            )
        }
    }
}
