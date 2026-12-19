package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.story.StoryRecord

/** Owner-only archive with the same delete and view-count affordances as Telegram. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryArchiveSheet(
    viewModel: AppViewModel,
    onOpen: (StoryRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val stories by viewModel.myStories.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<StoryRecord?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Archive, null, tint = MaterialTheme.colorScheme.primary)
                Text("Архив историй", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
            }
            if (stories.isEmpty()) {
                Text("Здесь появятся истории после окончания срока хранения.", Modifier.padding(vertical = 28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(stories, key = { it.id }) { story ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Image, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(story.caption.ifBlank { "История" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${story.viewersCount} просмотров · ${story.privacy}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onOpen(story) }) { Icon(Icons.Filled.Visibility, "Открыть") }
                        IconButton(onClick = { pendingDelete = story }) { Icon(Icons.Filled.Delete, "Удалить", tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    pendingDelete?.let { story ->
        AlertDialog(onDismissRequest = { pendingDelete = null }, title = { Text("Удалить историю?") },
            text = { Text("История будет удалена без возможности восстановления.") },
            confirmButton = { TextButton(onClick = { viewModel.deleteStory(story.id); pendingDelete = null }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Отмена") } })
    }
}
