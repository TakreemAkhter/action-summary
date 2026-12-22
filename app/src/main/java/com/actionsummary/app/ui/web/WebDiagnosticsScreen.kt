package com.actionsummary.app.ui.web

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.actionsummary.app.AppContainer
import com.actionsummary.app.data.prefs.AppSettings
import com.actionsummary.app.data.repo.WebDiagnosticEvent
import com.actionsummary.app.service.ParserSelfTestResult
import com.actionsummary.app.service.WebNotificationParser
import com.actionsummary.app.util.PermissionUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WebDiagnosticsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by container.settingsStore.settings.collectAsStateWithLifecycle(AppSettings())
    val diagState by container.webDiagnosticsStore.state.collectAsStateWithLifecycle()

    var listenerEnabled by remember { mutableStateOf(PermissionUtils.isNotificationListenerEnabled(context)) }
    var networkConnected by remember { mutableStateOf(PermissionUtils.isNetworkConnected(context)) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selfTestResults by remember { mutableStateOf<List<ParserSelfTestResult>?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = PermissionUtils.isNotificationListenerEnabled(context)
                networkConnected = PermissionUtils.isNetworkConnected(context)
                nowMillis = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val liveActive = diagState.isLiveTestActive(nowMillis)
    LaunchedEffect(diagState.liveTestEndsAtMillis) {
        while (container.webDiagnosticsStore.isLiveTestRunning()) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
        nowMillis = System.currentTimeMillis()
    }

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = "WhatsApp Web & Diagnostics",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Companion Mode tip card (recommended for SIM-less Android tablets)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Best option for SIM-less Android tablets",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "You can install the official WhatsApp app from Play Store, tap 'Link as companion device', and scan the QR from your iPhone (no SIM needed). That gives better overnight reliability and longer messages. Use Browser Web Push below if you prefer WhatsApp Web in Chrome.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Opt-in toggle + strict origin security note
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Capture WhatsApp Web (Browser)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Strictly verifies origin is https://web.whatsapp.com. All other website notifications (email, banks, news) are ignored immediately.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = settings.webCaptureEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch { container.settingsStore.setWebCaptureEnabled(enabled) }
                                }
                            )
                        }
                    }
                }
            }

            // Browser selector
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Allowed Browser(s)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Chrome and Edge are recommended because they include the exact website origin tag for reliable matching.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        WebNotificationParser.SUPPORTED_BROWSERS.forEach { browser ->
                            val installed = remember(browser.packageName) {
                                PermissionUtils.isPackageInstalled(context, browser.packageName)
                            }
                            val checked = browser.packageName in settings.enabledBrowserPackages
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = browser.label + if (browser.recommended) " (Recommended)" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = if (installed) "Installed" else "Not installed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (installed) {
                                    TextButton(
                                        onClick = { PermissionUtils.openAppDetailsSettings(context, browser.packageName) }
                                    ) {
                                        Text("App Info")
                                    }
                                }
                                Switch(
                                    checked = checked,
                                    onCheckedChange = { enabled ->
                                        scope.launch { container.settingsStore.setBrowserEnabled(browser.packageName, enabled) }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Readiness & Health
            item {
                val lastCaptureText = remember(settings.lastWebCaptureAt) {
                    if (settings.lastWebCaptureAt > 0L) {
                        SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault()).format(Date(settings.lastWebCaptureAt))
                    } else {
                        "Never received"
                    }
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Health & Readiness",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        StatusRow("Notification Access granted", listenerEnabled)
                        StatusRow("Web Capture enabled", settings.webCaptureEnabled)
                        StatusRow("Active Wi-Fi / internet", networkConnected)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Total WA Web captured: ${settings.webCaptureCount}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Last WA Web notification: $lastCaptureText",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "This session: ${diagState.sessionMatchedCount} matched • ${diagState.sessionRejectedCount} non-WA ignored",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (settings.webCaptureEnabled && settings.webCaptureCount == 0) {
                            Text(
                                text = "Tip: If no notifications arrive, check Desktop site, Allow site notifications on web.whatsapp.com, Add to Home Screen, and set Chrome Battery to Unrestricted.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            // 2-Minute Live Diagnostic Test (in-memory, redacted for non-WA sites)
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Live Browser Diagnostic (2-min test)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Start the test, then send a message to a WhatsApp Web chat. Events stay in memory only and never leak titles/bodies of non-WhatsApp websites.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (liveActive) {
                                val remainingSec = ((diagState.liveTestEndsAtMillis - nowMillis) / 1000L).coerceAtLeast(0L)
                                Button(onClick = { container.webDiagnosticsStore.stopLiveTest() }) {
                                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Stop (${remainingSec}s)")
                                }
                            } else {
                                Button(onClick = { container.webDiagnosticsStore.startLiveTest() }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Start 2-Min Test")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val report = container.webDiagnosticsStore.buildRedactedReport(
                                        listenerEnabled = listenerEnabled,
                                        webCaptureEnabled = settings.webCaptureEnabled,
                                        enabledBrowsers = settings.enabledBrowserPackages,
                                        hasActiveNetwork = networkConnected,
                                        lastWebCaptureAt = settings.lastWebCaptureAt,
                                        totalWebCaptures = settings.webCaptureCount
                                    )
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("WA Web Diagnostics", report))
                                    Toast.makeText(context, "Redacted report copied", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Report")
                            }
                        }
                        if (diagState.events.isNotEmpty()) {
                            TextButton(onClick = { container.webDiagnosticsStore.clearEvents() }) {
                                Text("Clear Events")
                            }
                        }
                    }
                }
            }

            items(diagState.events, key = { "${it.timestamp}_${it.browserPackage}_${it.reason}" }) { ev ->
                DiagnosticEventCard(ev)
            }

            // Built-in parser self-test
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Built-in Parser Self-Test",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(onClick = { selfTestResults = WebNotificationParser.runSelfTests() }) {
                            Text("Run Local Self-Test")
                        }
                        selfTestResults?.forEach { result ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (result.passed) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (result.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${result.name} — ${result.detail}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            // Tablet setup checklist
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Tablet Browser Setup Checklist",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "1. Open web.whatsapp.com in Chrome and enable Desktop site.\n" +
                                "2. Scan the QR code from your iPhone (Linked Devices).\n" +
                                "3. Turn ON notifications both on the site prompt (lock icon → Permissions → Notifications) and inside WhatsApp Web Settings.\n" +
                                "4. Tap Chrome menu → Add to Home screen (Install app) so background push stays alive longer.\n" +
                                "5. Tap 'App Info' next to Chrome above → set Battery to Unrestricted and allow background data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (ok) Icons.Default.CheckCircle else Icons.Outlined.Circle,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DiagnosticEventCard(event: WebDiagnosticEvent) {
    val ts = remember(event.timestamp) {
        SimpleDateFormat("h:mm:ss a", Locale.getDefault()).format(Date(event.timestamp))
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = if (event.matched) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = if (event.matched) "MATCHED" else "REJECTED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${event.browserLabel} • $ts",
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Text(
                text = "Origin: ${event.originInfo} • Channel: ${event.channelId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (event.matched) {
                Text(
                    text = "Chat: ${event.parsedChatTitle} • Sender: ${event.parsedSender} • ${event.bodyLength} chars" +
                        if (event.isPossiblyTruncated) " (truncated)" else "",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    text = "Redacted (non-WA) • subText=${event.hasSubText}, bigText=${event.hasBigText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = event.reason,
                style = MaterialTheme.typography.labelSmall,
                color = if (event.matched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
