package com.smshive.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smshive.app.data.model.ChatMessage
import com.smshive.app.data.model.ThreadSummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StarredScreen(
    items: List<Pair<ThreadSummary, ChatMessage>>?,
    onBack: () -> Unit,
    onOpen: (ThreadSummary, ChatMessage) -> Unit,
    onRemove: (ThreadSummary, ChatMessage) -> Unit
) {
    BackHandler(onBack = onBack)
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("הודעות מסומנות בכוכב") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "חזרה")
                }
            }
        )
    }) { padding ->
        if (items.isNullOrEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (items == null) CircularProgressIndicator() else Text("אין הודעות מסומנות")
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(items, key = { (thread, message) -> "${thread.threadId}:${message.id}" }) { (thread, message) ->
                    Surface(onClick = { onOpen(thread, message) }) {
                        ListItem(
                            headlineContent = { Text(thread.displayTitle) },
                            supportingContent = {
                                Text(message.body.ifBlank { "מדיה" }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                IconButton(onClick = { onRemove(thread, message) }) {
                                    Icon(Icons.Default.Star, contentDescription = "הסר סימון")
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
