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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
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
    val multiSelectedKeys: Set<String> = emptySet(),
    val contactSuggestions: List<ContactSuggestion> = emptyList(),
    val isRefreshing: Boolean = false,
    val isDefaultSmsApp: Boolean = false,
    val isInitialLoading: Boolean = false
)

class MessagesViewModel(
    private val repository: MessagesRepository
) : ViewModel() {

    private val selectedCategoryFlow = MutableStateFlow(MessageCategory.ALL)
    private val showingArchivedFlow = MutableStateFlow(false)
    private val searchQueryFlow = MutableStateFlow("")
    private val selectedThreadKeyFlow = MutableStateFlow<String?>(null)
    private val multiSelectedKeysFlow = MutableStateFlow<Set<String>>(emptySet())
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
        multiSelectedKeysFlow,
        contactSuggestionsFlow,
        isRefreshingFlow,
        repository.isDefaultSmsApp,
        repository.isInitialLoading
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
        val rawMultiSelected = values[7] as Set<String>
        @Suppress("UNCHECKED_CAST")
        val contacts = values[8] as List<ContactSuggestion>
        val refreshing = values[9] as Boolean
        val isDefaultSms = values[10] as Boolean
        val initialLoading = values[11] as Boolean

        val effectiveCategory = if (settings.viewByCategory) rawSelectedCategory else MessageCategory.ALL
        val activeThreads = ArrayList<SmsThread>(allThreads.size)
        val archivedThreads = ArrayList<SmsThread>()
        val unreadCounts = HashMap<MessageCategory, Int>(MessageCategory.entries.size * 2)
        val totalCounts = HashMap<MessageCategory, Int>(MessageCategory.entries.size * 2)
        val existingKeys = HashSet<String>(allThreads.size * 2)
        val expiredOtpKeys = ArrayList<String>()

        var totalActive = 0
        var unreadActive = 0

        for (thread in allThreads) {
            existingKeys.add(thread.threadKey)
            if (thread.isArchived) {
                archivedThreads.add(thread)
            } else {
                activeThreads.add(thread)
                totalActive++
                totalCounts[thread.category] = (totalCounts[thread.category] ?: 0) + 1
                if (thread.isUnread) {
                    unreadActive++
                    unreadCounts[thread.category] = (unreadCounts[thread.category] ?: 0) + 1
                }
                if (thread.category == MessageCategory.OTPS && thread.isOtpExpired) {
                    expiredOtpKeys.add(thread.threadKey)
                }
            }
        }
        totalCounts[MessageCategory.ALL] = totalActive
        unreadCounts[MessageCategory.ALL] = unreadActive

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

        val multiSelected = if (rawMultiSelected.isEmpty()) {
            emptySet()
        } else {
            rawMultiSelected.intersect(existingKeys)
        }

        val txnMessages = if (!showingArchived && effectiveCategory == MessageCategory.TRANSACTIONS) {
            activeThreads
                .filter { it.category == MessageCategory.TRANSACTIONS }
                .flatMap { it.messages }
                .mapNotNull { it.parsedTransaction }
        } else {
            emptyList()
        }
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
            multiSelectedKeys = multiSelected,
            contactSuggestions = contacts,
            isRefreshing = refreshing,
            isDefaultSmsApp = isDefaultSms,
            isInitialLoading = initialLoading
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = MessagesUiState(
                dataSourceMode = if (repository.hasReadSmsPermission()) DataSourceMode.DEVICE_SMS else DataSourceMode.PERMISSION_REQUIRED,
                isInitialLoading = repository.hasReadSmsPermission()
            )
        )

    @OptIn(FlowPreview::class)
    private fun startSmsObserver() {
        viewModelScope.launch {
            repository.observeDeviceSmsChanges()
                .debounce(350L)
                .collect {
                    val settings = repository.settingsFlow.first()
                    if (repository.hasReadSmsPermission() && !settings.samplePreviewActive) {
                        repository.refreshSource(force = true)
                    }
                }
        }
    }

    init {
        // Start SMS query immediately in parallel with loading initial DataStore preferences.
        viewModelScope.launch {
            repository.refreshSource(force = true)
        }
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
        }
        startSmsObserver()
    }

    fun getThreadByKey(threadKey: String?): SmsThread? {
        if (threadKey == null) return null
        val state = uiState.value
        return state.activeThreads.firstOrNull { it.threadKey == threadKey }
            ?: state.archivedThreads.firstOrNull { it.threadKey == threadKey }
    }

    fun refreshDefaultSmsStatus() {
        viewModelScope.launch {
            repository.refreshDefaultSmsStatusAsync()
        }
    }

    fun refreshInbox(showToast: Boolean = false, force: Boolean = showToast) {
        viewModelScope.launch {
            if (showToast) isRefreshingFlow.value = true
            repository.refreshSource(force = force)
            if (showToast) {
                isRefreshingFlow.value = false
                emitEvent("Inbox refreshed")
            }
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
            multiSelectedKeysFlow.value = emptySet()
            repository.exitSamplePreview()
        }
    }

    fun selectCategory(category: MessageCategory) {
        selectedCategoryFlow.value = category
    }

    fun setShowingArchived(archived: Boolean) {
        showingArchivedFlow.value = archived
        multiSelectedKeysFlow.value = emptySet()
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun toggleThreadSelection(threadKey: String) {
        multiSelectedKeysFlow.value = multiSelectedKeysFlow.value.let { current ->
            if (threadKey in current) current - threadKey else current + threadKey
        }
    }

    fun selectAllVisibleThreads() {
        val visibleKeys = uiState.value.visibleThreads.map { it.threadKey }.toSet()
        if (visibleKeys.isEmpty()) return
        val current = multiSelectedKeysFlow.value
        multiSelectedKeysFlow.value = if (visibleKeys.all { it in current }) {
            emptySet()
        } else {
            current + visibleKeys
        }
    }

    fun clearThreadSelection() {
        multiSelectedKeysFlow.value = emptySet()
    }

    private fun selectedThreadsList(): List<SmsThread> {
        val keys = uiState.value.multiSelectedKeys
        if (keys.isEmpty()) return emptyList()
        return (uiState.value.activeThreads + uiState.value.archivedThreads)
            .filter { it.threadKey in keys }
    }

    fun moveSelectedToCategory(category: MessageCategory) {
        val keys = uiState.value.multiSelectedKeys
        if (keys.isEmpty()) return
        viewModelScope.launch {
            repository.setCustomCategoryBulk(keys, category)
            multiSelectedKeysFlow.value = emptySet()
            emitEvent("Moved ${keys.size} conversation${if (keys.size == 1) "" else "s"} to ${category.displayName}")
        }
    }

    fun togglePinSelected() {
        val threads = selectedThreadsList()
        if (threads.isEmpty()) return
        val shouldPin = threads.any { !it.isPinned }
        viewModelScope.launch {
            repository.setPinnedBulk(threads.map { it.threadKey }.toSet(), shouldPin)
            multiSelectedKeysFlow.value = emptySet()
            emitEvent(if (shouldPin) "Pinned ${threads.size}" else "Unpinned ${threads.size}")
        }
    }

    fun toggleReadSelected() {
        val threads = selectedThreadsList()
        if (threads.isEmpty()) return
        val markAsRead = threads.any { it.isUnread }
        viewModelScope.launch {
            repository.setReadStateBulk(threads, markAsRead)
            multiSelectedKeysFlow.value = emptySet()
            emitEvent(if (markAsRead) "Marked ${threads.size} as read" else "Marked ${threads.size} as unread")
        }
    }

    fun toggleArchiveSelected() {
        val threads = selectedThreadsList()
        if (threads.isEmpty()) return
        val archiveTarget = !uiState.value.showingArchived
        viewModelScope.launch {
            repository.setArchivedBulk(threads.map { it.threadKey }.toSet(), archiveTarget)
            multiSelectedKeysFlow.value = emptySet()
            emitEvent(if (archiveTarget) "Archived ${threads.size}" else "Moved ${threads.size} to inbox")
        }
    }

    fun deleteSelected() {
        val keys = uiState.value.multiSelectedKeys
        if (keys.isEmpty()) return
        viewModelScope.launch {
            repository.hideThreadsBulk(keys)
            if (selectedThreadKeyFlow.value in keys) {
                selectedThreadKeyFlow.value = null
            }
            multiSelectedKeysFlow.value = emptySet()
            emitEvent("Deleted ${keys.size} conversation${if (keys.size == 1) "" else "s"}")
        }
    }

    fun selectThread(threadKey: String?) {
        selectedThreadKeyFlow.value = threadKey
        if (threadKey != null) {
            viewModelScope.launch {
                val thread = getThreadByKey(threadKey)
                repository.markThreadRead(
                    threadKey = threadKey,
                    timestamp = thread?.lastTimestampMillis ?: System.currentTimeMillis(),
                    address = thread?.address
                )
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
