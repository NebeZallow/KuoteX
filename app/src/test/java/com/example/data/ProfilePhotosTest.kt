package com.example.data

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.ui.Chat
import com.example.ui.GroupMember
import com.example.ui.privacy.PrivacyRuleConfig
import com.example.ui.privacy.PrivacyExceptionSet
import com.example.ui.privacy.photoAudience
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.AccountViewModel
import com.example.ui.UserAccount
import com.example.ui.channel.extractChannelSharedMedia
import com.example.ui.formatBirthDateWithAge
import com.example.ui.parseDateComponents
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class ProfilePhotosTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val first = "https://firebasestorage.googleapis.com/v0/b/test/o/first.jpg?alt=media"
    private val second = "https://firebasestorage.googleapis.com/v0/b/test/o/second.jpg?alt=media"

    @Test
    fun railwayMessageKeepsRemotePhotoAndSpoilerWithoutSenderFilePaths() {
        val url = RailwayPhotos.DEFAULT_ORIGIN + "/v1/photos/" + "f".repeat(64)
        val local = org.json.JSONObject()
            .put("uri", url).put("localUri", "file:///cache/sender.jpg")
            .put("mimeType", "image/jpeg").put("isSpoiler", true).put("groupId", "batch")
        val outgoing = com.example.data.repository.chatAttachment("image", url, null, local.toString(), true)
        val shared = org.json.JSONObject(requireNotNull(outgoing.documentData))
        assertFalse(shared.has("localUri"))
        assertFalse(shared.has("storagePath"))
        assertEquals("batch", shared.getString("groupId"))
        assertTrue(shared.getBoolean("isSpoiler"))
        val incoming = com.example.data.repository.chatAttachment(
            "image", outgoing.mediaPath, null, outgoing.documentData, false
        )
        assertEquals(url, com.example.ui.components.resolveBestMediaUri(incoming.mediaPath, incoming.documentData))
    }

    @Test
    fun railwayUrlsAreImmutableAndOnlyTheConfiguredOriginIsCached() {
        val origin = apiBaseUrl("", com.example.BuildConfig.KUOTEX_API_BASE_URL.trim().ifEmpty { RailwayPhotos.DEFAULT_ORIGIN })
        val photo = "$origin/v1/photos/" + "a".repeat(64)
        assertTrue(RailwayPhotos.accepts(photo))
        assertFalse(RailwayPhotos.accepts(photo + "?token=x"))
        assertFalse(RailwayPhotos.accepts(photo.replace(origin, "$origin.invalid")))
        assertFalse(RailwayPhotos.accepts(photo.dropLast(1)))
        val file = ProfilePhotos.cacheFile(context, photo)
        file.writeBytes(byteArrayOf(1))
        try {
            assertEquals(Uri.fromFile(file).toString(), ProfilePhotos.model(context, photo))
            val next = photo.dropLast(1) + "b"
            assertEquals(next, ProfilePhotos.model(context, next))
        } finally {
            file.delete()
        }
    }

    @Test
    fun openingAnEmptyProfileDoesNotSeedCatalogGifts() = runBlocking {
        val gifts = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager
        assertTrue(gifts.observePinnedGifts("empty_user").first().isEmpty())
        assertTrue(gifts.pinnedGiftsMap.value["empty_user"].isNullOrEmpty())
        assertNull(gifts.userPinnedCollectible.value["empty_user"])
    }

    @Test
    fun receivedGiftsKeepTheirSenderUnlessAnonymous() {
        val gift = com.example.data.ecosystem.KuoteXUserGiftDoc(
            userGiftId = "received", receiverId = "owner", senderId = "sender",
            senderName = "Отправитель", senderAvatarUrl = first
        )
        val shown = com.example.ui.gifts.PinnedGift.fromUserGift(gift)
        assertEquals("received", shown.id)
        assertEquals("Отправитель", shown.senderName)
        val anonymous = com.example.ui.gifts.PinnedGift.fromUserGift(gift.copy(isAnonymous = true))
        assertEquals("Аноним", anonymous.senderName)
        assertTrue(anonymous.senderAvatarUrl.isEmpty())
    }

    @Test
    fun emptyAndOldAlbumsDoNotGeneratePictures() {
        val prefs = context.getSharedPreferences("kuotex_avatar_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("user_avatars_a", org.json.JSONArray(listOf(
            "https://picsum.photos/seed/user_a/800",
            "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=800",
            "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=800",
            second, first, second
        )).toString()).commit()
        assertEquals(listOf(first, second), AvatarStorageManager.getUserAvatarList(context, "a", first))
        assertTrue(AvatarStorageManager.getUserAvatarList(context, "b").isEmpty())
        assertEquals("", AvatarStorageManager.getAvatar(context, EntityType.CHANNEL, "empty"))
        assertTrue(extractChannelSharedMedia(emptyList(), "empty", "Test").isEmpty())
    }

    @Test
    fun afterRestartRemotePrimaryTakesPriorityOverLegacyFileAndCacheIsPerAccount() {
        val legacy = AvatarStorageManager.getAvatarFile(context, EntityType.ACCOUNT, "owner")
        legacy.writeBytes(byteArrayOf(1))
        try {
            AvatarStorageManager.cacheAlbum(context, "owner", listOf(second, first))
            val reopened = context.applicationContext
            assertEquals(listOf(second, first), AvatarStorageManager.getUserAvatarList(reopened, "owner", second))
            assertEquals(first, AvatarStorageManager.getAvatar(reopened, EntityType.ACCOUNT, "owner", first))
            assertTrue(AvatarStorageManager.getUserAvatarList(reopened, "stranger").isEmpty())
        } finally {
            legacy.delete()
        }
    }

    @Test
    fun publishedPhotoUsesAUniquePersistentFileAcrossReopening() {
        val a = ProfilePhotos.cacheFile(context, first)
        val b = ProfilePhotos.cacheFile(context, second)
        assertNotEquals(a, b)
        a.writeBytes(byteArrayOf(1, 2))
        b.writeBytes(byteArrayOf(3, 4))
        try {
            for (type in listOf(EntityType.GROUP, EntityType.CHANNEL, EntityType.ACCOUNT)) {
                assertEquals(Uri.fromFile(a).toString(), AvatarStorageManager.getAvatar(context, type, "abc", first))
                assertEquals(Uri.fromFile(b).toString(), AvatarStorageManager.getAvatar(context.applicationContext, type, "abc", second))
            }
            assertArrayEquals(byteArrayOf(1, 2), a.readBytes())
        } finally {
            a.delete()
            b.delete()
        }
    }

    @Test
    fun exceptionsUsePeerUidsAndGroupMembers() {
        val rule = PrivacyRuleConfig(alwaysDisallow = PrivacyExceptionSet(userIds = setOf("direct_me_other_user", "grp")))
        val result = rule.photoAudience(
            "me", listOf(Chat("grp", "Friends", isGroup = true, lastMessage = "")),
            listOf(GroupMember("grp", "member", "Member"), GroupMember("grp", "me", "Me"))
        )
        assertEquals(setOf("other_user", "member"), result.alwaysDisallow.userIds)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pickerImageIsConvertedToBoundedJpegWithoutOriginalUri() {
        val source = File.createTempFile("source-", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(1800, 900, Bitmap.Config.ARGB_8888)
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        val bytes = ProfilePhotos.prepareJpeg(context, Uri.fromFile(source))
        source.delete()
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(1280, decoded.width)
        assertEquals(640, decoded.height)
        decoded.recycle()
    }

    @Test
    fun editingFieldsCannotRestoreAnOldPhotoOrChangeTheVerifiedNumber() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.userDao()
            val account = UserAccount("alice", "@alice", "Alice", first, isActive = true, phoneNumber = "+10000000001")
            dao.insertAccount(account)
            dao.syncAvatar("alice", second)
            dao.updateProfileFields("alice", "@alice", "Alice", "Моя страница", "", "29 февр. 2004", "")
            val updated = dao.getActiveAccount().first()!!
            assertEquals(second, updated.profilePicUrl)
            assertEquals(account.phoneNumber, updated.phoneNumber)
            assertEquals("Моя страница", updated.bio)
            assertEquals("29 февр. 2004", updated.dateOfBirth)
            dao.updateProfileFields("alice", "@alice", "Alice", "", "", "", "")
            assertEquals(account.copy(profilePicUrl = second), dao.getActiveAccount().first())
        } finally {
            db.close()
        }
    }

    @Test
    fun switchingAccountsDoesNotKeepAnotherUsersFields() {
        val vm = AccountViewModel()
        vm.initialize(UserAccount("one", "@one", "One", "", bio = "Первый", dateOfBirth = "01.01.1990"))
        vm.initialize(UserAccount("two", "@two", "Two", ""))
        assertEquals("", vm.uiState.value.bio)
        assertEquals("", vm.uiState.value.birthDate)
        assertNull(parseDateComponents(""))
        val today = LocalDate.now()
        val date = today.minusYears(22).toString()
        assertTrue(formatBirthDateWithAge(date).endsWith("(22 года)"))
    }
}
