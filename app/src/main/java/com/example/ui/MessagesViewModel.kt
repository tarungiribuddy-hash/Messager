package com.example.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.ContactSuggestion
import com.example.data.model.DataSourceMode
import com.example.data.model.MessageCategory
import com.example.data.model.OrganizationSettings
import com.example.data.model.SmsThread
import com.example.data.model.TransactionDirection
import com.example.data.repository.MessagesRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class TransactionSummary(
    val currencySymbol: String,
    val totalDebited: Double,
    val totalCredited: Double
)

@Immutable
data class MessagesUiState(
    val dataSourceMode: DataSourceMode = DataSourceMode.PERMISSION_REQUIRED,
    val settings: OrganizationSettings = OrganizationSettings(),
    val selectedCategory: MessageCategory = MessageCategory.ALL,
    val showingArchived: Boolean = false,
    val searchQuery: String = "",
    val activeThreads: List<SmsThread> = emptyList(),
    val archivedThreads: List<SmsThread> = emptyList(),
    val visibleThreads: List<SmsThread> = emptyList(),
    val categoryUnreadCounts: Map<MessageCategory, Int> = emptyMap(),
    val categoryTotalCounts: Map<MessageCategory, Int> = emptyMap(),
    val expiredOtpKeys: List<String> = emptyList(),
    val transactionSummary: TransactionSummary? = null,
    val selectedThreadKey: String? = null,
    val contactSuggestions: List<ContactSuggestion> = emptyList(),
    val isRefreshing: Boolean = false
)

class MessagesViewModel(
    private val repository: MessagesRepository
) : ViewModel() {

    private val selectedCategoryFlow = MutableStateFlow(MessageCategory.ALL)
    private val showingArchivedFlow = MutableStateFlow(false)
    private val searchQueryFlow = MutableStateFlow("")
    private val selectedThreadKeyFlow = MutableStateFlow<String?>(null)
    private val contactSuggestionsFlow = MutableStateFlow<List<ContactSuggestion>>(emptyList())
    private val isRefreshingFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var appliedInitialPrimaryCategory = false

    val uiState: StateFlow<MessagesUiState> = combine(
        repository.dataSourceMode,
        repository.settingsFlow,
        repository.threadsFlow,
        selectedCategoryFlow,
        showingArchivedFlow,
        searchQueryFlow,
        selectedThreadKeyFlow,
        contactSuggestionsFlow,
        isRefreshingFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val mode = values[0] as DataSourceMode
        val settings = values[1] as OrganizationSettings
        @Suppress("UNCHECKED_CAST")
        val allThreads = values[2] as List<SmsThread>
        val rawSelectedCategory = values[3] as MessageCategory
        val showingArchived = values[4] as Boolean
        val query = values[5] as String
        val selectedKey = values[6] as String?
        @Suppress("UNCHECKED_CAST")
        val contacts = values[7] as List<ContactSuggestion>
        val refreshing = values[8] as Boolean

        val effectiveCategory = if (settings.viewByCategory) rawSelectedCategory else MessageCategory.ALL
        val activeThreads = allThreads.filter { !it.isArchived }
        val archivedThreads = allThreads.filter { it.isArchived }

        val unreadCounts = mutableMapOf<MessageCategory, Int>()
        val totalCounts = mutableMapOf<MessageCategory, Int>()
        MessageCategory.entries.forEach { cat ->
            val pool = if (cat == MessageCategory.ALL) activeThreads else activeThreads.filter { it.category == cat }
            unreadCounts[cat] = pool.count { it.isUnread }
            totalCounts[cat] = pool.size
        }

        val sourcePool = if (showingArchived) archivedThreads else activeThreads
        val categoryFiltered = if (!showingArchived && effectiveCategory != MessageCategory.ALL) {
            sourcePool.filter { it.category == effectiveCategory }
        } else {
            sourcePool
        }

        val trimmedQuery = query.trim()
        val visible = if (trimmedQuery.isEmpty()) {
            categoryFiltered
        } else {
            categoryFiltered.filter { thread ->
                thread.displayName.contains(trimmedQuery, ignoreCase = true) ||
                    thread.address.contains(trimmedQuery, ignoreCase = true) ||
                    thread.latestOtp?.contains(trimmedQuery, ignoreCase = true) == true ||
                    thread.messages.any { it.body.contains(trimmedQuery, ignoreCase = true) }
            }
        }

        val expiredOtpKeys = activeThreads
            .filter { it.category == MessageCategory.OTPS && it.isOtpExpired }
            .map { it.threadKey }

        val txnMessages = activeThreads
            .filter { it.category == MessageCategory.TRANSACTIONS }
            .flatMap { it.messages }
            .mapNotNull { it.parsedTransaction }
        val txnSummary = if (txnMessages.isNotEmpty()) {
            val dominantCurrency = txnMessages.groupingBy { it.currencySymbol }.eachCount()
                .maxByOrNull { it.value }?.key ?: txnMessages.first().currencySymbol
            val sameCurrency = txnMessages.filter { it.currencySymbol == dominantCurrency }
            val debited = sameCurrency.filter { it.direction == TransactionDirection.DEBIT }.sumOf { it.numericValue }
            val credited = sameCurrency.filter { it.direction == TransactionDirection.CREDIT }.sumOf { it.numericValue }
            TransactionSummary(dominantCurrency, debited, credited)
        } else null

        MessagesUiState(
            dataSourceMode = mode,
            settings = settings,
            selectedCategory = effectiveCategory,
            showingArchived = showingArchived,
            searchQuery = query,
            activeThreads = activeThreads,
            archivedThreads = archivedThreads,
            visibleThreads = visible,
            categoryUnreadCounts = unreadCounts,
            categoryTotalCounts = totalCounts,
            expiredOtpKeys = expiredOtpKeys,
            transactionSummary = txnSummary,
            selectedThreadKey = selectedKey,
            contactSuggestions = contacts,
            isRefreshing = refreshing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MessagesUiState()
    )

    init {
        viewModelScope.launch {
            val initialSettings = repository.settingsFlow.first()
            if (!appliedInitialPrimaryCategory) {
                appliedInitialPrimaryCategory = true
                selectedCategoryFlow.value = if (initialSettings.viewByCategory) {
                    initialSettings.primaryCategory
                } else {
                    MessageCategory.ALL
                }
            }
            repository.refreshSource()
        }
    }

    fun getThreadByKey(threadKey: String?): SmsThread? {
        if (threadKey == null) return null
        val state = uiState.value
        return state.activeThreads.firstOrNull { it.threadKey == threadKey }
            ?: state.archivedThreads.firstOrNull { it.threadKey == threadKey }
    }

    fun refreshInbox(showToast: Boolean = false) {
        viewModelScope.launch {
            isRefreshingFlow.value = true
            repository.refreshSource()
            isRefreshingFlow.value = false
            if (showToast) emitEvent("Inbox refreshed")
        }
    }

    fun onSmsPermissionsGranted() {
        viewModelScope.launch {
            isRefreshingFlow.value = true
            repository.onSmsPermissionGranted()
            isRefreshingFlow.value = false
            emitEvent("Connected to your phone's SMS inbox")
        }
    }

    fun enableSamplePreview() {
        viewModelScope.launch {
            repository.enableSamplePreview()
            selectedCategoryFlow.value = uiState.value.settings.primaryCategory
            showingArchivedFlow.value = false
            emitEvent("Sample preview loaded — not your real SMS")
        }
    }

    fun exitSamplePreview() {
        viewModelScope.launch {
            selectedThreadKeyFlow.value = null
            repository.exitSamplePreview()
        }
    }

    fun selectCategory(category: MessageCategory) {
        selectedCategoryFlow.value = category
    }

    fun setShowingArchived(archived: Boolean) {
        showingArchivedFlow.value = archived
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun selectThread(threadKey: String?) {
        selectedThreadKeyFlow.value = threadKey
        if (threadKey != null) {
            viewModelScope.launch {
                val thread = getThreadByKey(threadKey)
                repository.markThreadRead(threadKey, thread?.lastTimestampMillis ?: System.currentTimeMillis())
            }
        }
    }

    fun loadContacts(query: String = "") {
        viewModelScope.launch {
            contactSuggestionsFlow.value = repository.loadContactSuggestions(query)
        }
    }

    fun sendMessage(address: String, body: String, onSent: () -> Unit = {}) {
        viewModelScope.launch {
            val sentInline = repository.sendMessage(address, body)
            if (sentInline) {
                onSent()
            } else {
                emitEvent("Opened SMS composer")
                onSent()
            }
        }
    }

    fun openDialer(phoneNumber: String) {
        repository.openDialer(phoneNumber)
    }

    fun moveThreadToCategory(threadKey: String, category: MessageCategory) {
        viewModelScope.launch {
            repository.setCustomCategory(threadKey, category)
            emitEvent("Moved to ${category.displayName}")
        }
    }

    fun togglePin(threadKey: String) {
        viewModelScope.launch { repository.togglePin(threadKey) }
    }

    fun toggleArchive(thread: SmsThread) {
        viewModelScope.launch {
            repository.toggleArchive(thread.threadKey)
            emitEvent(if (thread.isArchived) "Moved to inbox" else "Conversation archived")
        }
    }

    fun toggleReadState(thread: SmsThread) {
        viewModelScope.launch { repository.toggleReadState(thread) }
    }

    fun deleteThread(threadKey: String) {
        viewModelScope.launch {
            repository.hideThread(threadKey)
            if (selectedThreadKeyFlow.value == threadKey) {
                selectedThreadKeyFlow.value = null
            }
            emitEvent("Conversation removed")
        }
    }

    fun cleanupExpiredOtps() {
        val keys = uiState.value.expiredOtpKeys
        if (keys.isEmpty()) return
        viewModelScope.launch {
            val count = repository.cleanupExpiredOtps(keys)
            emitEvent("Removed $count expired OTPs")
        }
    }

    fun resetCategoryRules() {
        viewModelScope.launch {
            repository.resetCategoryRules()
            emitEvent("Custom category rules reset")
        }
    }

    // Settings mutations
    fun setViewByCategory(enabled: Boolean) {
        viewModelScope.launch {
            repository.setViewByCategory(enabled)
            if (!enabled) {
                selectedCategoryFlow.value = MessageCategory.ALL
            } else {
                selectedCategoryFlow.value = uiState.value.settings.primaryCategory
            }
        }
    }

    fun setPrimaryCategory(category: MessageCategory) {
        viewModelScope.launch {
            repository.setPrimaryCategory(category)
            if (uiState.value.settings.viewByCategory) {
                selectedCategoryFlow.value = category
            }
        }
    }

    fun setAutoDeleteExpiredOtps(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoDeleteExpiredOtps(enabled) }
    }

    fun setShowOtpCopyChips(enabled: Boolean) {
        viewModelScope.launch { repository.setShowOtpCopyChips(enabled) }
    }

    fun setShowTransactionPills(enabled: Boolean) {
        viewModelScope.launch { repository.setShowTransactionPills(enabled) }
    }

    fun setShowUnreadBadges(enabled: Boolean) {
        viewModelScope.launch { repository.setShowUnreadBadges(enabled) }
    }

    fun setShowCategoryTagsInAll(enabled: Boolean) {
        viewModelScope.launch { repository.setShowCategoryTagsInAll(enabled) }
    }

    private fun emitEvent(message: String) {
        _events.tryEmit(message)
    }

    class Factory(private val repository: MessagesRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MessagesViewModel(repository) as T
        }
    }
}
