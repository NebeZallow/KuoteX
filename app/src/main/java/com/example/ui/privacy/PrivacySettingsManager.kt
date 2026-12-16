package com.example.ui.privacy

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ExceptionPickerMode(val routeArg: String) {
    ALWAYS_ALLOW("allow"),
    ALWAYS_DISALLOW("disallow");

    fun title(ruleKey: PrivacyRuleKey): String = when (this) {
        ALWAYS_ALLOW -> if (ruleKey.useShowHideLabels) "Всегда показывать" else "Всегда разрешать"
        ALWAYS_DISALLOW -> if (ruleKey.useShowHideLabels) "Всегда скрывать" else "Всегда запрещать"
    }

    companion object {
        fun fromArg(arg: String?): ExceptionPickerMode =
            if (arg == ALWAYS_DISALLOW.routeArg) ALWAYS_DISALLOW else ALWAYS_ALLOW
    }
}

object PrivacySettingsManager {
    private const val PREFS_NAME = "kuotex_privacy_settings_prefs"
    private const val KEY_STATE_PREFIX = "privacy_state_"

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var currentAccountId: String = "default"

    private val _state = MutableStateFlow(PrivacySettingsState())
    val state: StateFlow<PrivacySettingsState> = _state.asStateFlow()

    private val _activeDrafts = MutableStateFlow<Map<PrivacyRuleKey, PrivacyRuleConfig>>(emptyMap())
    val activeDrafts: StateFlow<Map<PrivacyRuleKey, PrivacyRuleConfig>> = _activeDrafts.asStateFlow()

    fun init(context: Context, accountId: String? = null) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        val targetId = accountId?.takeIf { it.isNotBlank() } ?: currentAccountId
        switchAccount(targetId)
    }

    fun switchAccount(accountId: String) {
        val cleanId = accountId.ifBlank { "default" }
        if (cleanId == currentAccountId && prefs != null && _state.value != PrivacySettingsState()) {
            return
        }
        currentAccountId = cleanId
        val raw = prefs?.getString("$KEY_STATE_PREFIX$cleanId", null)
        _state.value = PrivacyStateJsonCodec.decode(raw)
        _activeDrafts.value = emptyMap()
    }

    internal fun savedPhotoRule(context: Context, uid: String): PrivacyRuleConfig {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("$KEY_STATE_PREFIX$uid", null)
        return PrivacyStateJsonCodec.decode(raw).rule(PrivacyRuleKey.PROFILE_PHOTOS)
    }

    private fun persist(newState: PrivacySettingsState) {
        _state.value = newState
        prefs?.edit()?.putString("$KEY_STATE_PREFIX$currentAccountId", PrivacyStateJsonCodec.encode(newState))?.apply()
    }

    fun startOrGetDraft(ruleKey: PrivacyRuleKey): PrivacyRuleConfig {
        return _activeDrafts.value[ruleKey] ?: _state.value.rule(ruleKey)
    }

    fun updateDraft(ruleKey: PrivacyRuleKey, config: PrivacyRuleConfig) {
        _activeDrafts.update { current ->
            current.toMutableMap().apply { put(ruleKey, config) }
        }
    }

    fun discardDraft(ruleKey: PrivacyRuleKey) {
        _activeDrafts.update { current ->
            if (!current.containsKey(ruleKey)) current
            else current.toMutableMap().apply { remove(ruleKey) }
        }
    }

    fun commitDraft(ruleKey: PrivacyRuleKey) {
        val draft = _activeDrafts.value[ruleKey] ?: return
        saveRule(ruleKey, draft)
        discardDraft(ruleKey)
    }

    fun saveRule(ruleKey: PrivacyRuleKey, config: PrivacyRuleConfig) {
        val current = _state.value
        val updatedRules = current.rules.toMutableMap().apply {
            put(ruleKey, config)
        }
        persist(current.copy(rules = updatedRules))
    }

    fun updateDraftExceptions(
        ruleKey: PrivacyRuleKey,
        mode: ExceptionPickerMode,
        exceptions: PrivacyExceptionSet
    ) {
        val draft = startOrGetDraft(ruleKey)
        val updated = when (mode) {
            ExceptionPickerMode.ALWAYS_ALLOW -> draft.copy(
                alwaysAllow = exceptions,
                alwaysDisallow = draft.alwaysDisallow.copy(
                    userIds = draft.alwaysDisallow.userIds - exceptions.userIds,
                    categories = draft.alwaysDisallow.categories - exceptions.categories
                )
            )
            ExceptionPickerMode.ALWAYS_DISALLOW -> draft.copy(
                alwaysDisallow = exceptions,
                alwaysAllow = draft.alwaysAllow.copy(
                    userIds = draft.alwaysAllow.userIds - exceptions.userIds,
                    categories = draft.alwaysAllow.categories - exceptions.categories
                )
            )
        }
        updateDraft(ruleKey, updated)
    }

    fun setInactiveAccountPeriod(period: InactiveAccountPeriod) {
        persist(_state.value.copy(inactiveAccountPeriod = period))
    }

    fun setSyncContacts(enabled: Boolean) {
        persist(_state.value.copy(syncContacts = enabled))
    }

    fun setSuggestPeopleInSearch(enabled: Boolean) {
        persist(_state.value.copy(suggestPeopleInSearch = enabled))
    }

    fun setMapPreviewProvider(provider: MapPreviewProvider) {
        persist(_state.value.copy(mapPreviewProvider = provider))
    }

    fun setSecretChatLinkPreview(enabled: Boolean) {
        persist(_state.value.copy(secretChatLinkPreview = enabled))
    }

    fun disconnectWebsite(websiteId: String) {
        val remaining = _state.value.authorizedWebsites.filterNot { it.id == websiteId }
        persist(_state.value.copy(authorizedWebsites = remaining))
    }

    fun disconnectAllWebsites() {
        persist(_state.value.copy(authorizedWebsites = emptyList()))
    }

    fun syncGroupInviteAudience(audience: PrivacyAudience) {
        val existing = _state.value.rule(PrivacyRuleKey.INVITES)
        if (existing.audience != audience) {
            saveRule(PrivacyRuleKey.INVITES, existing.copy(audience = audience))
        }
    }

    fun clearPaymentAndShippingData(clearShipping: Boolean, clearPayment: Boolean): String {
        val parts = buildList {
            if (clearShipping) add("информация о доставке")
            if (clearPayment) add("платёжная информация")
        }
        return if (parts.isEmpty()) {
            "Ничего не выбрано"
        } else {
            "Удалено: ${parts.joinToString(" и ")}"
        }
    }
}
