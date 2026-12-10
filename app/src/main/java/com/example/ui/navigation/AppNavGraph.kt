package com.example.ui.navigation

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.NavType
import com.example.data.BotGameLink
import com.example.miniapp.MiniAppGameContext
import com.example.ui.*
import com.example.ui.channel.*
import com.example.ui.group.*
import com.example.ui.auth.AuthViewModel
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotGameItem
import com.example.ui.botapi.BotFatherViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/**
 * Type-safe central route constants for KuoteX Messenger navigation.
 */
object AppDestinations {
    const val SPLASH = "splash"
    const val AUTH = "auth"
    const val REGISTER = "register"
    const val TWO_FACTOR = "2fa"
    const val CHAT_LIST = "chat_list"
    const val ARCHIVED_CHATS = "archived_chats"
    const val ARCHIVE_SETTINGS = "archive_settings"
    const val DISCOVER_BOTS = "discover_bots"
    const val CONTACTS = "contacts"
    const val CALLS = "calls"
    const val SETTINGS = "settings"
    const val DATABASE_DIAGNOSTICS = "database_diagnostics"
    const val SETTINGS_DEVELOPER_STATS = "settings/developer_stats"
    const val SETTINGS_DEVELOPER_DEBUG = "settings/developer_debug"
    const val SETTINGS_REMOTE_CONFIG = "settings/remote_config"
    const val SETTINGS_ACCOUNTS = "settings/accounts"
    const val SETTINGS_PROFILE = "settings/profile?highlightId={highlightId}"
    const val SETTINGS_GENERAL = "settings/general?highlightId={highlightId}"
    const val SETTINGS_STORAGE = "settings/storage?highlightId={highlightId}"
    const val SETTINGS_STORAGE_MEMORY = "settings/storage/memory"
    const val SETTINGS_STORAGE_NETWORK = "settings/storage/network"
    const val SETTINGS_THEMES = "settings/themes?highlightId={highlightId}"
    const val SETTINGS_SECURITY = "settings/security?highlightId={highlightId}"
    const val SETTINGS_TWO_STEP = "settings/two_step"
    const val SETTINGS_PASSCODE = "settings/passcode"
    const val SETTINGS_EMAIL = "settings/email"
    const val SETTINGS_VERIFY_EMAIL = "settings/verify_email"
    const val SETTINGS_DEVICES = "settings/devices?highlightId={highlightId}"
    const val SETTINGS_BLOCKED_USERS = "settings/blocked_users"
    const val SETTINGS_LANGUAGE = "settings/language?highlightId={highlightId}"
    const val SETTINGS_BATTERY = "settings/battery?highlightId={highlightId}"
    const val SETTINGS_FOLDERS = "settings/folders"
    const val SETTINGS_FOLDER_EDIT = "settings/folders/edit?folderId={folderId}"
    fun folderEditRoute(folderId: String? = null) = if (folderId != null) "settings/folders/edit?folderId=$folderId" else "settings/folders/edit"
    const val SETTINGS_PRIVACY = "settings/privacy/{title}"
    const val SETTINGS_PRIVACY_RULE = "settings/privacy/rule/{ruleKey}"
    const val SETTINGS_PRIVACY_EXCEPTIONS = "settings/privacy/exceptions/{ruleKey}/{mode}"
    const val SETTINGS_PRIVACY_WEBSITES = "settings/privacy/websites"
    const val SETTINGS_STICKERS_EMOJI = "settings/stickers_emoji"
    const val SETTINGS_EMOJI_PACKS = "settings/stickers_emoji/emoji_packs"
    const val SETTINGS_QUICK_REACTION = "settings/stickers_emoji/quick_reaction"
    const val CHAT = "chat/{chatId}"
    const val CHAT_TARGET_PICKER = "chat_target_picker/{mode}"
    const val CALL = "call/{chatId}?isVideo={isVideo}"
    const val SANDBOX = "sandbox/{botId}"
    const val BROADCAST = "broadcast"
    const val BROADCAST_STREAM = "broadcast/{streamId}"
    const val BOT_DASHBOARD = "dashboard/{botId}"
    const val MINI_APP = "mini_app/{botId}?url={url}&directLinkId={directLinkId}&sourceChatId={sourceChatId}"
    const val BOT_GAME = "bot_game/{botId}/{gameShortName}?chatId={chatId}&messageId={messageId}&inlineMessageId={inlineMessageId}&gameUrl={gameUrl}&gameTitle={gameTitle}"
    const val MY_PROFILE = "my_profile"
    const val PROFILE = "profile/{chatId}"
    const val GIFTS_MARKETPLACE = "gifts_marketplace?userId={userId}&userName={userName}"
    const val COLLECTIBLE_COLLECTION = "collectible_collection/{collectionId}?userId={userId}&userName={userName}"
    const val GROUP_ADMIN = "group_admin/{chatId}"
    const val CHANNEL_ADMIN = "channel_admin/{chatId}"
    const val CHANNEL_ADMIN_TYPE = "channel_admin/{chatId}/type"
    const val CHANNEL_ADMIN_DISCUSSION = "channel_admin/{chatId}/discussion"
    const val CHANNEL_ADMIN_ADMINS = "channel_admin/{chatId}/admins"
    const val CHANNEL_ADMIN_RIGHTS = "channel_admin/{chatId}/admins/{userId}/rights"
    const val CHANNEL_ADMIN_SUBSCRIBERS = "channel_admin/{chatId}/subscribers"
    const val CHANNEL_ADMIN_REACTIONS = "channel_admin/{chatId}/reactions"
    const val CHANNEL_ADMIN_BLACKLIST = "channel_admin/{chatId}/blacklist"
    const val CHANNEL_ADMIN_STATS = "channel_admin/{chatId}/stats"
    const val CHANNEL_ADMIN_RECENT_ACTIONS = "channel_admin/{chatId}/recent_actions"
    const val CHANNEL_ADMIN_GREETING = "channel_admin/{chatId}/greeting"
    const val CHANNEL_ADMIN_DIRECT_MESSAGES = "channel_admin/{chatId}/direct_messages"
    const val CHANNEL_ADMIN_DM_INBOX = "channel_admin/{chatId}/dm_inbox"
    const val CHANNEL_DIRECT_MESSAGES = "channel_direct_messages/{channelId}?subscriberId={subscriberId}&adminMode={adminMode}"
    const val CHANNEL_APPEARANCE = "channel_appearance/{chatId}"
    const val CHANNEL_BOOST = "channel_boost/{chatId}"
    const val CHANNEL_POST_COMMENTS = "channel_post_comments/{channelId}/{postId}"
    const val BUY_STARS = "buy_stars"
    const val GROUP_INVITE_LINKS = "group/{chatId}/invite_links"
    const val GROUP_NEW_INVITE_LINK = "group/{chatId}/invite_links/new"
    const val GROUP_ADD_MEMBERS = "group/{chatId}/add_members"
    const val GROUP_JOIN_REQUESTS = "group/{chatId}/join_requests"

    // Route Helper Builders
    fun chat(chatId: String) = "chat/$chatId"
    fun chatTargetPicker(mode: String) = "chat_target_picker/$mode"
    fun call(chatId: String, isVideo: Boolean = false) = "call/$chatId?isVideo=$isVideo"
    fun sandbox(botId: String) = "sandbox/$botId"
    fun dashboard(botId: String) = "dashboard/$botId"
    fun miniApp(botId: String, url: String, directLinkId: String? = null, sourceChatId: String? = null) = buildString {
        append("mini_app/${android.net.Uri.encode(botId)}?url=${android.net.Uri.encode(url)}")
        directLinkId?.let { append("&directLinkId=${android.net.Uri.encode(it)}") }
        sourceChatId?.let { append("&sourceChatId=${android.net.Uri.encode(it)}") }
    }
    fun botGame(
        botId: String,
        gameShortName: String,
        chatId: String? = null,
        messageId: String? = null,
        inlineMessageId: String? = null,
        gameUrl: String? = null,
        gameTitle: String? = null
    ): String {
        val route = "bot_game/${Uri.encode(botId)}/${Uri.encode(gameShortName)}"
        val query = listOf(
            "chatId" to chatId,
            "messageId" to messageId,
            "inlineMessageId" to inlineMessageId,
            "gameUrl" to gameUrl,
            "gameTitle" to gameTitle
        )
            .mapNotNull { (key, value) -> value?.takeIf { it.isNotBlank() }?.let { "$key=${Uri.encode(it)}" } }
            .joinToString("&")
        return if (query.isBlank()) route else "$route?$query"
    }
    fun broadcast(streamId: String? = null) = if (streamId != null) "broadcast/$streamId" else "broadcast"
    fun profile(chatId: String) = "profile/$chatId"
    fun giftsMarketplace(userId: String? = null, userName: String? = null): String {
        return if (userId != null) {
            val encId = android.net.Uri.encode(userId)
            val encName = android.net.Uri.encode(userName ?: "")
            "gifts_marketplace?userId=$encId&userName=$encName"
        } else {
            "gifts_marketplace"
        }
    }
    fun collectibleCollection(collectionId: String, userId: String? = null, userName: String? = null): String {
        val encCol = android.net.Uri.encode(collectionId)
        val encId = userId?.let { android.net.Uri.encode(it) } ?: ""
        val encName = userName?.let { android.net.Uri.encode(it) } ?: ""
        return "collectible_collection/$encCol?userId=$encId&userName=$encName"
    }
    fun groupAdmin(chatId: String) = "group_admin/$chatId"
    fun channelAdmin(chatId: String) = "channel_admin/$chatId"
    fun channelAdminType(chatId: String) = "channel_admin/$chatId/type"
    fun channelAdminDiscussion(chatId: String) = "channel_admin/$chatId/discussion"
    fun channelAdminAdmins(chatId: String) = "channel_admin/$chatId/admins"
    fun channelAdminRights(chatId: String, userId: String) = "channel_admin/$chatId/admins/$userId/rights"
    fun channelAdminSubscribers(chatId: String) = "channel_admin/$chatId/subscribers"
    fun channelAdminReactions(chatId: String) = "channel_admin/$chatId/reactions"
    fun channelAdminBlacklist(chatId: String) = "channel_admin/$chatId/blacklist"
    fun channelAdminStats(chatId: String) = "channel_admin/$chatId/stats"
    fun channelAdminRecentActions(chatId: String) = "channel_admin/$chatId/recent_actions"
    fun channelAdminGreeting(chatId: String) = "channel_admin/$chatId/greeting"
    fun channelAdminDirectMessages(chatId: String) = "channel_admin/$chatId/direct_messages"
    fun channelAdminDmInbox(chatId: String) = "channel_admin/$chatId/dm_inbox"
    fun channelDirectMessages(
        channelId: String,
        subscriberId: String? = null,
        adminMode: Boolean = false
    ): String {
        val sub = subscriberId.orEmpty()
        return "channel_direct_messages/$channelId?subscriberId=$sub&adminMode=$adminMode"
    }
    fun channelAppearance(chatId: String) = "channel_appearance/$chatId"
    fun channelBoost(chatId: String) = "channel_boost/$chatId"
    fun channelPostComments(channelId: String, postId: String) = "channel_post_comments/$channelId/$postId"
    fun buyStars() = BUY_STARS
    fun groupInviteLinks(chatId: String) = "group/$chatId/invite_links"
    fun groupNewInviteLink(chatId: String) = "group/$chatId/invite_links/new"
    fun groupAddMembers(chatId: String) = "group/$chatId/add_members"
    fun groupJoinRequests(chatId: String) = "group/$chatId/join_requests"
    fun privacy(title: String) = "settings/privacy/$title"
    fun privacyRule(ruleKey: String) = "settings/privacy/rule/$ruleKey"
    fun privacyExceptions(ruleKey: String, mode: String) = "settings/privacy/exceptions/$ruleKey/$mode"
    fun settingsProfile(highlightId: String? = null) = if (highlightId != null) "settings/profile?highlightId=$highlightId" else "settings/profile"
    fun settingsGeneral(highlightId: String? = null) = if (highlightId != null) "settings/general?highlightId=$highlightId" else "settings/general"
    fun settingsStorage(highlightId: String? = null) = if (highlightId != null) "settings/storage?highlightId=$highlightId" else "settings/storage"
    fun settingsThemes(highlightId: String? = null) = if (highlightId != null) "settings/themes?highlightId=$highlightId" else "settings/themes"
    fun settingsSecurity(highlightId: String? = null) = if (highlightId != null) "settings/security?highlightId=$highlightId" else "settings/security"
    fun settingsDevices(highlightId: String? = null) = if (highlightId != null) "settings/devices?highlightId=$highlightId" else "settings/devices"
    fun settingsLanguage(highlightId: String? = null) = if (highlightId != null) "settings/language?highlightId=$highlightId" else "settings/language"
    fun settingsBattery(highlightId: String? = null) = if (highlightId != null) "settings/battery?highlightId=$highlightId" else "settings/battery"
    fun settingsFolders() = "settings/folders"
    fun settingsFolderEdit(folderId: String? = null) = if (folderId != null) "settings/folders/edit?folderId=$folderId" else "settings/folders/edit"
}

/**
 * Dedicated Authentication Navigation Graph with isolated Koin AuthViewModel scope.
 */
@Composable
fun AuthNavGraph(
    rootNavController: NavHostController = rememberNavController(),
    appViewModel: AppViewModel = koinViewModel(),
    accounts: List<UserAccount>,
    requires2FA: String?,
    isAddingAccount: Boolean,
    onAuthSuccess: (String) -> Unit
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    DisposableEffect(rootNavController) {
        val listener = NavController.OnDestinationChangedListener { _, _, _ ->
            focusManager.clearFocus()
        }
        rootNavController.addOnDestinationChangedListener(listener)
        onDispose {
            rootNavController.removeOnDestinationChangedListener(listener)
        }
    }

    val resolveAccountAndFinish: (String) -> Unit = { userIdentifier ->
        appViewModel.clearAddingAccount()
        val accountId = accounts.find {
            it.id == userIdentifier ||
            it.username.equals(userIdentifier, ignoreCase = true) ||
            it.username.equals("@$userIdentifier", ignoreCase = true) ||
            it.displayName.equals(userIdentifier, ignoreCase = true) ||
            it.phoneNumber == userIdentifier
        }?.id ?: userIdentifier
        appViewModel.switchAccount(accountId)
        onAuthSuccess(accountId)
    }

    var selectedLanguageCode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("ru") }

    Box(modifier = Modifier.fillMaxSize()) {
        com.example.ui.auth.LuxuryAuthBackdrop()

        NavHost(
            navController = rootNavController,
            startDestination = if (requires2FA != null) AppDestinations.TWO_FACTOR else AppDestinations.AUTH,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(
                route = AppDestinations.AUTH,
                enterTransition = { fadeIn(tween(240)) },
                exitTransition = { fadeOut(tween(180)) }
            ) {
                LoginScreen(
                    accounts = accounts,
                    viewModel = appViewModel,
                    forceManualLogin = isAddingAccount,
                    onLoginSuccess = resolveAccountAndFinish,
                    onNavigateToRegister = {
                        rootNavController.navigate(AppDestinations.REGISTER) {
                            launchSingleTop = true
                        }
                    },
                    showBackdrop = false,
                    languageCode = selectedLanguageCode,
                    onLanguageChange = { selectedLanguageCode = it }
                )
            }
            composable(
                route = AppDestinations.REGISTER,
                enterTransition = { fadeIn(tween(240)) },
                exitTransition = { fadeOut(tween(180)) }
            ) {
                RegistrationScreen(
                    viewModel = appViewModel,
                    onRegisterSuccess = resolveAccountAndFinish,
                    onNavigateToLogin = { rootNavController.popBackStack() },
                    showBackdrop = false,
                    languageCode = selectedLanguageCode,
                    onLanguageChange = { selectedLanguageCode = it }
                )
            }
            composable(AppDestinations.TWO_FACTOR) {
                LuxuryTwoFactorAuthScreen(
                    onVerify = { appViewModel.verify2FA(it) },
                    onCancel = { appViewModel.cancel2FA() },
                    languageCode = selectedLanguageCode
                )
            }
        }
    }
}

/**
 * Centralized Authenticated Application Navigation Graph.
 * Ensures each screen retrieves its required ViewModel using the koinViewModel delegate.
 */
private val NavForwardEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val NavBackEasing = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MainAppNavGraph(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    viewModel: AppViewModel = koinViewModel(),
    isStoryExpanded: Boolean = false,
    onStoryExpandedChange: (Boolean) -> Unit = {},
    isSearchCollapsed: Boolean = false,
    onSearchCollapsedChange: (Boolean) -> Unit = {},
    storiesProgress: Float = 0f,
    onStoriesProgressChange: (Float) -> Unit = {},
    requestSearchFocus: Boolean = false,
    onSearchFocusHandled: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onCreateGroupClick: () -> Unit = {},
    onCreateChannelClick: () -> Unit = {}
) {
    NavHost(
        navController = navController,
        startDestination = AppDestinations.CHAT_LIST,
        modifier = modifier,
        enterTransition = {
            slideInHorizontally(
                animationSpec = tween(durationMillis = 250, easing = NavForwardEasing)
            ) { fullWidth -> (fullWidth * 0.90f).toInt() } +
                fadeIn(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing))
        },
        exitTransition = {
            slideOutHorizontally(
                animationSpec = tween(durationMillis = 250, easing = NavForwardEasing)
            ) { fullWidth -> -(fullWidth * 0.20f).toInt() } +
                scaleOut(
                    targetScale = 0.96f,
                    animationSpec = tween(durationMillis = 250, easing = NavForwardEasing)
                ) +
                fadeOut(animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing))
        },
        popEnterTransition = {
            slideInHorizontally(
                animationSpec = tween(durationMillis = 250, easing = NavBackEasing)
            ) { fullWidth -> -(fullWidth * 0.20f).toInt() } +
                scaleIn(
                    initialScale = 0.96f,
                    animationSpec = tween(durationMillis = 250, easing = NavBackEasing)
                ) +
                fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
        },
        popExitTransition = {
            slideOutHorizontally(
                animationSpec = tween(durationMillis = 240, easing = NavBackEasing)
            ) { fullWidth -> fullWidth } +
                fadeOut(
                    animationSpec = tween(
                        durationMillis = 180,
                        delayMillis = 45,
                        easing = FastOutLinearInEasing
                    )
                )
        }
    ) {
        composable(AppDestinations.CHAT_LIST) {
            ChatListScreen(
                viewModel = viewModel,
                navController = navController,
                isStoryExpanded = isStoryExpanded,
                onStoryExpandedChange = onStoryExpandedChange,
                isSearchCollapsed = isSearchCollapsed,
                onSearchCollapsedChange = onSearchCollapsedChange,
                storiesProgress = storiesProgress,
                onStoriesProgressChange = onStoriesProgressChange,
                requestSearchFocus = requestSearchFocus,
                onSearchFocusHandled = onSearchFocusHandled,
                onOpenDrawer = onOpenDrawer,
                onCreateGroupClick = onCreateGroupClick,
                onCreateChannelClick = onCreateChannelClick
            )
        }
        composable(AppDestinations.ARCHIVED_CHATS) {
            ArchivedChatsScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.ARCHIVE_SETTINGS) {
            ArchiveSettingsScreen(navController = navController)
        }
        composable(AppDestinations.DISCOVER_BOTS) {
            DiscoverBotsScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.CONTACTS) {
            ContactsScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.CALLS) {
            CallsListScreen(navController = navController)
        }
        composable(AppDestinations.SETTINGS) {
            SettingsMenuScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.DATABASE_DIAGNOSTICS) {
            DatabaseDiagnosticScreen()
        }
        composable(AppDestinations.SETTINGS_DEVELOPER_STATS) {
            DeveloperStatsScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_DEVELOPER_DEBUG) {
            DeveloperAnalyticsDebugScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_REMOTE_CONFIG) {
            RemoteConfigScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_ACCOUNTS) {
            SettingsAccountsScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_PROFILE,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            val accountViewModel: AccountViewModel = koinViewModel()
            AccountScreen(
                onBack = { navController.popBackStack() },
                appViewModel = viewModel,
                viewModel = accountViewModel
            )
        }
        composable(
            route = AppDestinations.SETTINGS_GENERAL,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            SettingsGeneralScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_STORAGE,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            SettingsStorageScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_STORAGE_MEMORY) {
            StorageUsageScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_STORAGE_NETWORK) {
            NetworkUsageScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_THEMES,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            SettingsThemesScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_SECURITY,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            com.example.ui.privacy.PrivacySecurityMainScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_TWO_STEP) {
            TwoStepVerificationScreen(navController = navController)
        }
        composable(AppDestinations.SETTINGS_PASSCODE) {
            PasscodeLockScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_EMAIL) {
            LoginEmailScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_VERIFY_EMAIL) {
            VerifyEmailScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_DEVICES,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            DevicesScreen(navController = navController)
        }
        composable(AppDestinations.SETTINGS_BLOCKED_USERS) {
            BlockedUsersScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_LANGUAGE,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            SettingsLanguageScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_BATTERY,
            arguments = listOf(navArgument("highlightId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val highlightId = backStackEntry.arguments?.getString("highlightId")
            LaunchedEffect(highlightId) { viewModel.setHighlightEvent(highlightId) }
            SettingsBatterySaverScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_PRIVACY) { backStackEntry ->
            val title = backStackEntry.arguments?.getString("title") ?: ""
            val mappedKey = when (title) {
                "Группы и каналы", "Groups and Channels", "Приглашения" -> com.example.ui.privacy.PrivacyRuleKey.INVITES
                "Phone Number", "Номер телефона" -> com.example.ui.privacy.PrivacyRuleKey.PHONE_NUMBER
                "Last Seen", "Время захода" -> com.example.ui.privacy.PrivacyRuleKey.LAST_SEEN
                "Profile Photos", "Фотографии профиля" -> com.example.ui.privacy.PrivacyRuleKey.PROFILE_PHOTOS
                "Calls", "Звонки" -> com.example.ui.privacy.PrivacyRuleKey.CALLS
                else -> com.example.ui.privacy.PrivacyRuleKey.PHONE_NUMBER
            }
            com.example.ui.privacy.PrivacyRuleDetailScreen(
                ruleKey = mappedKey,
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_PRIVACY_RULE,
            arguments = listOf(navArgument("ruleKey") { type = NavType.StringType })
        ) { backStackEntry ->
            val key = com.example.ui.privacy.PrivacyRuleKey.fromRouteKey(
                backStackEntry.arguments?.getString("ruleKey")
            )
            com.example.ui.privacy.PrivacyRuleDetailScreen(
                ruleKey = key,
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_PRIVACY_EXCEPTIONS,
            arguments = listOf(
                navArgument("ruleKey") { type = NavType.StringType },
                navArgument("mode") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val key = com.example.ui.privacy.PrivacyRuleKey.fromRouteKey(
                backStackEntry.arguments?.getString("ruleKey")
            )
            val mode = com.example.ui.privacy.ExceptionPickerMode.fromArg(
                backStackEntry.arguments?.getString("mode")
            )
            com.example.ui.privacy.PrivacyExceptionsPickerScreen(
                ruleKey = key,
                mode = mode,
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.SETTINGS_PRIVACY_WEBSITES) {
            com.example.ui.privacy.AuthorizedWebsitesScreen(navController = navController)
        }
        composable(AppDestinations.SETTINGS_FOLDERS) {
            com.example.ui.folders.ChatFoldersScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(
            route = AppDestinations.SETTINGS_FOLDER_EDIT,
            arguments = listOf(navArgument("folderId") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val folderId = backStackEntry.arguments?.getString("folderId")
            com.example.ui.folders.ChatFolderEditScreen(
                viewModel = viewModel,
                navController = navController,
                folderId = folderId
            )
        }
        composable(AppDestinations.SETTINGS_STICKERS_EMOJI) {
            com.example.ui.media.StickersAndEmojiScreen(
                navController = navController,
                onOpenEmojiPacks = { navController.navigate(AppDestinations.SETTINGS_EMOJI_PACKS) },
                onOpenQuickReaction = { navController.navigate(AppDestinations.SETTINGS_QUICK_REACTION) }
            )
        }
        composable(AppDestinations.SETTINGS_EMOJI_PACKS) {
            com.example.ui.media.EmojiPacksSettingsScreen(navController = navController)
        }
        composable(AppDestinations.SETTINGS_QUICK_REACTION) {
            com.example.ui.media.QuickReactionSettingsScreen(navController = navController)
        }
        composable(AppDestinations.CHAT) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this@composable) {
                    ChatScreen(
                        viewModel = viewModel,
                        chatId = chatId,
                        navController = navController,
                        onPlayBotGame = { botId, gameShortName, sourceChatId, messageId, inlineMessageId, gameUrl, gameTitle ->
                            navController.navigateSafe(
                                AppDestinations.botGame(botId, gameShortName, sourceChatId, messageId, inlineMessageId, gameUrl, gameTitle)
                            )
                        }
                    )
                }
            }
        }
        composable(
            route = AppDestinations.CHAT_TARGET_PICKER,
            arguments = listOf(navArgument("mode") { type = NavType.StringType })
        ) { backStackEntry ->
            val mode = backStackEntry.arguments?.getString("mode") ?: "forward"
            com.example.ui.components.ChatTargetPickerScreen(
                viewModel = viewModel,
                navController = navController,
                mode = mode
            )
        }
        composable(
            route = AppDestinations.CALL,
            arguments = listOf(
                navArgument("isVideo") {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            val isVideo = backStackEntry.arguments?.getBoolean("isVideo") ?: false
            if (chatId != null) {
                CallScreen(
                    viewModel = viewModel,
                    chatId = chatId,
                    isVideo = isVideo,
                    navController = navController
                )
            }
        }
        composable(AppDestinations.SANDBOX) { backStackEntry ->
            val botId = backStackEntry.arguments?.getString("botId")
            if (botId != null) {
                SandboxScreen(
                    viewModel = viewModel,
                    botId = botId,
                    navController = navController
                )
            }
        }
        composable(AppDestinations.MY_PROFILE) {
            MyProfileScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.BROADCAST) {
            BroadcastScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.BROADCAST_STREAM) { backStackEntry ->
            val streamId = backStackEntry.arguments?.getString("streamId")
            BroadcastScreen(
                viewModel = viewModel,
                navController = navController,
                targetStreamId = streamId
            )
        }
        composable(AppDestinations.BOT_DASHBOARD) { backStackEntry ->
            val botId = backStackEntry.arguments?.getString("botId")
            if (botId != null) {
                BotDashboardScreen(
                    botId = botId,
                    navController = navController
                )
            }
        }
        composable(
            route = AppDestinations.MINI_APP,
            arguments = listOf(
                navArgument("botId") { type = NavType.StringType },
                navArgument("url") { type = NavType.StringType },
                navArgument("directLinkId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("sourceChatId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val botId = backStackEntry.arguments?.getString("botId").orEmpty()
            val url = backStackEntry.arguments?.getString("url")
            val directLinkId = backStackEntry.arguments?.getString("directLinkId")
            val sourceChatId = backStackEntry.arguments?.getString("sourceChatId") ?: botId
            if (!url.isNullOrBlank()) {
                val activeAccount = viewModel.activeAccount.collectAsState().value
                val context = androidx.compose.ui.platform.LocalContext.current
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                WebAppScreen(
                    url = url,
                    initData = "bot_id=$botId",
                    botId = botId,
                    activeAccount = activeAccount,
                    chatId = sourceChatId,
                    directLinkId = directLinkId,
                    onSendData = { payload ->
                        if (botId.isNotBlank()) {
                            viewModel.sendMessage(botId, activeAccount?.id ?: "", payload, null, null)
                        }
                    },
                    onOpenBotProfile = {
                        if (botId.isNotBlank()) {
                            navController.navigateSafe(AppDestinations.profile(botId))
                        }
                    },
                    onOpenTelegramLink = { rawLink ->
                        val normalized = rawLink.trim()
                        BotGameLink.parse(normalized, allowRelative = true)?.let { game ->
                            navController.navigateSafe(AppDestinations.botGame(game.botUsername, game.gameShortName, sourceChatId))
                            return@WebAppScreen
                        }
                        val link = com.example.data.MiniAppLink.parse(normalized, allowRelative = true)
                        val targetBot = link?.let { com.example.ui.botapi.BotRegistry.getBot(it.botUsername) }
                        if (link != null && targetBot != null) {
                            val target = (targetBot as? com.example.ui.botapi.CustomBot)?.let { link.resolve(it) }
                            if (target != null) {
                                navController.navigateSafe(AppDestinations.miniApp(targetBot.id, target.url, target.directLinkId, sourceChatId))
                                return@WebAppScreen
                            }
                            viewModel.addBot(Chat(id = targetBot.id, title = targetBot.name, isBot = true, lastMessage = ""))
                            navController.popBackStack()
                            navController.navigateSafe(AppDestinations.chat(targetBot.id))
                        } else {
                            val resolvedUri = if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
                                normalized
                            } else {
                                "https://t.me/${normalized.trimStart('/')}"
                            }
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(resolvedUri))
                                )
                            }
                        }
                    },
                    onSwitchInlineQuery = { query ->
                        val inlineDraft = if (botId.isNotBlank()) "@${botId.removePrefix("@")} $query".trim() else query
                        if (inlineDraft.isNotBlank()) {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(inlineDraft))
                            android.widget.Toast.makeText(context, "Inline-запрос скопирован: $inlineDraft", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    onClose = { navController.popBackStack() }
                )
            }
        }
        composable(
            route = AppDestinations.BOT_GAME,
            arguments = listOf(
                navArgument("botId") { type = NavType.StringType },
                navArgument("gameShortName") { type = NavType.StringType }
            ) + listOf("chatId", "messageId", "inlineMessageId", "gameUrl", "gameTitle").map { argument ->
                navArgument(argument) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            }
        ) { entry ->
            val args = entry.arguments
            val botId = args?.getString("botId").orEmpty()
            val shortName = args?.getString("gameShortName").orEmpty()
            val activeAccount by viewModel.activeAccount.collectAsState()
            val game = activeAccount?.let { account ->
                MiniAppGameContext(
                    botId = botId,
                    userId = account.id,
                    chatId = args?.getString("chatId"),
                    messageId = args?.getString("messageId"),
                    inlineMessageId = args?.getString("inlineMessageId"),
                    gameShortName = shortName,
                    gameUrl = args?.getString("gameUrl"),
                    gameTitle = args?.getString("gameTitle")
                )
            }
            var definition by remember(game) { mutableStateOf<BotGameItem?>(null) }
            var loaded by remember(game) { mutableStateOf(false) }
            LaunchedEffect(game) {
                definition = game?.let { viewModel.resolveBotGame(it) }
                loaded = true
            }
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val gameUrl = definition?.gameUrl?.let(BotFatherProtocol::validateGameUrl)
            when {
                game != null && gameUrl != null -> WebAppScreen(
                    url = gameUrl,
                    initData = "",
                    botId = botId,
                    activeAccount = activeAccount,
                    chatId = game.chatId.orEmpty(),
                    gameContext = game,
                    gameTitle = definition?.title,
                    onGameScore = viewModel::setBotGameScore,
                    onShareGameScore = { launchedGame ->
                        scope.launch {
                            val score = viewModel.readBotGameScore(launchedGame)
                            if (score == null) {
                                Toast.makeText(context, "Сначала сыграйте и сохраните результат", Toast.LENGTH_SHORT).show()
                                return@launch
                            }
                            val link = BotGameLink(launchedGame.botId, launchedGame.gameShortName).toUrl()
                            val title = definition?.title ?: launchedGame.gameShortName
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "$title · $score\n$link")
                            }
                            context.startActivity(Intent.createChooser(share, null))
                        }
                    },
                    onClose = { navController.popBackStack() }
                )
                else -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (loaded) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Игра недоступна")
                                TextButton(onClick = { navController.popBackStack() }) { Text("Назад") }
                            }
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
        composable(AppDestinations.PROFILE) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                val chats = viewModel.chats.value
                val chat = chats.find { it.id == chatId }
                val activeAccount = viewModel.activeAccount.collectAsState().value
                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this@composable) {
                    if (chat?.isBot == true) {
                        BotProfileScreen(
                            viewModel = viewModel,
                            chatId = chatId,
                            navController = navController
                        )
                    } else if (chat?.isChannel == true || chat?.isGroup == true) {
                        ChannelProfileScreen(
                            viewModel = viewModel,
                            chatId = chatId,
                            navController = navController
                        )
                    } else if (activeAccount != null && (chatId == activeAccount.id || chatId == activeAccount.username)) {
                        MyProfileScreen(
                            viewModel = viewModel,
                            navController = navController
                        )
                    } else {
                        ProfileScreen(
                            viewModel = viewModel,
                            chatId = chatId,
                            navController = navController
                        )
                    }
                }
            }
        }
        composable(
            route = AppDestinations.GIFTS_MARKETPLACE,
            arguments = listOf(
                navArgument("userId") { nullable = true; defaultValue = null },
                navArgument("userName") { nullable = true; defaultValue = null }
            )
        ) { backStackEntry ->
            val targetUserId = backStackEntry.arguments?.getString("userId")?.takeIf { it.isNotBlank() }?.let {
                runCatching { android.net.Uri.decode(it) }.getOrDefault(it)
            }
            val targetUserName = backStackEntry.arguments?.getString("userName")?.takeIf { it.isNotBlank() }?.let {
                runCatching { android.net.Uri.decode(it) }.getOrDefault(it)
            }
            com.example.ui.gifts.GiftMarketplaceScreen(
                viewModel = viewModel,
                navController = navController,
                targetUserId = targetUserId,
                targetUserName = targetUserName
            )
        }
        composable(
            route = AppDestinations.COLLECTIBLE_COLLECTION,
            arguments = listOf(
                navArgument("collectionId") { type = NavType.StringType },
                navArgument("userId") { nullable = true; defaultValue = null },
                navArgument("userName") { nullable = true; defaultValue = null }
            )
        ) { backStackEntry ->
            val collectionId = backStackEntry.arguments?.getString("collectionId")?.let {
                runCatching { android.net.Uri.decode(it) }.getOrDefault(it)
            }.orEmpty()
            val targetUserId = backStackEntry.arguments?.getString("userId")?.takeIf { it.isNotBlank() }?.let {
                runCatching { android.net.Uri.decode(it) }.getOrDefault(it)
            }
            val targetUserName = backStackEntry.arguments?.getString("userName")?.takeIf { it.isNotBlank() }?.let {
                runCatching { android.net.Uri.decode(it) }.getOrDefault(it)
            }
            com.example.ui.gifts.CollectibleCollectionScreen(
                viewModel = viewModel,
                navController = navController,
                collectionId = collectionId,
                targetUserId = targetUserId,
                targetUserName = targetUserName
            )
        }
        composable(AppDestinations.GROUP_ADMIN) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this@composable) {
                    ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                        ChannelGroupAdminScreen(
                            viewModel = viewModel,
                            chatId = chatId,
                            navController = navController
                        )
                    }
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this@composable) {
                    ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                        ChannelGroupAdminScreen(
                            viewModel = viewModel,
                            chatId = chatId,
                            navController = navController
                        )
                    }
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_TYPE) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelTypeAdminScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_DISCUSSION) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelDiscussionAdminScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_ADMINS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelAdminsScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_RIGHTS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            val userId = backStackEntry.arguments?.getString("userId")
            if (chatId != null && userId != null) {
                ChannelAdminGuard(
                    viewModel = viewModel,
                    chatId = chatId,
                    navController = navController,
                    requireFullAdminRights = true
                ) { _, _, _ ->
                    ChannelAdminRightsScreen(
                        viewModel = viewModel,
                        chatId = chatId,
                        targetUserId = userId,
                        navController = navController
                    )
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_SUBSCRIBERS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelSubscribersScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_REACTIONS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelReactionsAdminScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_BLACKLIST) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelBlacklistScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_STATS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelStatsScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_RECENT_ACTIONS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelRecentActionsScreen(chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_GREETING) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelGreetingScreen(viewModel = viewModel, chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_DIRECT_MESSAGES) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelDirectMessagesScreen(chatId = chatId, navController = navController)
                }
            }
        }
        composable(AppDestinations.CHANNEL_ADMIN_DM_INBOX) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    ChannelAdminDirectInboxScreen(
                        viewModel = viewModel,
                        channelId = chatId,
                        navController = navController
                    )
                }
            }
        }
        composable(
            route = AppDestinations.CHANNEL_DIRECT_MESSAGES,
            arguments = listOf(
                navArgument("subscriberId") { nullable = true; defaultValue = null },
                navArgument("adminMode") { type = NavType.BoolType; defaultValue = false }
            )
        ) { backStackEntry ->
            val channelId = backStackEntry.arguments?.getString("channelId")
            val subscriberId = backStackEntry.arguments?.getString("subscriberId")?.takeIf { it.isNotBlank() }
            val adminMode = backStackEntry.arguments?.getBoolean("adminMode") ?: false
            if (channelId != null) {
                ChannelDirectMessagesChatScreen(
                    viewModel = viewModel,
                    channelId = channelId,
                    subscriberId = subscriberId,
                    isAdminInboxView = adminMode,
                    navController = navController
                )
            }
        }
        composable(AppDestinations.BUY_STARS) {
            com.example.ui.stars.BuyStarsScreen(
                viewModel = viewModel,
                navController = navController
            )
        }
        composable(AppDestinations.CHANNEL_APPEARANCE) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this@composable) {
                    ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                        ChannelAppearanceScreen(
                            viewModel = viewModel,
                            chatId = chatId,
                            navController = navController
                        )
                    }
                }
            }
        }
        composable(AppDestinations.CHANNEL_BOOST) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this@composable) {
                    ChannelBoostScreen(
                        viewModel = viewModel,
                        chatId = chatId,
                        navController = navController
                    )
                }
            }
        }
        composable(AppDestinations.CHANNEL_POST_COMMENTS) { backStackEntry ->
            val channelId = backStackEntry.arguments?.getString("channelId")
            val postId = backStackEntry.arguments?.getString("postId")
            if (channelId != null && postId != null) {
                ChannelPostCommentsScreen(
                    viewModel = viewModel,
                    channelId = channelId,
                    postId = postId,
                    navController = navController
                )
            }
        }
        composable(AppDestinations.GROUP_INVITE_LINKS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    GroupInviteLinksScreen(
                        viewModel = viewModel,
                        chatId = chatId,
                        navController = navController
                    )
                }
            }
        }
        composable(AppDestinations.GROUP_NEW_INVITE_LINK) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    GroupNewInviteLinkScreen(
                        viewModel = viewModel,
                        chatId = chatId,
                        navController = navController
                    )
                }
            }
        }
        composable(AppDestinations.GROUP_ADD_MEMBERS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    GroupAddMembersScreen(
                        viewModel = viewModel,
                        chatId = chatId,
                        navController = navController
                    )
                }
            }
        }
        composable(AppDestinations.GROUP_JOIN_REQUESTS) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId")
            if (chatId != null) {
                ChannelAdminGuard(viewModel = viewModel, chatId = chatId, navController = navController) { _, _, _ ->
                    GroupJoinRequestsScreen(
                        viewModel = viewModel,
                        chatId = chatId,
                        navController = navController
                    )
                }
            }
        }
    }
}
