package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.MessageCategory
import com.example.data.model.OrganizationSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.messagesDataStore: DataStore<Preferences> by preferencesDataStore(name = "message_org_prefs")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val VIEW_BY_CATEGORY = booleanPreferencesKey("view_by_category")
        val PRIMARY_CATEGORY = stringPreferencesKey("primary_category")
        val AUTO_DELETE_OTPS = booleanPreferencesKey("auto_delete_otps")
        val SHOW_OTP_COPY_CHIPS = booleanPreferencesKey("show_otp_copy_chips")
        val SHOW_TRANSACTION_PILLS = booleanPreferencesKey("show_transaction_pills")
        val SHOW_UNREAD_BADGES = booleanPreferencesKey("show_unread_badges")
        val SHOW_CATEGORY_TAGS_ALL = booleanPreferencesKey("show_category_tags_all")
        val SAMPLE_PREVIEW_ACTIVE = booleanPreferencesKey("sample_preview_active")
    }

    val settingsFlow: Flow<OrganizationSettings> = context.messagesDataStore.data.map { prefs ->
        val primary = MessageCategory.fromId(prefs[Keys.PRIMARY_CATEGORY])
        OrganizationSettings(
            viewByCategory = prefs[Keys.VIEW_BY_CATEGORY] ?: true,
            primaryCategory = if (primary == MessageCategory.PERSONAL) MessageCategory.PERSONAL else MessageCategory.ALL,
            autoDeleteExpiredOtps = prefs[Keys.AUTO_DELETE_OTPS] ?: false,
            showOtpCopyChips = prefs[Keys.SHOW_OTP_COPY_CHIPS] ?: true,
            showTransactionPills = prefs[Keys.SHOW_TRANSACTION_PILLS] ?: true,
            showUnreadBadges = prefs[Keys.SHOW_UNREAD_BADGES] ?: true,
            showCategoryTagsInAll = prefs[Keys.SHOW_CATEGORY_TAGS_ALL] ?: true,
            samplePreviewActive = prefs[Keys.SAMPLE_PREVIEW_ACTIVE] ?: false
        )
    }

    suspend fun setViewByCategory(enabled: Boolean) {
        context.messagesDataStore.edit { it[Keys.VIEW_BY_CATEGORY] = enabled }
    }

    suspend fun setPrimaryCategory(category: MessageCategory) {
        val valid = if (category == MessageCategory.PERSONAL) MessageCategory.PERSONAL else MessageCategory.ALL
        context.messagesDataStore.edit { it[Keys.PRIMARY_CATEGORY] = valid.id }
    }

    suspend fun setAutoDeleteExpiredOtps(enabled: Boolean) {
        context.messagesDataStore.edit { it[Keys.AUTO_DELETE_OTPS] = enabled }
    }

    suspend fun setShowOtpCopyChips(enabled: Boolean) {
        context.messagesDataStore.edit { it[Keys.SHOW_OTP_COPY_CHIPS] = enabled }
    }

    suspend fun setShowTransactionPills(enabled: Boolean) {
        context.messagesDataStore.edit { it[Keys.SHOW_TRANSACTION_PILLS] = enabled }
    }

    suspend fun setShowUnreadBadges(enabled: Boolean) {
        context.messagesDataStore.edit { it[Keys.SHOW_UNREAD_BADGES] = enabled }
    }

    suspend fun setShowCategoryTagsInAll(enabled: Boolean) {
        context.messagesDataStore.edit { it[Keys.SHOW_CATEGORY_TAGS_ALL] = enabled }
    }

    suspend fun setSamplePreviewActive(active: Boolean) {
        context.messagesDataStore.edit { it[Keys.SAMPLE_PREVIEW_ACTIVE] = active }
    }
}
