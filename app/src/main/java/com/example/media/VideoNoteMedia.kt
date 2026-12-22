package com.example.media

import com.example.ui.Message
import org.json.JSONObject

internal data class VideoNoteMedia(
    val source: String?,
    val storagePath: String?,
    val thumbnail: String?,
    val duration: String,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val muted: Boolean
) {
    companion object {
        private fun String?.json() = if (isNullOrBlank()) null else runCatching { JSONObject(this) }.getOrNull()

        private fun JSONObject?.field(name: String) = this?.optString(name)
            ?.trim()?.takeUnless { it.isEmpty() || it == "null" }

        fun matches(message: Message): Boolean {
            if (message.mediaType.equals("video_note", ignoreCase = true)) return true
            val data = message.documentData ?: return false
            if (!data.contains("video_note", ignoreCase = true) && !data.contains("isRound")) return false
            val json = data.json()
            return json.field("type").equals("video_note", ignoreCase = true) || json?.optBoolean("isRound") == true
        }

        fun from(message: Message): VideoNoteMedia {
            val data = message.documentData.json()
            val sources = listOfNotNull(
                message.mediaPath?.trim()?.takeIf { it.isNotEmpty() },
                data.field("uri"), data.field("url"), data.field("localUri")
            )
            val source = sources.firstOrNull {
                it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
            } ?: sources.firstOrNull()
            return VideoNoteMedia(
                source = source,
                storagePath = data.field("storagePath"),
                thumbnail = data.field("thumbBase64"),
                duration = data.field("duration")
                    ?: ChatVideoTransferManager.formatDurationMs(data?.optLong("durationMs") ?: 0L),
                trimStartMs = data?.optLong("trimStartMs")?.coerceAtLeast(0L) ?: 0L,
                trimEndMs = data?.optLong("trimEndMs")?.coerceAtLeast(0L) ?: 0L,
                muted = data?.optBoolean("videoMuted") ?: false
            )
        }
    }
}
