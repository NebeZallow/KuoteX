package com.example.ui.privacy

import org.json.JSONArray
import org.json.JSONObject

enum class PrivacyRuleKey(
    val routeKey: String,
    val title: String,
    val headerQuestion: String,
    val useShowHideLabels: Boolean = false,
    val isPremiumStarred: Boolean = false,
    val supportsCategories: List<PrivacyCategory> = emptyList(),
    val footerWhenEveryone: String = "",
    val footerWhenContacts: String = "",
    val footerWhenNobody: String = "",
    val exceptionsFooter: String = "Вы можете добавить пользователей или целые группы в список исключений из настроек выше."
) {
    PHONE_NUMBER(
        routeKey = "phone",
        title = "Номер телефона",
        headerQuestion = "Кто видит мой номер телефона?",
        supportsCategories = listOf(PrivacyCategory.PREMIUM_SUBSCRIBERS, PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Все пользователи смогут видеть Ваш номер телефона в профиле.",
        footerWhenContacts = "Пользователи, которые уже знают Ваш номер и сохранили его в телефонную книгу, будут видеть его и в KuoteX.",
        footerWhenNobody = "Пользователи, которые сохранили Ваш номер в телефонную книгу, будут видеть его в KuoteX, только если Вы добавили их в контакты."
    ),
    LAST_SEEN(
        routeKey = "last_seen",
        title = "Время захода",
        headerQuestion = "Кто видит время моего последнего захода?",
        useShowHideLabels = true,
        supportsCategories = listOf(PrivacyCategory.PREMIUM_SUBSCRIBERS),
        footerWhenEveryone = "Без подписки Premium Вы не будете видеть появление в сети и время последнего захода пользователей, от которых скрыли свои. Вместо точного времени будет видно примерное значение (недавно, на этой неделе, в этом месяце).",
        footerWhenContacts = "Без подписки Premium Вы не будете видеть появление в сети и время последнего захода пользователей, от которых скрыли свои. Вместо точного времени будет видно примерное значение (недавно, на этой неделе, в этом месяце).",
        footerWhenNobody = "Без подписки Premium Вы не будете видеть появление в сети и время последнего захода пользователей, от которых скрыли свои. Вместо точного времени будет видно примерное значение (недавно, на этой неделе, в этом месяце)."
    ),
    PROFILE_PHOTOS(
        routeKey = "profile_photos",
        title = "Фотографии профиля",
        headerQuestion = "Кто видит фото в моём профиле?",
        useShowHideLabels = true,
        supportsCategories = listOf(PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Вы можете выбрать, кому доступен просмотр фотографии в Вашем профиле.",
        footerWhenContacts = "Вы можете выбрать, кому доступен просмотр фотографии в Вашем профиле.",
        footerWhenNobody = "Вы можете выбрать, кому доступен просмотр фотографии в Вашем профиле.",
        exceptionsFooter = "Вы можете добавить пользователей или целые группы, которые не будут видеть фотографию в Вашем профиле."
    ),
    FORWARDS(
        routeKey = "forwards",
        title = "Пересылка сообщений",
        headerQuestion = "Кто может ссылаться на мой аккаунт при пересылке сообщений?",
        supportsCategories = listOf(PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "При пересылке Ваших сообщений в другой чат в них будет отображаться ссылка на Ваш аккаунт.",
        footerWhenContacts = "Только Ваши контакты смогут сохранять ссылку на Ваш аккаунт при пересылке сообщений.",
        footerWhenNobody = "В отправленных Вами сообщениях не будет ссылки на Ваш аккаунт, если переслать их в другой чат."
    ),
    CALLS(
        routeKey = "calls",
        title = "Звонки",
        headerQuestion = "Кто может мне звонить?",
        supportsCategories = listOf(PrivacyCategory.PREMIUM_SUBSCRIBERS, PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Вы можете ограничить круг лиц, которые могут Вам звонить.",
        footerWhenContacts = "Вы можете ограничить круг лиц, которые могут Вам звонить.",
        footerWhenNobody = "Вы можете ограничить круг лиц, которые могут Вам звонить.",
        exceptionsFooter = "Этим пользователям будет разрешено или запрещено звонить Вам независимо от настроек выше."
    ),
    PEER_TO_PEER(
        routeKey = "peer_to_peer",
        title = "Peer-to-Peer",
        headerQuestion = "Использовать peer-to-peer для звонков",
        supportsCategories = listOf(PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Если выключить peer-to-peer, все звонки будут идти через серверы KuoteX. Собеседник не сможет узнать Ваш IP-адрес, но качество звука и видео может ухудшиться.",
        footerWhenContacts = "Если выключить peer-to-peer, все звонки будут идти через серверы KuoteX. Собеседник не сможет узнать Ваш IP-адрес, но качество звука и видео может ухудшиться.",
        footerWhenNobody = "Все звонки идут через серверы KuoteX. Ваш IP-адрес полностью скрыт от собеседников.",
        exceptionsFooter = "Звонки через Peer-to-Peer будут использоваться или не использоваться для этих пользователей независимо от настроек выше."
    ),
    VOICE_MESSAGES(
        routeKey = "voice",
        title = "Голосовые сообщения",
        headerQuestion = "Кто может отправлять мне голосовые и видеосообщения?",
        isPremiumStarred = true,
        supportsCategories = listOf(PrivacyCategory.PREMIUM_SUBSCRIBERS),
        footerWhenEveryone = "Вы можете выбрать, от кого получать голосовые и видеосообщения.",
        footerWhenContacts = "Только контакты и пользователи из списка разрешённых смогут отправлять Вам голосовые и видеосообщения.",
        footerWhenNobody = "Никто не сможет отправлять Вам голосовые и видеосообщения, кроме исключений."
    ),
    MESSAGES(
        routeKey = "messages",
        title = "Сообщения",
        headerQuestion = "Кто может отправлять мне сообщения?",
        isPremiumStarred = true,
        footerWhenEveryone = "Вы можете запретить входящие сообщения от пользователей, которых нет в Вашем списке контактов и которым Вы не писали сами.",
        footerWhenContacts = "Вы можете запретить входящие сообщения от пользователей, которых нет в Вашем списке контактов и которым Вы не писали сами.",
        footerWhenNobody = "Цена используется для демонстрации платных сообщений."
    ),
    BIRTHDAY(
        routeKey = "birthday",
        title = "День рождения",
        headerQuestion = "Кто видит мой день рождения?",
        supportsCategories = listOf(PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Вы можете выбрать, кому доступен просмотр дня рождения в Вашем профиле.",
        footerWhenContacts = "Вы можете выбрать, кому доступен просмотр дня рождения в Вашем профиле.",
        footerWhenNobody = "Вы можете выбрать, кому доступен просмотр дня рождения в Вашем профиле."
    ),
    GIFTS(
        routeKey = "gifts",
        title = "Подарки",
        headerQuestion = "Подарки от кого будут по умолчанию отображаться в профиле?",
        supportsCategories = listOf(PrivacyCategory.MINI_APPS_AND_BOTS, PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Вы можете выбрать круг лиц, подарки от которых будут отображаться в Вашем профиле без дополнительного подтверждения.",
        footerWhenContacts = "Вы можете выбрать круг лиц, подарки от которых будут отображаться в Вашем профиле без дополнительного подтверждения.",
        footerWhenNobody = "Вы можете выбрать круг лиц, подарки от которых будут отображаться в Вашем профиле без дополнительного подтверждения."
    ),
    BIO(
        routeKey = "bio",
        title = "О себе",
        headerQuestion = "Кто видит мой раздел «О себе»?",
        useShowHideLabels = true,
        supportsCategories = listOf(PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Вы можете добавить пользователей или целые группы, которые не будут видеть Ваш раздел «О себе».",
        footerWhenContacts = "Вы можете выбрать, кому доступен просмотр раздела «О себе» в Вашем профиле.",
        footerWhenNobody = "Вы можете выбрать, кому доступен просмотр раздела «О себе» в Вашем профиле.",
        exceptionsFooter = "Вы можете выбрать, кому доступен просмотр раздела «О себе» в Вашем профиле."
    ),
    SAVED_MUSIC(
        routeKey = "saved_music",
        title = "Сохранённая музыка",
        headerQuestion = "Кто видит мою сохранённую музыку?",
        useShowHideLabels = true,
        supportsCategories = listOf(PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Вы можете добавить пользователей или целые группы, которые не будут видеть музыку в Вашем профиле.",
        footerWhenContacts = "Вы можете выбрать, кому доступен просмотр сохранённой музыки в Вашем профиле.",
        footerWhenNobody = "Вы можете выбрать, кому доступен просмотр сохранённой музыки в Вашем профиле.",
        exceptionsFooter = "Вы можете выбрать, кому доступен просмотр сохранённой музыки в Вашем профиле."
    ),
    INVITES(
        routeKey = "invites",
        title = "Приглашения",
        headerQuestion = "Кто может приглашать меня?",
        supportsCategories = listOf(PrivacyCategory.PREMIUM_SUBSCRIBERS, PrivacyCategory.ARCHIVED),
        footerWhenEveryone = "Вы можете выбрать, кому разрешаете приглашать Вас в группы и каналы.",
        footerWhenContacts = "Вы можете выбрать, кому разрешаете приглашать Вас в группы и каналы.",
        footerWhenNobody = "Вы можете выбрать, кому разрешаете приглашать Вас в группы и каналы.",
        exceptionsFooter = "Этим пользователям будет разрешено или запрещено добавлять Вас в группы и каналы независимо от настроек выше."
    );

    companion object {
        val mainListKeys: List<PrivacyRuleKey> = listOf(
            PHONE_NUMBER,
            LAST_SEEN,
            PROFILE_PHOTOS,
            FORWARDS,
            CALLS,
            VOICE_MESSAGES,
            MESSAGES,
            BIRTHDAY,
            GIFTS,
            BIO,
            SAVED_MUSIC,
            INVITES
        )

        fun fromRouteKey(key: String?): PrivacyRuleKey {
            return entries.firstOrNull { it.routeKey == key } ?: PHONE_NUMBER
        }
    }
}

enum class PrivacyAudience(val code: String, val label: String) {
    EVERYONE("everyone", "Все"),
    CONTACTS("contacts", "Контакты"),
    NOBODY("nobody", "Никто");

    companion object {
        fun fromCode(code: String?): PrivacyAudience =
            entries.firstOrNull { it.code == code } ?: EVERYONE
    }
}

enum class FindByPhoneMode(val code: String, val label: String) {
    EVERYONE("everyone", "Все"),
    CONTACTS("contacts", "Контакты");

    companion object {
        fun fromCode(code: String?): FindByPhoneMode =
            entries.firstOrNull { it.code == code } ?: EVERYONE
    }
}

enum class MessagePrivacyMode(val code: String, val label: String, val summaryLabel: String) {
    EVERYONE("everyone", "Все", "Все"),
    CONTACTS_AND_PREMIUM("contacts_premium", "Контакты и Premium-подписчики", "Контакты"),
    PAID_STARS("paid_stars", "Сообщения за звёзды", "За звёзды");

    companion object {
        fun fromCode(code: String?): MessagePrivacyMode =
            entries.firstOrNull { it.code == code } ?: EVERYONE
    }
}

enum class PrivacyCategory(
    val code: String,
    val title: String,
    val subtitle: String,
    val shortChipLabel: String
) {
    MINI_APPS_AND_BOTS(
        code = "mini_apps_bots",
        title = "Мини-приложения и боты",
        subtitle = "все боты",
        shortChipLabel = "Мини-приложения"
    ),
    PREMIUM_SUBSCRIBERS(
        code = "premium_subscribers",
        title = "Premium-подписчики",
        subtitle = "все пользователи с KuoteX Premium",
        shortChipLabel = "Premium-подпис..."
    ),
    ARCHIVED(
        code = "archived",
        title = "Архивированные",
        subtitle = "чаты в архиве",
        shortChipLabel = "Архивирова..."
    );

    companion object {
        fun fromCode(code: String?): PrivacyCategory? =
            entries.firstOrNull { it.code == code }
    }
}

enum class MapPreviewProvider(val code: String, val label: String) {
    KUOTEX("kuotex", "KuoteX"),
    GOOGLE("google", "Google"),
    NONE("none", "Не использовать");

    companion object {
        fun fromCode(code: String?): MapPreviewProvider =
            entries.firstOrNull { it.code == code } ?: NONE
    }
}

enum class InactiveAccountPeriod(val months: Int, val label: String) {
    ONE_MONTH(1, "1 месяц"),
    THREE_MONTHS(3, "3 месяца"),
    SIX_MONTHS(6, "6 месяцев"),
    TWELVE_MONTHS(12, "12 месяцев"),
    EIGHTEEN_MONTHS(18, "18 месяцев"),
    TWENTY_FOUR_MONTHS(24, "24 месяца");

    companion object {
        fun fromMonths(months: Int): InactiveAccountPeriod =
            entries.firstOrNull { it.months == months } ?: TWENTY_FOUR_MONTHS
    }
}

data class PrivacyExceptionSet(
    val userIds: Set<String> = emptySet(),
    val categories: Set<PrivacyCategory> = emptySet()
) {
    val totalCount: Int get() = userIds.size + categories.size
    val isEmpty: Boolean get() = totalCount == 0

    fun formatValueLabel(emptyLabel: String = "Добавить"): String {
        if (isEmpty) return emptyLabel
        if (userIds.isEmpty() && categories.size == 1) {
            return categories.first().shortChipLabel
        }
        val count = userIds.size
        if (categories.isNotEmpty() && count == 0) {
            return "${categories.size} кат."
        }
        val mod100 = count % 100
        val mod10 = count % 10
        val word = if (mod100 in 11..14) "человек"
        else when (mod10) {
            1 -> "человек"
            2, 3, 4 -> "человека"
            else -> "человек"
        }
        return if (categories.isEmpty()) {
            "$count $word"
        } else {
            "$count $word, +${categories.size}"
        }
    }
}

data class GiftsPrivacyConfig(
    val showGiftIconInChats: Boolean = true,
    val allowRare: Boolean = true,
    val allowCommon: Boolean = true,
    val allowUnique: Boolean = true,
    val allowFromChannels: Boolean = true,
    val allowPremium: Boolean = true
)

data class PrivacyRuleConfig(
    val audience: PrivacyAudience = PrivacyAudience.EVERYONE,
    val alwaysAllow: PrivacyExceptionSet = PrivacyExceptionSet(),
    val alwaysDisallow: PrivacyExceptionSet = PrivacyExceptionSet(),
    val findByPhoneMode: FindByPhoneMode = FindByPhoneMode.EVERYONE,
    val hideReadTime: Boolean = true,
    val publicProfilePhotoUri: String? = null,
    val messageMode: MessagePrivacyMode = MessagePrivacyMode.EVERYONE,
    val messageStarsPrice: Int = 10,
    val giftsConfig: GiftsPrivacyConfig = GiftsPrivacyConfig()
) {
    fun showAlwaysAllowRow(ruleKey: PrivacyRuleKey): Boolean {
        if (ruleKey == PrivacyRuleKey.MESSAGES) return false
        return audience != PrivacyAudience.EVERYONE
    }

    fun showAlwaysDisallowRow(ruleKey: PrivacyRuleKey): Boolean {
        if (ruleKey == PrivacyRuleKey.MESSAGES) return false
        return audience != PrivacyAudience.NOBODY
    }

    fun mainScreenSummary(ruleKey: PrivacyRuleKey): String {
        if (ruleKey == PrivacyRuleKey.MESSAGES) {
            return messageMode.summaryLabel
        }
        val baseLabel = if (ruleKey == PrivacyRuleKey.PEER_TO_PEER && audience == PrivacyAudience.NOBODY) {
            "Не использовать"
        } else {
            audience.label
        }
        val plus = if (showAlwaysAllowRow(ruleKey)) alwaysAllow.totalCount else 0
        val minus = if (showAlwaysDisallowRow(ruleKey)) alwaysDisallow.totalCount else 0
        return when {
            plus > 0 && minus > 0 -> "$baseLabel (+$plus, -$minus)"
            plus > 0 -> "$baseLabel (+$plus)"
            minus > 0 -> "$baseLabel (-$minus)"
            else -> baseLabel
        }
    }
}

data class AuthorizedWebsite(
    val id: String,
    val domain: String,
    val appName: String,
    val browserAndOs: String,
    val ipAndLocation: String,
    val dateLabel: String,
    val badgeColorHex: Long,
    val badgeSymbol: String
)

data class PrivacySettingsState(
    val rules: Map<PrivacyRuleKey, PrivacyRuleConfig> = defaultRules(),
    val inactiveAccountPeriod: InactiveAccountPeriod = InactiveAccountPeriod.TWENTY_FOUR_MONTHS,
    val authorizedWebsites: List<AuthorizedWebsite> = defaultAuthorizedWebsites(),
    val syncContacts: Boolean = true,
    val suggestPeopleInSearch: Boolean = true,
    val mapPreviewProvider: MapPreviewProvider = MapPreviewProvider.NONE,
    val secretChatLinkPreview: Boolean = false,
    val hasPremiumUnlocked: Boolean = true
) {
    fun rule(key: PrivacyRuleKey): PrivacyRuleConfig = rules[key] ?: PrivacyRuleConfig()

    companion object {
        fun defaultRules(): Map<PrivacyRuleKey, PrivacyRuleConfig> = mapOf(
            PrivacyRuleKey.PHONE_NUMBER to PrivacyRuleConfig(
                audience = PrivacyAudience.NOBODY,
                findByPhoneMode = FindByPhoneMode.EVERYONE
            ),
            PrivacyRuleKey.LAST_SEEN to PrivacyRuleConfig(
                audience = PrivacyAudience.NOBODY,
                hideReadTime = true
            ),
            PrivacyRuleKey.PROFILE_PHOTOS to PrivacyRuleConfig(audience = PrivacyAudience.EVERYONE),
            PrivacyRuleKey.FORWARDS to PrivacyRuleConfig(audience = PrivacyAudience.NOBODY),
            PrivacyRuleKey.CALLS to PrivacyRuleConfig(audience = PrivacyAudience.CONTACTS),
            PrivacyRuleKey.PEER_TO_PEER to PrivacyRuleConfig(audience = PrivacyAudience.CONTACTS),
            PrivacyRuleKey.VOICE_MESSAGES to PrivacyRuleConfig(audience = PrivacyAudience.EVERYONE),
            PrivacyRuleKey.MESSAGES to PrivacyRuleConfig(
                audience = PrivacyAudience.EVERYONE,
                messageMode = MessagePrivacyMode.EVERYONE
            ),
            PrivacyRuleKey.BIRTHDAY to PrivacyRuleConfig(audience = PrivacyAudience.CONTACTS),
            PrivacyRuleKey.GIFTS to PrivacyRuleConfig(
                audience = PrivacyAudience.EVERYONE,
                giftsConfig = GiftsPrivacyConfig()
            ),
            PrivacyRuleKey.BIO to PrivacyRuleConfig(audience = PrivacyAudience.EVERYONE),
            PrivacyRuleKey.SAVED_MUSIC to PrivacyRuleConfig(audience = PrivacyAudience.EVERYONE),
            PrivacyRuleKey.INVITES to PrivacyRuleConfig(audience = PrivacyAudience.NOBODY)
        )

        fun defaultAuthorizedWebsites(): List<AuthorizedWebsite> = listOf(
            AuthorizedWebsite(
                id = "site_aistat",
                domain = "www.ai-stat.ru",
                appName = "Ai Stat",
                browserAndOs = "Chrome 158, Windows",
                ipAndLocation = "31.76.249.7 — Frankfurt am Main, Germany",
                dateLabel = "27 нояб.",
                badgeColorHex = 0xFF1A2B4C,
                badgeSymbol = "A"
            ),
            AuthorizedWebsite(
                id = "site_abhibots",
                domain = "opus.abhibots.com",
                appName = "KuoteX Cloud Studio | Workspace",
                browserAndOs = "Chrome 158, Windows",
                ipAndLocation = "185.99.96.28 — Frankfurt am Main, Germany",
                dateLabel = "07 окт.",
                badgeColorHex = 0xFFD97757,
                badgeSymbol = "✳"
            )
        )
    }
}

object PrivacyStateJsonCodec {
    fun encode(state: PrivacySettingsState): String {
        val root = JSONObject()
        root.put("inactiveMonths", state.inactiveAccountPeriod.months)
        root.put("syncContacts", state.syncContacts)
        root.put("suggestPeopleInSearch", state.suggestPeopleInSearch)
        root.put("mapPreview", state.mapPreviewProvider.code)
        root.put("secretLinkPreview", state.secretChatLinkPreview)
        root.put("hasPremiumUnlocked", state.hasPremiumUnlocked)

        val rulesJson = JSONObject()
        PrivacyRuleKey.entries.forEach { key ->
            val cfg = state.rule(key)
            val ruleObj = JSONObject().apply {
                put("audience", cfg.audience.code)
                put("alwaysAllow", encodeExceptions(cfg.alwaysAllow))
                put("alwaysDisallow", encodeExceptions(cfg.alwaysDisallow))
                put("findByPhone", cfg.findByPhoneMode.code)
                put("hideReadTime", cfg.hideReadTime)
                if (!cfg.publicProfilePhotoUri.isNullOrBlank()) {
                    put("publicPhoto", cfg.publicProfilePhotoUri)
                }
                put("messageMode", cfg.messageMode.code)
                put("messageStarsPrice", cfg.messageStarsPrice)
                put("gifts", JSONObject().apply {
                    put("showIcon", cfg.giftsConfig.showGiftIconInChats)
                    put("rare", cfg.giftsConfig.allowRare)
                    put("common", cfg.giftsConfig.allowCommon)
                    put("unique", cfg.giftsConfig.allowUnique)
                    put("channels", cfg.giftsConfig.allowFromChannels)
                    put("premium", cfg.giftsConfig.allowPremium)
                })
            }
            rulesJson.put(key.routeKey, ruleObj)
        }
        root.put("rules", rulesJson)

        val sitesArray = JSONArray()
        state.authorizedWebsites.forEach { site ->
            sitesArray.put(JSONObject().apply {
                put("id", site.id)
                put("domain", site.domain)
                put("appName", site.appName)
                put("browserAndOs", site.browserAndOs)
                put("ipAndLocation", site.ipAndLocation)
                put("dateLabel", site.dateLabel)
                put("badgeColorHex", site.badgeColorHex)
                put("badgeSymbol", site.badgeSymbol)
            })
        }
        root.put("websites", sitesArray)
        return root.toString()
    }

    fun decode(raw: String?): PrivacySettingsState {
        if (raw.isNullOrBlank()) return PrivacySettingsState()
        return try {
            val root = JSONObject(raw)
            val defaults = PrivacySettingsState.defaultRules().toMutableMap()
            val rulesObj = root.optJSONObject("rules")
            if (rulesObj != null) {
                PrivacyRuleKey.entries.forEach { key ->
                    val r = rulesObj.optJSONObject(key.routeKey)
                    if (r != null) {
                        val giftsObj = r.optJSONObject("gifts")
                        defaults[key] = PrivacyRuleConfig(
                            audience = PrivacyAudience.fromCode(r.optString("audience", defaults[key]?.audience?.code ?: "everyone")),
                            alwaysAllow = decodeExceptions(r.optJSONObject("alwaysAllow")),
                            alwaysDisallow = decodeExceptions(r.optJSONObject("alwaysDisallow")),
                            findByPhoneMode = FindByPhoneMode.fromCode(r.optString("findByPhone", "everyone")),
                            hideReadTime = r.optBoolean("hideReadTime", true),
                            publicProfilePhotoUri = r.optString("publicPhoto", "").takeIf { it.isNotBlank() },
                            messageMode = MessagePrivacyMode.fromCode(r.optString("messageMode", "everyone")),
                            messageStarsPrice = r.optInt("messageStarsPrice", 10).coerceIn(1, 10000),
                            giftsConfig = if (giftsObj != null) {
                                GiftsPrivacyConfig(
                                    showGiftIconInChats = giftsObj.optBoolean("showIcon", true),
                                    allowRare = giftsObj.optBoolean("rare", true),
                                    allowCommon = giftsObj.optBoolean("common", true),
                                    allowUnique = giftsObj.optBoolean("unique", true),
                                    allowFromChannels = giftsObj.optBoolean("channels", true),
                                    allowPremium = giftsObj.optBoolean("premium", true)
                                )
                            } else {
                                GiftsPrivacyConfig()
                            }
                        )
                    }
                }
            }

            val websites = if (root.has("websites")) {
                val arr = root.optJSONArray("websites")
                buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            add(
                                AuthorizedWebsite(
                                    id = obj.optString("id"),
                                    domain = obj.optString("domain"),
                                    appName = obj.optString("appName"),
                                    browserAndOs = obj.optString("browserAndOs"),
                                    ipAndLocation = obj.optString("ipAndLocation"),
                                    dateLabel = obj.optString("dateLabel"),
                                    badgeColorHex = obj.optLong("badgeColorHex", 0xFF7B61FF),
                                    badgeSymbol = obj.optString("badgeSymbol", "•")
                                )
                            )
                        }
                    }
                }
            } else {
                PrivacySettingsState.defaultAuthorizedWebsites()
            }

            PrivacySettingsState(
                rules = defaults,
                inactiveAccountPeriod = InactiveAccountPeriod.fromMonths(root.optInt("inactiveMonths", 24)),
                authorizedWebsites = websites,
                syncContacts = root.optBoolean("syncContacts", true),
                suggestPeopleInSearch = root.optBoolean("suggestPeopleInSearch", true),
                mapPreviewProvider = MapPreviewProvider.fromCode(root.optString("mapPreview", "none")),
                secretChatLinkPreview = root.optBoolean("secretLinkPreview", false),
                hasPremiumUnlocked = root.optBoolean("hasPremiumUnlocked", true)
            )
        } catch (_: Exception) {
            PrivacySettingsState()
        }
    }

    private fun encodeExceptions(set: PrivacyExceptionSet): JSONObject = JSONObject().apply {
        put("users", JSONArray(set.userIds.toList()))
        put("categories", JSONArray(set.categories.map { it.code }))
    }

    private fun decodeExceptions(obj: JSONObject?): PrivacyExceptionSet {
        if (obj == null) return PrivacyExceptionSet()
        val users = mutableSetOf<String>()
        val cats = mutableSetOf<PrivacyCategory>()
        val uArr = obj.optJSONArray("users")
        if (uArr != null) {
            for (i in 0 until uArr.length()) {
                val id = uArr.optString(i)
                if (id.isNotBlank()) users.add(id)
            }
        }
        val cArr = obj.optJSONArray("categories")
        if (cArr != null) {
            for (i in 0 until cArr.length()) {
                PrivacyCategory.fromCode(cArr.optString(i))?.let { cats.add(it) }
            }
        }
        return PrivacyExceptionSet(userIds = users, categories = cats)
    }
}

internal fun PrivacyRuleConfig.audienceDocument(contacts: List<String>): Map<String, Any> {
    val allowed = alwaysAllow.userIds + if (audience == PrivacyAudience.CONTACTS) contacts else emptyList()
    val denied = alwaysDisallow.userIds
    return mapOf(
        "open" to (audience == PrivacyAudience.EVERYONE),
        "allow" to (allowed - denied).toList(),
        "deny" to denied.toList(),
        "allowVip" to (PrivacyCategory.PREMIUM_SUBSCRIBERS in alwaysAllow.categories),
        "denyVip" to (PrivacyCategory.PREMIUM_SUBSCRIBERS in alwaysDisallow.categories),
        "hideRead" to hideReadTime
    )
}

/** Resolve direct chat and group exclusions to account IDs before writing an audience. */
internal fun PrivacyRuleConfig.photoAudience(
    uid: String,
    chats: List<com.example.ui.Chat>,
    members: List<com.example.ui.GroupMember>
): PrivacyRuleConfig {
    val groups = members.groupBy { it.chatId }
    fun resolve(set: PrivacyExceptionSet): PrivacyExceptionSet {
        val archived = if (PrivacyCategory.ARCHIVED in set.categories) chats.filter { it.isArchived }.map { it.id }
            else emptyList()
        val ids = (set.userIds + archived).flatMap { id ->
            groups[id]?.map { it.userId } ?: listOf(
                com.example.data.repository.FirestoreChatRepositoryImpl.resolveOtherUserId(id, uid) ?: id
            )
        }.toSet()
        return set.copy(userIds = ids - uid)
    }
    return copy(alwaysAllow = resolve(alwaysAllow), alwaysDisallow = resolve(alwaysDisallow))
}
