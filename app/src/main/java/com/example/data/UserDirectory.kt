package com.example.data

import com.example.ui.DatabaseSearchResults
import com.example.ui.UserAccount

enum class DirectoryStatus { READY, LOADING, CACHED, UNAVAILABLE }

internal data class DirectoryPage(
    val users: List<UserAccount> = emptyList(),
    val status: DirectoryStatus = DirectoryStatus.READY
)

private val handleFormat = Regex("@[a-z0-9._+-]{1,63}")
private val phoneHandle = Regex("""@\+?[\d._-]+""")
private val phoneName = Regex("""[\d\s.()+-]+""")
private val emailInName = Regex("""[^\s@]+@[^\s@]+""")

private fun normalizeHandle(value: String): String? {
    val handle = "@" + value.trim().removePrefix("@").lowercase()
    if (!handle.matches(handleFormat)) return null
    if (handle.matches(phoneHandle) && handle.count { it.isDigit() } >= 7) return null
    return handle
}

internal fun defaultDirectoryHandle(uid: String, email: String?): String =
    normalizeHandle(email.orEmpty().substringBefore("@")) ?: "@user_" + uid.take(8).lowercase()

// This is the entire public projection. Never serialize a Room account or a FirebaseUser.
internal data class DirectoryProfile(val username: String, val displayName: String) {
    val identity get() = username + "\n" + displayName

    fun fields() = mapOf(
        "username" to username,
        "display_name" to displayName,
        "display_name_lower" to displayName.lowercase()
    )

    companion object {
        fun from(username: String, displayName: String, fallback: String): DirectoryProfile {
            val handle = normalizeHandle(username) ?: fallback
            val name = displayName.trim().take(100).dropLastWhile { it.isHighSurrogate() }
                .takeUnless {
                    it.isBlank() || emailInName.containsMatchIn(it) ||
                        (phoneName.matches(it) && it.any(Char::isDigit))
                } ?: handle.removePrefix("@").takeUnless { phoneName.matches(it) } ?: "User"
            return DirectoryProfile(handle, name)
        }
    }
}

// On a fresh install restore the server profile. On an upgrade the old client may
// have saved a custom handle only in Room, leaving the email prefix in Firestore.
internal fun resolveDirectoryProfile(
    local: DirectoryProfile,
    server: DirectoryProfile?,
    fallback: String,
    lastSynced: String?,
    hasDirectoryEntry: Boolean
): DirectoryProfile = when {
    server == null -> local
    lastSynced != null -> if (local.identity != lastSynced) local else server
    local.username != fallback && (!hasDirectoryEntry || server.username == fallback) -> local
    else -> server
}

internal fun mergeUserSearch(
    query: String,
    local: List<UserAccount>,
    directory: DirectoryPage,
    activeId: String?
): DatabaseSearchResults {
    val remote = directory.users.filterNot { it.id == activeId }
    val users = (remote + local)
        .filterNot { it.id == activeId || it.isActive }
        .distinctBy { it.id }
        .filter { it.username.removePrefix("@").contains(query, true) || it.displayName.contains(query, true) }
        .sortedByDescending { it.username.removePrefix("@").equals(query, true) }
    return DatabaseSearchResults(
        users = users,
        directoryUserIds = remote.mapTo(mutableSetOf()) { it.id },
        directoryStatus = directory.status
    )
}
