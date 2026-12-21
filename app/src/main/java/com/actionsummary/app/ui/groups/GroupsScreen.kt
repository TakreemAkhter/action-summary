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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GroupsScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val filters by container.digestRepository.observeChatFilters().collectAsStateWithLifecycle(emptyList())
    var query by remember { mutableStateOf("") }

    val visible = remember(filters, query) {
        if (query.isBlank()) filters
        else filters.filter { it.chatTitle.contains(query.trim(), ignoreCase = true) }
    }
    val tracked = remember(visible) { visible.filter { it.isTracked } }
    val discovered = remember(visible) { visible.filterNot { it.isTracked } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "Tracked Groups & Chats",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Opt-in privacy: chats start OFF. Only the chat name appears here until you switch it ON—no message text is stored for disabled chats.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search discovered chats…") },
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
                    text = "No WhatsApp chats discovered yet.\n\nMake sure Notification Access is enabled. As soon as a WhatsApp message arrives (even from a test group), its name will appear here so you can turn tracking ON.",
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
                    text = "Discovered — Not Tracked (${discovered.size})",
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
    val appBadge = if (filter.packageName == "com.whatsapp.w4b") "WA Business" else "WhatsApp"

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (filter.isGroup) Icons.Default.Group else Icons.Default.Person,
                contentDescription = null,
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
                    text = "$appBadge • Last seen $timeText • ${filter.capturedCount} saved",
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
