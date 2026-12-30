package com.example.data.model

import androidx.compose.runtime.Immutable

enum class MessageCategory(
    val id: String,
    val displayName: String,
    val canBeAssignedManually: Boolean
) {
    ALL(id = "all", displayName = "All", canBeAssignedManually = false),
    PERSONAL(id = "personal", displayName = "Personal", canBeAssignedManually = true),
    TRANSACTIONS(id = "transactions", displayName = "Transactions", canBeAssignedManually = true),
    OTPS(id = "otps", displayName = "OTPs", canBeAssignedManually = true),
    OFFERS(id = "offers", displayName = "Offers", canBeAssignedManually = true),
    UPDATES(id = "updates", displayName = "Updates", canBeAssignedManually = true);

    companion object {
        fun fromId(id: String?): MessageCategory =
            entries.firstOrNull { it.id == id } ?: ALL

        val assignableEntries: List<MessageCategory>
            get() = entries.filter { it.canBeAssignedManually }
    }
}

enum class TransactionDirection {
    DEBIT, CREDIT, UNKNOWN
}

@Immutable
data class ParsedTransaction(
    val amountDisplay: String,
    val numericValue: Double,
    val currencySymbol: String,
    val direction: TransactionDirection
)

@Immutable
data class SmsMessageItem(
    val id: String,
    val threadKey: String,
    val address: String,
    val body: String,
    val timestampMillis: Long,
    val isOutgoing: Boolean,
    val isRead: Boolean,
    val autoCategory: MessageCategory,
    val extractedOtp: String? = null,
    val parsedTransaction: ParsedTransaction? = null
)

@Immutable
data class SmsThread(
    val threadKey: String,
    val address: String,
    val displayName: String,
    val category: MessageCategory,
    val autoCategory: MessageCategory,
    val isCustomCategory: Boolean,
    val messages: List<SmsMessageItem>,
    val latestMessage: SmsMessageItem,
    val unreadCount: Int,
    val isPinned: Boolean,
    val isArchived: Boolean,
    val isPhoneNumber: Boolean,
    val latestOtp: String? = null,
    val isOtpExpired: Boolean = false,
    val latestTransaction: ParsedTransaction? = null
) {
    val lastTimestampMillis: Long get() = latestMessage.timestampMillis
    val isUnread: Boolean get() = unreadCount > 0
}

@Immutable
data class OrganizationSettings(
    val viewByCategory: Boolean = true,
    val primaryCategory: MessageCategory = MessageCategory.ALL,
    val autoDeleteExpiredOtps: Boolean = false,
    val showOtpCopyChips: Boolean = true,
    val showTransactionPills: Boolean = true,
    val showUnreadBadges: Boolean = true,
    val showCategoryTagsInAll: Boolean = true,
    val samplePreviewActive: Boolean = false
)

@Immutable
data class ContactSuggestion(
    val name: String,
    val phoneNumber: String
)

enum class DataSourceMode {
    PERMISSION_REQUIRED,
    DEVICE_SMS,
    SAMPLE_PREVIEW
}
