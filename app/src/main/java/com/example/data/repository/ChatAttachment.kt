package com.example.data.repository

import org.json.JSONObject
import java.net.URI

internal data class ChatAttachment(val mediaPath: String?, val audioPath: String?, val documentData: String?)

private val transferTypes = setOf("photo", "image", "gif", "video", "video_note", "file", "voice", "voice_note", "audio")

/** Normalize both new writes and legacy snapshots. A sender's local URI belongs only in their cache. */
internal fun chatAttachment(
    mediaType: String?, mediaPath: String?, audioPath: String?, documentData: String?, outgoing: Boolean
): ChatAttachment {
    val doc = documentData?.let { runCatching { JSONObject(it) }.getOrNull() }
    val docUri = doc?.optString("uri").orEmpty()
    val transfer = mediaType?.lowercase() in transferTypes || !audioPath.isNullOrBlank() ||
        doc?.has("localUri") == true || doc?.has("storagePath") == true ||
        doc?.optString("type") in setOf("gif", "telegram_sound") ||
        (docUri.isNotBlank() && doc?.has("mimeType") == true) ||
        listOf(mediaPath, docUri).any { it != null && (it.startsWith("/") ||
            it.startsWith("file:", true) || it.startsWith("content:", true)) }
    if (!transfer) return ChatAttachment(mediaPath, audioPath, documentData)

    val url = listOfNotNull(mediaPath, audioPath, docUri).firstOrNull { value ->
        value.length <= 2000 && value.startsWith("https://", true) &&
            runCatching { URI(value).host != null }.getOrDefault(false)
    }
    if (outgoing) require(url != null) { "Вложение не загружено. Выберите файл и отправьте его заново." }
    doc?.remove("localUri")
    doc?.remove("localPath")
    if (url != null) doc?.put("uri", url) else doc?.remove("uri")
    if (doc != null && doc.toString().length > 6000) doc.remove("thumbBase64")
    val json = doc?.toString() ?: documentData
    if (outgoing) require((json?.length ?: 0) <= 6000) { "Слишком большой объём данных вложения" }
    return ChatAttachment(url, if (audioPath != null) url else null, json)
}
