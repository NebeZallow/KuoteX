package com.example.ui.privacy

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PrivacyModelsTest {

    @Test
    fun `main screen summary includes exception counts`() {
        val rule = PrivacyRuleConfig(
            audience = PrivacyAudience.NOBODY,
            alwaysAllow = PrivacyExceptionSet(userIds = setOf("u1", "u2", "u3", "u4", "u5", "u6", "u7", "u8")),
            alwaysDisallow = PrivacyExceptionSet(userIds = setOf("ignored"))
        )
        assertEquals("Никто (+8)", rule.mainScreenSummary(PrivacyRuleKey.PHONE_NUMBER))

        val contactsRule = PrivacyRuleConfig(
            audience = PrivacyAudience.CONTACTS,
            alwaysAllow = PrivacyExceptionSet(userIds = setOf("u1", "u2")),
            alwaysDisallow = PrivacyExceptionSet(userIds = setOf("u3"))
        )
        assertEquals("Контакты (+2, -1)", contactsRule.mainScreenSummary(PrivacyRuleKey.BIRTHDAY))

        val p2pNever = PrivacyRuleConfig(audience = PrivacyAudience.NOBODY)
        assertEquals("Не использовать", p2pNever.mainScreenSummary(PrivacyRuleKey.PEER_TO_PEER))
    }

    @Test
    fun `dynamic exception row visibility follows selected audience`() {
        val everyone = PrivacyRuleConfig(audience = PrivacyAudience.EVERYONE)
        assertFalse(everyone.showAlwaysAllowRow(PrivacyRuleKey.PHONE_NUMBER))
        assertTrue(everyone.showAlwaysDisallowRow(PrivacyRuleKey.PHONE_NUMBER))

        val contacts = PrivacyRuleConfig(audience = PrivacyAudience.CONTACTS)
        assertTrue(contacts.showAlwaysAllowRow(PrivacyRuleKey.LAST_SEEN))
        assertTrue(contacts.showAlwaysDisallowRow(PrivacyRuleKey.LAST_SEEN))

        val nobody = PrivacyRuleConfig(audience = PrivacyAudience.NOBODY)
        assertTrue(nobody.showAlwaysAllowRow(PrivacyRuleKey.INVITES))
        assertFalse(nobody.showAlwaysDisallowRow(PrivacyRuleKey.INVITES))

        assertFalse(contacts.showAlwaysAllowRow(PrivacyRuleKey.MESSAGES))
        assertFalse(contacts.showAlwaysDisallowRow(PrivacyRuleKey.MESSAGES))
    }

    @Test
    fun `exception value label formats users and single category`() {
        assertEquals("Добавить", PrivacyExceptionSet().formatValueLabel())
        assertEquals(
            "8 человек",
            PrivacyExceptionSet(userIds = (1..8).map { "u$it" }.toSet()).formatValueLabel()
        )
        assertEquals(
            "Мини-приложения",
            PrivacyExceptionSet(categories = setOf(PrivacyCategory.MINI_APPS_AND_BOTS)).formatValueLabel()
        )
        assertEquals(
            "Premium-подпис...",
            PrivacyExceptionSet(categories = setOf(PrivacyCategory.PREMIUM_SUBSCRIBERS)).formatValueLabel()
        )
    }

    @Test
    fun `json codec round trips full privacy settings state`() {
        val original = PrivacySettingsState(
            rules = PrivacySettingsState.defaultRules().toMutableMap().apply {
                put(
                    PrivacyRuleKey.PHONE_NUMBER,
                    PrivacyRuleConfig(
                        audience = PrivacyAudience.NOBODY,
                        findByPhoneMode = FindByPhoneMode.CONTACTS,
                        alwaysAllow = PrivacyExceptionSet(
                            userIds = setOf("u1", "u2"),
                            categories = setOf(PrivacyCategory.PREMIUM_SUBSCRIBERS)
                        )
                    )
                )
                put(
                    PrivacyRuleKey.GIFTS,
                    PrivacyRuleConfig(
                        audience = PrivacyAudience.CONTACTS,
                        giftsConfig = GiftsPrivacyConfig(
                            showGiftIconInChats = false,
                            allowRare = true,
                            allowCommon = false,
                            allowUnique = true,
                            allowFromChannels = false,
                            allowPremium = true
                        )
                    )
                )
                put(
                    PrivacyRuleKey.MESSAGES,
                    PrivacyRuleConfig(
                        messageMode = MessagePrivacyMode.PAID_STARS,
                        messageStarsPrice = 42
                    )
                )
            },
            inactiveAccountPeriod = InactiveAccountPeriod.TWELVE_MONTHS,
            authorizedWebsites = listOf(
                AuthorizedWebsite(
                    id = "site_1",
                    domain = "example.com",
                    appName = "Example",
                    browserAndOs = "Chrome 158, Linux",
                    ipAndLocation = "1.2.3.4 — Berlin, Germany",
                    dateLabel = "01 дек.",
                    badgeColorHex = 0xFF112233,
                    badgeSymbol = "E"
                )
            ),
            syncContacts = false,
            suggestPeopleInSearch = false,
            mapPreviewProvider = MapPreviewProvider.GOOGLE,
            secretChatLinkPreview = true,
            hasPremiumUnlocked = true
        )

        val encoded = PrivacyStateJsonCodec.encode(original)
        val decoded = PrivacyStateJsonCodec.decode(encoded)

        assertEquals(original, decoded)
    }
}
