package com.example.ui.vip

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.data.FirestoreClientProvider
import com.example.data.ecosystem.KuoteXEcosystemFirestoreManager
import com.example.ui.LocalActiveAccount
import com.example.ui.vipUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

internal fun vipActive(uid: String?): Boolean {
    val user = KuoteXEcosystemFirestoreManager.currentUserState.value
    return user != null && user.userId == uid && user.isVipActive() &&
        com.example.data.safeCurrentFirebaseUser()?.uid == uid
}

internal class VipPreferences(context: Context, val uid: String) {
    private val storage = context.applicationContext.getSharedPreferences("vip_$uid", Context.MODE_PRIVATE)
    private var revision by mutableIntStateOf(0)
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
    fun attach() = storage.registerOnSharedPreferenceChangeListener(changes)
    fun detach() = storage.unregisterOnSharedPreferenceChangeListener(changes)

    fun get(key: String, default: String = ""): String {
        revision
        return storage.getString(key, default) ?: default
    }
    fun enabled(key: String, default: Boolean = false) = get(key, default.toString()).toBoolean()
    fun number(key: String, default: Int = 0) = get(key).toIntOrNull() ?: default
    fun save(key: String, value: Any?) {
        if (!vipActive(uid)) return
        storage.edit().putString(key, value?.toString()).apply()
    }
    fun badge() = listOf(get("status"), if (enabled("badge", true)) "✦" else "").filter { it.isNotBlank() }.joinToString(" ")
    fun color() = number("color", 3).coerceIn(vipColors.indices)
    suspend fun publish() {
        check(vipActive(uid))
        val profile = KuoteXEcosystemFirestoreManager.currentUserState.value ?: error("No profile")
        FirestoreClientProvider.getFirestore().collection("vipProfiles").document(uid).set(
            mapOf("status" to get("status"), "color" to color(), "badge" to enabled("badge", true),
                "motif" to get("motif"), "address" to get("address"), "hours" to get("hours"),
                "expires" to profile.vipExpiration)
        ).await()
    }
}

@Composable
internal fun rememberVipPreferences(): VipPreferences? {
    val context = LocalContext.current
    val uid = LocalActiveAccount.current?.id
    val active = vipUser()?.isVipActive() == true
    val store = remember(uid, active) { if (uid != null && active) VipPreferences(context, uid) else null }
    DisposableEffect(store) {
        store?.attach()
        onDispose { store?.detach() }
    }
    return store
}

@Composable
internal fun observeVipDocument(path: String?): Map<String, Any> {
    val account = LocalActiveAccount.current?.id
    var data by remember(account, path) { mutableStateOf(emptyMap<String, Any>()) }
    DisposableEffect(account, path) {
        val listener = if (path == null || account == null) null else runCatching {
            FirestoreClientProvider.getFirestoreOrNull()?.document(path)?.addSnapshotListener { snapshot, _ ->
                data = snapshot?.data.orEmpty()
            }
        }.getOrNull()
        onDispose { listener?.remove() }
    }
    val expires = data["expires"] as? Long ?: 0L
    LaunchedEffect(path, expires) {
        if (expires > 0) {
            delay((expires - System.currentTimeMillis()).coerceAtLeast(0))
            data = emptyMap()
        }
    }
    return if (expires > 0 && expires <= System.currentTimeMillis()) emptyMap() else data
}

internal fun validVipId(id: String) = id.matches(Regex("[A-Za-z0-9_-]{1,128}"))

internal suspend fun saveSharedSetting(
    chatId: String, uid: String, key: String, value: Int?,
    db: FirebaseFirestore = FirestoreClientProvider.getFirestore()
) {
    check(vipActive(uid) && key in setOf("protection", "wallpaper"))
    val doc = db.document("chats/$chatId/vip/$key")
    if (value == null) doc.delete().await()
    else doc.set(mapOf("owner" to uid, "value" to value,
        "expires" to KuoteXEcosystemFirestoreManager.currentUserState.value!!.vipExpiration)).await()
}

internal fun toggleVipReaction(old: String?, emoji: String, vip: Boolean): String? {
    if (emoji.isBlank()) return null
    val current = old.orEmpty().split(" ").filter { it.isNotBlank() }
    val updated = if (emoji in current) current - emoji else current + emoji
    return updated.takeLast(VipLimits.reactions.value(vip)).joinToString(" ").ifBlank { null }
}
