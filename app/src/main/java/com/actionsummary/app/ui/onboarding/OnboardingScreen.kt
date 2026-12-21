package com.actionsummary.app.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.actionsummary.app.AppContainer
import com.actionsummary.app.data.prefs.SettingsStore
import com.actionsummary.app.llm.GeminiResult
import com.actionsummary.app.util.PermissionUtils
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    container: AppContainer,
    initialApiKey: String,
    initialModel: String,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var listenerEnabled by remember { mutableStateOf(PermissionUtils.isNotificationListenerEnabled(context)) }
    var notificationsGranted by remember { mutableStateOf(PermissionUtils.isPostNotificationGranted(context)) }
    var batteryIgnored by remember { mutableStateOf(PermissionUtils.isIgnoringBatteryOptimizations(context)) }

    var apiKey by remember(initialApiKey) { mutableStateOf(initialApiKey) }
    var modelName by remember(initialModel) { mutableStateOf(initialModel.ifBlank { SettingsStore.DEFAULT_MODEL }) }
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = PermissionUtils.isNotificationListenerEnabled(context)
                notificationsGranted = PermissionUtils.isPostNotificationGranted(context)
                batteryIgnored = PermissionUtils.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Welcome to Action Summary",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Turn noisy WhatsApp groups into one clean morning summary. Everything stays on your phone and uses your own Google AI Studio key.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Text(
                    text = "Privacy first: Zero chats are tracked by default. After setup, open the Groups tab to pick which groups Action Summary can read.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }

            ChecklistCard(
                icon = Icons.Default.NotificationsActive,
                title = "1. Notification Access",
                description = "Required to read WhatsApp notifications in the background.",
                done = listenerEnabled,
                buttonText = if (listenerEnabled) "Enabled" else "Open Settings",
                onClick = { PermissionUtils.openNotificationListenerSettings(context) },
                extraContent = {
                    if (!listenerEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Sideloaded APK showing 'Restricted setting'? Tap App Info → ⋮ (top-right) → Allow restricted settings, then enable Notification Access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { PermissionUtils.openAppDetailsSettings(context) }) {
                            Text("Open App Info")
                        }
                    }
                }
            )

            ChecklistCard(
                icon = Icons.Default.Notifications,
                title = "2. Morning Digest Alerts",
                description = "Allows Action Summary to notify you at 6:00 AM.",
                done = notificationsGranted,
                buttonText = if (notificationsGranted) "Allowed" else "Allow",
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        notificationsGranted = true
                    }
                }
            )

            ChecklistCard(
                icon = Icons.Default.BatteryChargingFull,
                title = "3. Unrestricted Battery",
                description = "Prevents Xiaomi, Samsung, OnePlus, or Vivo phones from killing the background listener overnight.",
                done = batteryIgnored,
                buttonText = if (batteryIgnored) "Unrestricted" else "Disable Limit",
                onClick = { PermissionUtils.openBatteryOptimizationSettings(context) }
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "4. Google AI Studio API Key",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (testOk) Icons.Default.CheckCircle else Icons.Outlined.Circle,
                            contentDescription = null,
                            tint = if (testOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Get a free key from aistudio.google.com and paste it below. Stored encrypted on your phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            testOk = false
                            testResult = null
                        },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        label = { Text("Model Name (cheapest default)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            enabled = !isTesting && apiKey.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    isTesting = true
                                    testResult = null
                                    when (val res = container.digestRepository.testApiKey(apiKey, modelName)) {
                                        is GeminiResult.Success -> {
                                            testOk = true
                                            testResult = res.data
                                            container.settingsStore.setApiKey(apiKey)
                                            container.settingsStore.setModelName(modelName)
                                        }
                                        is GeminiResult.Error -> {
                                            testOk = false
                                            testResult = res.message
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
                    testResult?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    scope.launch {
                        if (apiKey.isNotBlank()) container.settingsStore.setApiKey(apiKey)
                        if (modelName.isNotBlank()) container.settingsStore.setModelName(modelName)
                        container.settingsStore.setOnboardingCompleted(true)
                        onFinish()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Continue to Action Summary")
            }
        }
    }
}

@Composable
private fun ChecklistCard(
    icon: ImageVector,
    title: String,
    description: String,
    done: Boolean,
    buttonText: String,
    onClick: () -> Unit,
    extraContent: (@Composable () -> Unit)? = null
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (done) Icons.Default.CheckCircle else Icons.Outlined.Circle,
                    contentDescription = null,
                    tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            extraContent?.invoke()
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onClick) {
                Text(buttonText)
            }
        }
    }
}
