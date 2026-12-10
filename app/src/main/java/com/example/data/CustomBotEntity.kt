package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.ui.botapi.BotCommand
import com.example.ui.botapi.BotGameItem
import com.example.ui.botapi.BotStats
import com.example.ui.botapi.BotWebApp
import com.example.ui.botapi.CodeSnapshot
import com.example.ui.botapi.Collaborator
import com.example.ui.botapi.CustomBot
import com.example.ui.botapi.LogEntry

@Entity(tableName = "custom_bots")
data class CustomBotEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val category: String,
    val longDescription: String,
    val commands: List<BotCommand>,
    val oauthToken: String?,
    val webhookUrl: String?,
    val rateLimit: Int,
    val code: String,
    val snapshots: MutableList<CodeSnapshot>,
    val collaborators: MutableList<Collaborator>,
    val stats: BotStats,
    val logs: MutableList<LogEntry>,
    val about: String,
    val botPicUri: String?,
    val descriptionPictureUri: String?,
    val keyboardLayoutConfig: String?,
    val customCommands: List<BotCommand>,
    val paymentProviderToken: String?,
    val paymentProviders: MutableMap<String, String>,
    val paymentsEnabled: Boolean,
    val domain: String?,
    val miniAppUrl: String?,
    val miniAppTitle: String?,
    val miniAppShortName: String?,
    val numericId: Long = 0L,
    val privacyPolicyUrl: String? = null,
    val isInlineEnabled: Boolean = false,
    val inlinePlaceholder: String? = null,
    val isInlineGeoEnabled: Boolean = false,
    val inlineFeedbackPercent: Int = 0,
    val allowGroups: Boolean = true,
    val privacyModeEnabled: Boolean = true,
    val businessModeEnabled: Boolean = false,
    val menuButtonText: String? = null,
    val menuButtonUrl: String? = null,
    val ownerUsername: String? = null,
    val webApps: MutableList<BotWebApp> = mutableListOf(),
    val games: MutableList<BotGameItem> = mutableListOf(),
    val monthlyActiveUsers: Int = 0,
    val extendedConfigJson: String? = null
) {
    fun toCustomBot(): CustomBot {
        return CustomBot(
            id = id,
            name = name,
            description = description,
            category = category,
            longDescription = longDescription,
            commands = commands,
            oauthToken = oauthToken,
            webhookUrl = webhookUrl,
            rateLimit = rateLimit,
            code = code,
            snapshots = snapshots.toMutableList(),
            collaborators = collaborators.toMutableList(),
            stats = stats.copy(),
            about = about,
            botPicUri = botPicUri,
            descriptionPictureUri = descriptionPictureUri,
            keyboardLayoutConfig = keyboardLayoutConfig,
            customCommands = customCommands.toList(),
            paymentProviderToken = paymentProviderToken,
            paymentsEnabled = paymentsEnabled,
            domain = domain,
            miniAppUrl = miniAppUrl,
            miniAppTitle = miniAppTitle,
            miniAppShortName = miniAppShortName,
            numericId = numericId,
            privacyPolicyUrl = privacyPolicyUrl,
            isInlineEnabled = isInlineEnabled,
            inlinePlaceholder = inlinePlaceholder,
            isInlineGeoEnabled = isInlineGeoEnabled,
            inlineFeedbackPercent = inlineFeedbackPercent,
            allowGroups = allowGroups,
            privacyModeEnabled = privacyModeEnabled,
            businessModeEnabled = businessModeEnabled,
            menuButtonText = menuButtonText,
            menuButtonUrl = menuButtonUrl,
            ownerUsername = ownerUsername,
            monthlyActiveUsers = monthlyActiveUsers,
            extendedConfigJson = extendedConfigJson
        ).apply {
            this.logs.clear()
            this.logs.addAll(this@CustomBotEntity.logs)
            this.paymentProviders.clear()
            this.paymentProviders.putAll(this@CustomBotEntity.paymentProviders)
            this.webApps.clear()
            this.webApps.addAll(this@CustomBotEntity.webApps)
            this.games.clear()
            this.games.addAll(this@CustomBotEntity.games)
        }
    }

    companion object {
        fun fromCustomBot(bot: CustomBot): CustomBotEntity {
            return CustomBotEntity(
                id = bot.id,
                name = bot.name,
                description = bot.description,
                category = bot.category,
                longDescription = bot.longDescription,
                commands = bot.commands.toList(),
                oauthToken = bot.oauthToken,
                webhookUrl = bot.webhookUrl,
                rateLimit = bot.rateLimit,
                code = bot.code,
                snapshots = bot.snapshots.toMutableList(),
                collaborators = bot.collaborators.toMutableList(),
                stats = bot.stats.copy(),
                logs = bot.logs.toMutableList(),
                about = bot.about,
                botPicUri = bot.botPicUri,
                descriptionPictureUri = bot.descriptionPictureUri,
                keyboardLayoutConfig = bot.keyboardLayoutConfig,
                customCommands = bot.customCommands.toList(),
                paymentProviderToken = bot.paymentProviderToken,
                paymentProviders = bot.paymentProviders.toMutableMap(),
                paymentsEnabled = bot.paymentsEnabled,
                domain = bot.domain,
                miniAppUrl = bot.miniAppUrl,
                miniAppTitle = bot.miniAppTitle,
                miniAppShortName = bot.miniAppShortName,
                numericId = bot.numericId,
                privacyPolicyUrl = bot.privacyPolicyUrl,
                isInlineEnabled = bot.isInlineEnabled,
                inlinePlaceholder = bot.inlinePlaceholder,
                isInlineGeoEnabled = bot.isInlineGeoEnabled,
                inlineFeedbackPercent = bot.inlineFeedbackPercent,
                allowGroups = bot.allowGroups,
                privacyModeEnabled = bot.privacyModeEnabled,
                businessModeEnabled = bot.businessModeEnabled,
                menuButtonText = bot.menuButtonText,
                menuButtonUrl = bot.menuButtonUrl,
                ownerUsername = bot.ownerUsername,
                webApps = bot.webApps.toMutableList(),
                games = bot.games.toMutableList(),
                monthlyActiveUsers = bot.monthlyActiveUsers,
                extendedConfigJson = bot.extendedConfigJson
            )
        }
    }
}
