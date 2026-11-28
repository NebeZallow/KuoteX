package com.example.ui.attachments

import com.example.ui.channel.PollData
import com.example.ui.channel.PollInlineAttachment
import com.example.ui.channel.PollOption
import org.json.JSONArray
import org.json.JSONObject

object PollJsonCodec {

    private fun PollInlineAttachment.toJson(): JSONObject = JSONObject().apply {
        put("type", type)
        put("title", title)
        if (!subtitle.isNullOrBlank()) put("subtitle", subtitle)
        if (!uri.isNullOrBlank()) put("uri", uri)
    }

    private fun JSONObject?.toInlineAttachment(): PollInlineAttachment? {
        if (this == null) return null
        val title = optString("title", "")
        if (title.isBlank()) return null
        return PollInlineAttachment(
            type = optString("type", "file"),
            title = title,
            subtitle = optString("subtitle", "").takeIf { it.isNotBlank() },
            uri = optString("uri", "").takeIf { it.isNotBlank() }
        )
    }

    fun toDocumentJson(poll: PollData): String {
        val json = JSONObject()
        json.put("type", "telegram_poll")
        json.put("pollId", poll.id)
        json.put("chatId", poll.chatId)
        json.put("creatorId", poll.creatorId)
        json.put("creatorName", poll.creatorName)
        json.put("question", poll.question)
        json.put("isAnonymous", poll.isAnonymous)
        json.put("isMultipleChoice", poll.isMultipleChoice)
        json.put("isQuiz", poll.isQuiz)
        if (poll.correctOptionIndex != null) json.put("correctOptionIndex", poll.correctOptionIndex)
        if (!poll.explanation.isNullOrBlank()) json.put("explanation", poll.explanation)
        if (!poll.description.isNullOrBlank()) json.put("description", poll.description)
        poll.questionAttachment?.let { json.put("questionAttachment", it.toJson()) }
        poll.explanationAttachment?.let { json.put("explanationAttachment", it.toJson()) }
        json.put("allowRevote", poll.allowRevote)
        json.put("shuffleOptions", poll.shuffleOptions)
        json.put("subscribersOnly24h", poll.subscribersOnly24h)
        json.put("restrictedCountries", JSONArray(poll.restrictedCountries.toList()))
        if (poll.expiresAt != null) json.put("expiresAt", poll.expiresAt)
        json.put("hideResultsUntilClosed", poll.hideResultsUntilClosed)
        json.put("isClosed", poll.isClosed)
        json.put("totalVoters", poll.totalVoters)
        json.put("timestamp", poll.timestamp)

        val opts = JSONArray()
        poll.options.forEach { opt ->
            val o = JSONObject().apply {
                put("id", opt.id)
                put("text", opt.text)
                put("voteCount", opt.voteCount)
                put("percentage", opt.percentage.toDouble())
                opt.attachment?.let { put("attachment", it.toJson()) }
            }
            opts.put(o)
        }
        json.put("options", opts)
        return json.toString()
    }

    fun fromDocumentJson(raw: String?): PollData? {
        if (raw.isNullOrBlank() || !raw.contains("\"type\":\"telegram_poll\"")) return null
        return try {
            val json = JSONObject(raw)
            if (json.optString("type") != "telegram_poll") return null
            val optsArr = json.optJSONArray("options") ?: return null
            if (optsArr.length() == 0) return null
            val parsedOptions = (0 until optsArr.length()).mapNotNull { idx ->
                val o = optsArr.optJSONObject(idx) ?: return@mapNotNull null
                PollOption(
                    id = o.optInt("id", idx),
                    text = o.optString("text", ""),
                    voteCount = o.optInt("voteCount", 0),
                    percentage = o.optDouble("percentage", 0.0).toFloat(),
                    attachment = o.optJSONObject("attachment").toInlineAttachment()
                )
            }
            val countriesArr = json.optJSONArray("restrictedCountries") ?: JSONArray()
            val countries = (0 until countriesArr.length()).map { countriesArr.optString(it) }.filter { it.isNotBlank() }.toSet()
            val expiresAt = if (json.has("expiresAt") && !json.isNull("expiresAt")) json.optLong("expiresAt") else null
            val correctIdx = if (json.has("correctOptionIndex") && !json.isNull("correctOptionIndex")) json.optInt("correctOptionIndex") else null

            PollData(
                id = json.optString("pollId", java.util.UUID.randomUUID().toString()),
                chatId = json.optString("chatId", ""),
                creatorId = json.optString("creatorId", ""),
                creatorName = json.optString("creatorName", "Пользователь"),
                question = json.optString("question", ""),
                options = parsedOptions,
                isAnonymous = json.optBoolean("isAnonymous", true),
                isMultipleChoice = json.optBoolean("isMultipleChoice", false),
                isQuiz = json.optBoolean("isQuiz", false),
                correctOptionIndex = correctIdx,
                explanation = json.optString("explanation", "").takeIf { it.isNotBlank() },
                isClosed = json.optBoolean("isClosed", false),
                totalVoters = json.optInt("totalVoters", 0),
                timestamp = json.optLong("timestamp", System.currentTimeMillis()),
                description = json.optString("description", "").takeIf { it.isNotBlank() },
                questionAttachment = json.optJSONObject("questionAttachment").toInlineAttachment(),
                explanationAttachment = json.optJSONObject("explanationAttachment").toInlineAttachment(),
                allowRevote = json.optBoolean("allowRevote", true),
                shuffleOptions = json.optBoolean("shuffleOptions", false),
                subscribersOnly24h = json.optBoolean("subscribersOnly24h", false),
                restrictedCountries = countries,
                expiresAt = expiresAt,
                hideResultsUntilClosed = json.optBoolean("hideResultsUntilClosed", false)
            )
        } catch (_: Exception) {
            null
        }
    }
}
