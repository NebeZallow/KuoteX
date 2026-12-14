package com.example.data

import androidx.sqlite.db.SupportSQLiteDatabase

/** Signatures of the local catalog shipped through Room version 32. Never match by title alone. */
internal object LegacyDemoData {
    val accounts = mapOf(
        "123456789" to "@neo_hacker", "987654321" to "@synth_wave", "456789123" to "@cyber_punk",
        "u10" to "@durov", "u11" to "@alice_dev", "u12" to "@alex_kuotex", "u13" to "@elena_star",
        "u14" to "@john_crypto", "u15" to "@morpheus", "u16" to "@trinity"
    )

    private val groups = mapOf(
        "c1" to "KuoteX Coders", "g1" to "OpenAI Developers", "g2" to "Android Kotlin Developers",
        "g3" to "Cyber Security Hub", "g4" to "KuoteX Global Community", "g5" to "Compose UI Designers"
    )
    private val channels = mapOf(
        "c2" to "Cyberpunk Daily", "c5" to "Android News & Releases", "c6" to "KuoteX Official",
        "c7" to "Tech & AI Breakthroughs", "c8" to "Crypto Signals & Markets", "c9" to "Design & Aesthetics"
    )
    private val retiredBots = mapOf(
        "b4" to setOf("EchoBot", "Echo Bot"),
        "echo_bot" to setOf("Echo Bot", "Echo Assistant"),
        "shopbot" to setOf("Shop Bot"),
        "shop_bot" to setOf("Shop Bot")
    )
    private val placeholderBots = mapOf(
        "botfather" to "BotFather", "c3" to "SynthBot", "weather_bot" to "Weather Bot",
        "reminder_bot" to "Reminder Bot", "crypto_bot" to "Crypto Bot", "news_bot" to "News Bot",
        "kuotex_vip_bot" to "KuoteX VIP Bot"
    )

    // Room calls the migration inside its upgrade transaction before any account/chat flows subscribe.
    fun clean(db: SupportSQLiteDatabase) {
        val users = mutableSetOf<String>()
        db.query("SELECT id, username FROM accounts").use { rows ->
            while (rows.moveToNext()) {
                val uid = rows.getString(0)
                if (accounts[uid]?.equals(rows.getString(1), ignoreCase = true) == true) users += uid
            }
        }
        val remove = mutableSetOf<String>()
        val candidates = groups.keys + channels.keys + retiredBots.keys + placeholderBots.keys +
            "c4" + users + users.map { "dm_$it" }
        val args = candidates.toTypedArray()
        val params = args.joinToString { "?" }
        db.query(
            """SELECT id, title, isGroup, isChannel, isBot, lastMessageTimestamp
               FROM chats WHERE id IN ($params) AND isSecret = 0 AND id NOT IN (SELECT id FROM custom_bots)""",
            args
        ).use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getString(0)
                val title = rows.getString(1)
                val demo = when {
                    rows.getInt(2) != 0 -> groups[id] == title || (id == "c1" && title == "Neon Coders")
                    rows.getInt(3) != 0 -> channels[id] == title
                    rows.getInt(4) != 0 -> title in retiredBots[id].orEmpty() ||
                        (placeholderBots[id] == title && rows.getLong(5) == 0L && !hasHistory(db, id))
                    else -> (id == "c4" && title == "@trinity") || id.removePrefix("dm_") in users
                }
                if (demo) remove += id
            }
        }

        for (uid in users) {
            val key = arrayOf(uid)
            db.execSQL("DELETE FROM contacts WHERE id = ?", key)
            db.execSQL("DELETE FROM group_members WHERE userId = ?", key)
            db.execSQL("DELETE FROM group_join_requests WHERE userId = ?", key)
            db.execSQL("DELETE FROM user_privacy_rules WHERE userId = ?", key)
            db.execSQL("DELETE FROM user_ratings WHERE userId = ?", key)
            db.execSQL("DELETE FROM accounts WHERE id = ?", key)
        }
        for ((id, names) in retiredBots) {
            for (name in names) {
                db.execSQL(
                    """DELETE FROM group_members WHERE userId = ? AND userName = ? AND role = 'bot'
                       AND userId NOT IN (SELECT id FROM custom_bots)""", arrayOf(id, name)
                )
            }
        }
        for (id in remove) {
            val key = arrayOf(id)
            for (table in listOf("messages", "drafts", "queued_messages", "group_members", "group_invite_links", "group_join_requests")) {
                db.execSQL("DELETE FROM $table WHERE chatId = ?", key)
            }
            db.execSQL("DELETE FROM channel_post_comments WHERE channelId = ?", key)
            db.execSQL("UPDATE chats SET linkedChannelId = NULL WHERE linkedChannelId = ?", key)
            db.execSQL("UPDATE chats SET linkedDiscussionGroupId = NULL WHERE linkedDiscussionGroupId = ?", key)
            db.execSQL("DELETE FROM chats WHERE id = ?", key)
        }
    }

    private fun hasHistory(db: SupportSQLiteDatabase, id: String): Boolean =
        db.query(
            """SELECT EXISTS (SELECT 1 FROM messages WHERE chatId = ?)
               OR EXISTS (SELECT 1 FROM queued_messages WHERE chatId = ?)
               OR EXISTS (SELECT 1 FROM drafts WHERE chatId = ?)""",
            arrayOf(id, id, id)
        ).use { it.moveToFirst() && it.getInt(0) != 0 }
}
