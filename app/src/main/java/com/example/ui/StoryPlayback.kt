package com.example.ui

import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.data.FirestoreClientProvider
import com.example.data.story.StoryRecord
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException

@Composable
internal fun StoryNotificationTarget(vm: AppViewModel, nav: NavController) {
    val id by vm.pendingStory.collectAsStateWithLifecycle()
    val request = id ?: return
    val uid by vm.signedInUid.collectAsStateWithLifecycle()
    val user = uid ?: return
    val settings = rememberStorySettings(vm)
    val context = LocalContext.current
    var selected by remember(request, user) { mutableStateOf<StoryRecord?>(null) }
    LaunchedEffect(request, user) {
        selected = try {
            vm.storyRepository.loadActive(request)?.takeUnless {
                it.authorKey() in settings.hidden || it.oneView && it.id in settings.viewed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { null }
        if (selected == null) {
            Toast.makeText(context, "История недоступна или срок её показа истёк", Toast.LENGTH_SHORT).show()
            vm.pendingStory.value = null
        }
    }
    selected?.let { story ->
        val feed by vm.storyFeed.collectAsStateWithLifecycle()
        StoryPlayback(vm, nav, story, feed.filter { it.authorKey() == story.authorKey() &&
            (!it.oneView || it.id !in settings.viewed) }, settings) { vm.pendingStory.value = null }
    }
}

@Composable
internal fun StoryPlayback(vm: AppViewModel, nav: NavController, selected: StoryRecord,
                           feed: List<StoryRecord>, settings: StorySettings, close: () -> Unit) {
    val uid by vm.signedInUid.collectAsStateWithLifecycle()
    val me = uid ?: return
    val account by vm.activeAccount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun notice(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    // Freeze ordering while open. A view write changes unread sorting in the row.
    val playlist = remember(me, selected.id) {
        val all = storyGroups((feed + selected).distinctBy { it.id })
        val start = all.indexOfFirst { it.first().authorKey() == selected.authorKey() }
        val groups = if (selected.owner == me) listOf(all[start]) else all.drop(start).filter { it.first().owner != me }
        groups.flatMapIndexed { i, group -> if (i == 0) group else group.dropWhile { it.isViewed } }
    }
    var sentChat by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sentChat) {
        if (sentChat != null) {
            kotlinx.coroutines.delay(4000)
            sentChat = null
        }
    }
    StoryViewerScreen(
        onOpenReply = sentChat?.let { chat -> { close(); nav.navigateSafe("chat/$chat") } },
        stories = playlist, initialIndex = playlist.indexOfFirst { it.id == selected.id }.coerceAtLeast(0),
        isOwner = selected.owner == me, onDismiss = close, settings = settings,
        onViewed = { story ->
            settings.mark(story.id)
            context.getSystemService(android.app.NotificationManager::class.java)
                .cancel("stories:$me:${story.authorKey()}", 1)
            if (story.owner != me) vm.markStoryViewed(story.id, account?.displayName.orEmpty())
        },
        onReact = { story, emoji -> vm.reactToStory(story.id, emoji.ifBlank { null }) {
            if (it.isFailure) notice("Не удалось сохранить реакцию")
        } },
        onReply = { story, text ->
            vm.openChatByUid(story.owner, ::notice) { chat ->
                vm.sendMessage(chat, me, text, replyToMessageId = "story_${story.id}", replyToMessageText = "История",
                    onSaved = { sentChat = chat })
            }
        },
        onOpenOwner = { story -> close(); nav.navigateSafe("profile/${story.owner}") },
        onArchive = { vm.archiveStory(it.id); close() },
        onDelete = { vm.deleteStory(it.id); close() },
        onReport = { story, reason ->
            FirestoreClientProvider.getFirestoreOrNull()?.collection("storyReports")
                ?.add(mapOf("reporter" to me, "storyId" to story.id, "reason" to reason,
                    "createdAt" to FieldValue.serverTimestamp()))
                ?.addOnSuccessListener { notice("Жалоба отправлена") }
                ?.addOnFailureListener { notice("Не удалось отправить жалобу") }
        }
    )
}
