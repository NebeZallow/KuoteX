package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets

class SecureDatabaseHelper private constructor(context: Context) {

    val database: AppDatabase

    init {
        val appContext = context.applicationContext
        val dbName = "messenger_database_encrypted"

        database = Room.databaseBuilder(
            appContext,
            AppDatabase::class.java,
            dbName
        )
            .openHelperFactory(LazyCipherOpenHelperFactory(appContext, dbName))
            .addMigrations(MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34)
            .fallbackToDestructiveMigration()
            .build()
    }

    private class LazyCipherOpenHelperFactory(
        private val appContext: Context,
        private val dbName: String
    ) : SupportSQLiteOpenHelper.Factory {
        override fun create(
            configuration: SupportSQLiteOpenHelper.Configuration
        ): SupportSQLiteOpenHelper {
            return LazyCipherOpenHelper(appContext, dbName, configuration)
        }
    }

    private class LazyCipherOpenHelper(
        private val appContext: Context,
        private val dbName: String,
        private val configuration: SupportSQLiteOpenHelper.Configuration
    ) : SupportSQLiteOpenHelper {
        private val lock = Any()

        @Volatile
        private var delegate: SupportSQLiteOpenHelper? = null
        private var pendingWalEnabled: Boolean? = null

        private fun getOrCreateDelegate(): SupportSQLiteOpenHelper {
            delegate?.let { return it }
            return synchronized(lock) {
                delegate?.let { return it }
                val created = try {
                    System.loadLibrary("sqlcipher")
                    val passphrase = CryptoManager.getDatabasePassphrase(appContext)
                    val byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(passphrase))
                    val passphraseBytes = ByteArray(byteBuffer.remaining()).also { byteBuffer.get(it) }
                    try {
                        DatabaseDiagnosticUtility.performStartupDiagnostics(appContext, dbName, passphrase)
                    } catch (_: Throwable) {
                        // Ignore diagnostic failures
                    }
                    SupportOpenHelperFactory(passphraseBytes).create(configuration)
                } catch (_: Throwable) {
                    FrameworkSQLiteOpenHelperFactory().create(configuration)
                }
                pendingWalEnabled?.let { created.setWriteAheadLoggingEnabled(it) }
                delegate = created
                created
            }
        }

        override val databaseName: String?
            get() = configuration.name

        override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
            synchronized(lock) {
                pendingWalEnabled = enabled
                delegate?.setWriteAheadLoggingEnabled(enabled)
            }
        }

        override val writableDatabase: SupportSQLiteDatabase
            get() = getOrCreateDelegate().writableDatabase

        override val readableDatabase: SupportSQLiteDatabase
            get() = getOrCreateDelegate().readableDatabase

        override fun close() {
            synchronized(lock) {
                delegate?.close()
            }
        }
    }

    companion object {
        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_ratings` (
                        `userId` TEXT NOT NULL,
                        `totalPoints` INTEGER NOT NULL,
                        `directGiftStarsPoints` INTEGER NOT NULL,
                        `marketAndPostsPoints` INTEGER NOT NULL,
                        `activityPoints` INTEGER NOT NULL,
                        `refundPenaltyPoints` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_invite_links` (
                        `id` TEXT NOT NULL,
                        `chatId` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `createdByUserId` TEXT NOT NULL,
                        `createdByName` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `expiresAt` INTEGER,
                        `maxUses` INTEGER,
                        `usageCount` INTEGER NOT NULL,
                        `requiresApproval` INTEGER NOT NULL,
                        `isPrimary` INTEGER NOT NULL,
                        `isRevoked` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_invite_links_chatId` ON `group_invite_links` (`chatId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_invite_links_url` ON `group_invite_links` (`url`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_join_requests` (
                        `id` TEXT NOT NULL,
                        `chatId` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `userName` TEXT NOT NULL,
                        `userAvatarUrl` TEXT NOT NULL,
                        `inviteLinkId` TEXT,
                        `inviteLinkLabel` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `requestedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_join_requests_chatId` ON `group_join_requests` (`chatId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_join_requests_userId` ON `group_join_requests` (`userId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_privacy_rules` (
                        `userId` TEXT NOT NULL,
                        `groupInvitePrivacy` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )
                    """.trimIndent()
                )

                db.execSQL("ALTER TABLE `messages` ADD COLUMN `senderIdentityId` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `senderIdentityType` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `senderDisplayName` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `senderAvatarUrl` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `senderCustomTag` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `senderEmojiStatus` TEXT")
            }
        }

        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `linkedDiscussionGroupId` TEXT")
                db.execSQL("ALTER TABLE `chats` ADD COLUMN `linkedChannelId` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `commentCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `mirroredGroupMessageId` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `channel_post_comments` (
                        `id` TEXT NOT NULL,
                        `channelId` TEXT NOT NULL,
                        `postId` TEXT NOT NULL,
                        `senderId` TEXT NOT NULL,
                        `senderName` TEXT NOT NULL,
                        `senderAvatarUrl` TEXT,
                        `isChannelIdentity` INTEGER NOT NULL,
                        `text` TEXT NOT NULL,
                        `mediaPath` TEXT,
                        `mediaType` TEXT,
                        `documentData` TEXT,
                        `replyToCommentId` TEXT,
                        `replyToAuthorName` TEXT,
                        `replyToSnippet` TEXT,
                        `mirroredGroupId` TEXT,
                        `mirroredGroupPostId` TEXT,
                        `mirroredGroupReplyId` TEXT,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channel_post_comments_channelId` ON `channel_post_comments` (`channelId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channel_post_comments_postId` ON `channel_post_comments` (`postId`)")
            }
        }

        val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `replyAuthorName` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `replySourceChatId` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `replySourceChatTitle` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `replyIsFragmentQuote` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `queued_messages` ADD COLUMN `replyAuthorName` TEXT")
                db.execSQL("ALTER TABLE `queued_messages` ADD COLUMN `replySourceChatId` TEXT")
                db.execSQL("ALTER TABLE `queued_messages` ADD COLUMN `replySourceChatTitle` TEXT")
                db.execSQL("ALTER TABLE `queued_messages` ADD COLUMN `replyIsFragmentQuote` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `numericId` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `privacyPolicyUrl` TEXT")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `isInlineEnabled` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `inlinePlaceholder` TEXT")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `isInlineGeoEnabled` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `inlineFeedbackPercent` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `allowGroups` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `privacyModeEnabled` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `businessModeEnabled` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `menuButtonText` TEXT")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `menuButtonUrl` TEXT")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `ownerUsername` TEXT")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `webApps` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `games` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `monthlyActiveUsers` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `custom_bots` ADD COLUMN `extendedConfigJson` TEXT")
            }
        }

        val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(db: SupportSQLiteDatabase) {
                LegacyDemoData.clean(db)
            }
        }

        val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `contacts` ADD COLUMN `note` TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var INSTANCE: SecureDatabaseHelper? = null

        fun getInstance(context: Context): SecureDatabaseHelper {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SecureDatabaseHelper(context).also { INSTANCE = it }
            }
        }
    }
}
