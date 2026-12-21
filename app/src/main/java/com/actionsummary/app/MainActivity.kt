package com.actionsummary.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.actionsummary.app.ui.digest.DigestScreen
import com.actionsummary.app.ui.groups.GroupsScreen
import com.actionsummary.app.ui.messages.MessagesScreen
import com.actionsummary.app.ui.onboarding.OnboardingScreen
import com.actionsummary.app.ui.settings.SettingsScreen
import com.actionsummary.app.ui.theme.ActionSummaryTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    DIGEST("Digest", Icons.Default.AutoAwesome),
    GROUPS("Groups", Icons.Default.Group),
    MESSAGES("Messages", Icons.Default.Forum),
    SETTINGS("Settings", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as ActionSummaryApp).container
        setContent {
            ActionSummaryTheme {
                ActionSummaryRoot(container)
            }
        }
    }
}

@Composable
private fun ActionSummaryRoot(container: AppContainer) {
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle(initialValue = null)
    var forceOnboarding by remember { mutableStateOf(false) }
    var currentTab by remember { mutableStateOf(AppTab.DIGEST) }

    val loaded = settings ?: return
    if (!loaded.onboardingCompleted || forceOnboarding) {
        OnboardingScreen(
            container = container,
            initialApiKey = loaded.apiKey,
            initialModel = loaded.modelName,
            onFinish = { forceOnboarding = false }
        )
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        androidx.compose.foundation.layout.Box(modifier = Modifier.padding(padding)) {
            when (currentTab) {
                AppTab.DIGEST -> DigestScreen(container)
                AppTab.GROUPS -> GroupsScreen(container)
                AppTab.MESSAGES -> MessagesScreen(container)
                AppTab.SETTINGS -> SettingsScreen(
                    container = container,
                    onOpenOnboarding = { forceOnboarding = true }
                )
            }
        }
    }
}
