package com.smshive.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val categories = linkedMapOf(
    "Smileys & Emotion" to "פרצופים", "People & Body" to "אנשים",
    "Animals & Nature" to "טבע", "Food & Drink" to "אוכל",
    "Travel & Places" to "מקומות", "Activities" to "פעילויות",
    "Objects" to "חפצים", "Symbols" to "סמלים", "Flags" to "דגלים"
)

private data class Emoji(val symbol: String, val name: String, val category: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EmojiPicker(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val assets = LocalContext.current.assets
    var entries by remember { mutableStateOf<List<Emoji>?>(null) }
    var selected by remember { mutableStateOf(categories.keys.first()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(assets) {
        entries = withContext(Dispatchers.IO) {
            runCatching {
                assets.open("emoji-17.tsv").bufferedReader().useLines { lines ->
                    var category = ""
                    lines.mapNotNull { line ->
                        if (line.startsWith("# ")) {
                            category = line.removePrefix("# ")
                            null
                        } else {
                            val symbol = line.substringBefore('\t')
                            Emoji(symbol, line.substringAfter('\t'), category)
                        }
                    }.toList()
                }
            }.getOrDefault(emptyList())
        }
    }
    val shown = remember(entries, selected, query) {
        val needle = query.trim()
        entries.orEmpty().filter { entry ->
            if (needle.isEmpty()) entry.category == selected
            else entry.name.contains(needle, ignoreCase = true) || entry.symbol.contains(needle) ||
                categories[entry.category]?.contains(needle) == true
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("חיפוש בשם באנגלית או לפי קטגוריה") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            if (query.isBlank()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { (key, label) ->
                        FilterChip(selected = selected == key, onClick = { selected = key }, label = { Text(label) })
                    }
                }
            }
            if (entries == null) Text("טוען אימוג׳ים…")
            else if (shown.isEmpty()) Text("לא נמצאו אימוג׳ים")
            else androidx.compose.runtime.key(selected, query) {
                LazyVerticalGrid(columns = GridCells.Adaptive(46.dp), modifier = Modifier.heightIn(max = 270.dp)) {
                    items(shown, key = { it.symbol }) { emoji ->
                        TextButton(
                            onClick = { onPick(emoji.symbol) },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.semantics { contentDescription = emoji.name }
                        ) { Text(emoji.symbol, fontSize = 23.sp, maxLines = 1) }
                    }
                }
            }
            TextButton(onClick = onDismiss) { Text("סיום") }
        }
    }
}
