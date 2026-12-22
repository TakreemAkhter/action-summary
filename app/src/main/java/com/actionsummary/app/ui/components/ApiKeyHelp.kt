package com.actionsummary.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object ApiKeyLinks {
    const val AI_STUDIO_KEY_URL = "https://aistudio.google.com/apikey"
    const val OFFICIAL_DOCS_URL = "https://ai.google.dev/gemini-api/docs/api-key"
}

@Composable
fun ApiKeyGuideCard() {
    val context = LocalContext.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "How to create your free API key",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "1. Open Google AI Studio and sign in with your Google account.\n" +
                    "2. Tap \"Create API key\" and copy the generated key.\n" +
                    "3. Paste it below, then tap Test Key.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { openSafeHttpsUrl(context, ApiKeyLinks.AI_STUDIO_KEY_URL, "Google AI Studio") },
                    label = { Text("Get API Key") },
                    leadingIcon = {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
                AssistChip(
                    onClick = { openSafeHttpsUrl(context, ApiKeyLinks.OFFICIAL_DOCS_URL, "Gemini API Key Docs") },
                    label = { Text("Official Docs") },
                    leadingIcon = {
                        Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
            }
            Text(
                text = "Keep your key private. It is encrypted on this phone and only sent to generativelanguage.googleapis.com.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun openSafeHttpsUrl(context: Context, url: String, label: String) {
    val uri = Uri.parse(url)
    if (uri.scheme?.lowercase() != "https") return
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, url))
        Toast.makeText(context, "Link copied: $url", Toast.LENGTH_SHORT).show()
    }
}
