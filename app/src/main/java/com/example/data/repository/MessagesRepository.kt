package com.example.data.repository

import com.example.data.categorizer.SmsCategorizer
import com.example.data.local.SettingsDataStore
import com.example.data.local.ThreadMetaDao
import com.example.data.local.ThreadMetaEntity
import com.example.data.model.ContactSuggestion
import com.example.data.model.DataSourceMode
import com.example.data.model.MessageCategory
import com.example.data.model.OrganizationSettings
import com.example.data.model.SmsMessageItem
import com.example.data.model.SmsThread
import com.example.data.source.DeviceSmsDataSource
import com.example.data.source.InboxSnapshotCache
import com.example.data.source.SampleInboxData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

class MessagesRepository(
    private val deviceSmsDataSource: DeviceSmsDataSource,
    private val threadMetaDao: ThreadMetaDao,
    private val settingsDataStore: SettingsDataStore,
    private val snapshotCache: InboxSnapshotCache? = null
) {
    private val metaMutex = Mutex()
    private val refreshMutex = Mutex()
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rawMessagesFlow = MutableStateFlow<List<SmsMessageItem>>(emptyList())
    private val contactNamesFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val dataSourceModeFlow = MutableStateFlow(
        if (deviceSmsDataSource.hasReadSmsPermission()) DataSourceMode.DEVICE_SMS
        else DataSourceMode.PERMISSION_REQUIRED
    )
    private val isDefaultSmsAppFlow = MutableStateFlow(false)
    private val isInitialLoadingFlow = MutableStateFlow(deviceSmsDataSource.hasReadSmsPermission())

    @Volatile
    private var lastRefreshCompletedAtMs: Long = 0L

    @Volatile
    private var hasCompletedInitialRefresh: Boolean = false

    val settingsFlow: Flow<OrganizationSettings> = settingsDataStore.settingsFlow
    val dataSourceMode: Flow<DataSourceMode> = dataSourceModeFlow
    val isDefaultSmsApp: Flow<Boolean> = isDefaultSmsAppFlow
    val isInitialLoading: Flow<Boolean> = isInitialLoadingFlow

    fun observeDeviceSmsChanges(): Flow<Unit> = deviceSmsDataSource.observeSmsChanges()

    suspend fun refreshDefaultSmsStatusAsync() {
        isDefaultSmsAppFlow.value = withContext(Dispatchers.IO) {
            deviceSmsDataSource.isDefaultSmsApp()
        }
    }

    fun refreshDefaultSmsStatus() {
        isDefaultSmsAppFlow.value = deviceSmsDataSource.isDefaultSmsApp()
    }

    val threadsFlow: Flow<List<SmsThread>> = combine(
        rawMessagesFlow,
        contactNamesFlow,
        threadMetaDao.observeAll(),
        settingsDataStore.settingsFlow
    ) { messages, names, metaList, settings ->
        buildThreads(
            messages = messages,
            names = names,
            metaMap = metaList.associateBy { it.threadKey },
            autoDeleteExpiredOtps = settings.autoDeleteExpiredOtps
        )
    }.flowOn(Dispatchers.Default)

    suspend fun refreshSource(force: Boolean = false) {
        if (!force && hasCompletedInitialRefresh &&
            (System.currentTimeMillis() - lastRefreshCompletedAtMs) < REFRESH_COALESCE_WINDOW_MS
        ) {
            return
        }
        refreshMutex.withLock {
            if (!force && hasCompletedInitialRefresh &&
                (System.currentTimeMillis() - lastRefreshCompletedAtMs) < REFRESH_COALESCE_WINDOW_MS
            ) {
                return
            }

            // Check default SMS role in parallel without blocking initial message paint.
            bgScope.launch { refreshDefaultSmsStatusAsync() }

            val hasSmsPerm = deviceSmsDataSource.hasReadSmsPermission()
            // Emit cached snapshot immediately (<5ms) before Telephony/DataStore IPC completes.
            if (hasSmsPerm && rawMessagesFlow.value.isEmpty() && snapshotCache != null) {
                val cached = snapshotCache.loadSnapshot()
                if (cached != null && cached.first.isNotEmpty()) {
                    rawMessagesFlow.value = cached.first
                    contactNamesFlow.value = cached.second
                    dataSourceModeFlow.value = DataSourceMode.DEVICE_SMS
                    isInitialLoadingFlow.value = false
                }
            }

            val settings = settingsDataStore.settingsFlow.first()
            when {
                hasSmsPerm && !settings.samplePreviewActive -> {
                    val (msgs, names) = deviceSmsDataSource.loadDeviceMessagesProgressive { fastMsgs, fastNames ->
                        if (fastMsgs.isNotEmpty()) {
                            rawMessagesFlow.value = fastMsgs
                            contactNamesFlow.value = fastNames
                            dataSourceModeFlow.value = DataSourceMode.DEVICE_SMS
                            isInitialLoadingFlow.value = false
                        }
                    }
                    rawMessagesFlow.value = msgs
                    contactNamesFlow.value = names
                    dataSourceModeFlow.value = DataSourceMode.DEVICE_SMS
                    isInitialLoadingFlow.value = false
                    if (msgs.isNotEmpty() && snapshotCache != null) {
                        bgScope.launch { snapshotCache.saveSnapshot(msgs, names) }
                    }
                }
                settings.samplePreviewActive -> {
                    if (rawMessagesFlow.value.isEmpty() || dataSourceModeFlow.value != DataSourceMode.SAMPLE_PREVIEW) {
                        val (msgs, names) = SampleInboxData.buildMessages()
                        rawMessagesFlow.value = msgs
                        contactNamesFlow.value = names
                    }
                    dataSourceModeFlow.value = DataSourceMode.SAMPLE_PREVIEW
                    isInitialLoadingFlow.value = false
                }
                else -> {
                    rawMessagesFlow.value = emptyList()
                    contactNamesFlow.value = emptyMap()
                    dataSourceModeFlow.value = DataSourceMode.PERMISSION_REQUIRED
                    isInitialLoadingFlow.value = false
                    snapshotCache?.clear()
                }
            }
            hasCompletedInitialRefresh = true
            lastRefreshCompletedAtMs = System.currentTimeMillis()
        }
    }

    suspend fun onSmsPermissionGranted() {
        settingsDataStore.setSamplePreviewActive(false)
        refreshSource(force = true)
    }

    suspend fun enableSamplePreview() {
        settingsDataStore.setSamplePreviewActive(true)
        val (msgs, names) = SampleInboxData.buildMessages()
        rawMessagesFlow.value = msgs
        contactNamesFlow.value = names
        dataSourceModeFlow.value = DataSourceMode.SAMPLE_PREVIEW
        isInitialLoadingFlow.value = false
    }

    suspend fun exitSamplePreview() {
        settingsDataStore.setSamplePreviewActive(false)
        threadMetaDao.unhideAll()
        refreshSource(force = true)
    }

    fun hasReadSmsPermission(): Boolean = deviceSmsDataSource.hasReadSmsPermission()

    fun hasContactsPermission(): Boolean = deviceSmsDataSource.hasContactsPermission()

    suspend fun loadContactSuggestions(query: String): List<ContactSuggestion> =
        if (dataSourceModeFlow.value == DataSourceMode.SAMPLE_PREVIEW) {
            listOf(
                ContactSuggestion("Ananya Verma", "+919820112233"),
                ContactSuggestion("Mom", "+919811445566"),
                ContactSuggestion("Rohan Kulkarni", "+919845009988")
            ).filter {
                query.isBlank() || it.name.contains(query, true) || it.phoneNumber.contains(query, true)
            }
        } else {
            deviceSmsDataSource.loadContactSuggestions(query)
        }

    suspend fun sendMessage(address: String, body: String): Boolean {
        val trimmedBody = SmsCategorizer.sanitizeBody(body)
        val trimmedAddr = SmsCategorizer.sanitizeAddress(address)
        if (trimmedBody.isEmpty() || trimmedAddr.isEmpty()) return false

        val threadKey = SmsCategorizer.normalizeThreadKey(trimmedAddr)
        val mode = dataSourceModeFlow.value

        if (mode == DataSourceMode.DEVICE_SMS) {
            val sentDirect = deviceSmsDataSource.sendSms(trimmedAddr, trimmedBody)
            if (sentDirect) {
                val result = SmsCategorizer.categorize(trimmedAddr, trimmedBody)
                val localEcho = SmsMessageItem(
                    id = "sent_${UUID.randomUUID()}",
                    threadKey = threadKey,
                    address = trimmedAddr,
                    body = trimmedBody,
                    timestampMillis = System.currentTimeMillis(),
                    isOutgoing = true,
                    isRead = true,
                    autoCategory = result.category
                )
                rawMessagesFlow.update { listOf(localEcho) + it }
                return true
            } else {
                deviceSmsDataSource.openExternalSmsComposer(trimmedAddr, trimmedBody)
                return false
            }
        } else if (mode == DataSourceMode.SAMPLE_PREVIEW) {
            val result = SmsCategorizer.categorize(trimmedAddr, trimmedBody)
            val newMessage = SmsMessageItem(
                id = "preview_${UUID.randomUUID()}",
                threadKey = threadKey,
                address = trimmedAddr,
                body = trimmedBody,
                timestampMillis = System.currentTimeMillis(),
                isOutgoing = true,
                isRead = true,
                autoCategory = result.category,
                extractedOtp = result.extractedOtp,
                parsedTransaction = result.parsedTransaction
            )
            rawMessagesFlow.update { listOf(newMessage) + it }
            markThreadRead(threadKey, newMessage.timestampMillis)
            return true
        } else {
            deviceSmsDataSource.openExternalSmsComposer(trimmedAddr, trimmedBody)
            return false
        }
    }

    fun openDialer(phoneNumber: String) {
        deviceSmsDataSource.openDialer(phoneNumber)
    }

    suspend fun setCustomCategory(threadKey: String, category: MessageCategory) = metaMutex.withLock {
        if (!category.canBeAssignedManually) return@withLock
        val current = threadMetaDao.getByKey(threadKey) ?: ThreadMetaEntity(threadKey = threadKey)
        threadMetaDao.upsert(current.copy(customCategoryId = category.id))
    }

    suspend fun setCustomCategoryBulk(threadKeys: Set<String>, category: MessageCategory) = metaMutex.withLock {
        if (!category.canBeAssignedManually || threadKeys.isEmpty()) return@withLock
        threadKeys.forEach { key ->
            val current = threadMetaDao.getByKey(key) ?: ThreadMetaEntity(threadKey = key)
            threadMetaDao.upsert(current.copy(customCategoryId = category.id))
        }
    }

    suspend fun togglePin(threadKey: String) = metaMutex.withLock {
        val current = threadMetaDao.getByKey(threadKey) ?: ThreadMetaEntity(threadKey = threadKey)
        threadMetaDao.upsert(current.copy(isPinned = !current.isPinned))
    }

    suspend fun setPinnedBulk(threadKeys: Set<String>, pinned: Boolean) = metaMutex.withLock {
        threadKeys.forEach { key ->
            val current = threadMetaDao.getByKey(key) ?: ThreadMetaEntity(threadKey = key)
            threadMetaDao.upsert(current.copy(isPinned = pinned))
        }
    }

    suspend fun toggleArchive(threadKey: String) = metaMutex.withLock {
        val current = threadMetaDao.getByKey(threadKey) ?: ThreadMetaEntity(threadKey = threadKey)
        threadMetaDao.upsert(current.copy(isArchived = !current.isArchived))
    }

    suspend fun setArchivedBulk(threadKeys: Set<String>, archived: Boolean) = metaMutex.withLock {
        threadKeys.forEach { key ->
            val current = threadMetaDao.getByKey(key) ?: ThreadMetaEntity(threadKey = key)
            threadMetaDao.upsert(current.copy(isArchived = archived))
        }
    }

    suspend fun hideThread(threadKey: String) = metaMutex.withLock {
        val current = threadMetaDao.getByKey(threadKey) ?: ThreadMetaEntity(threadKey = threadKey)
        threadMetaDao.upsert(current.copy(isHidden = true, hiddenTimestamp = System.currentTimeMillis()))
    }

    suspend fun hideThreadsBulk(threadKeys: Set<String>) = metaMutex.withLock {
        val now = System.currentTimeMillis()
        threadKeys.forEach { key ->
            val current = threadMetaDao.getByKey(key) ?: ThreadMetaEntity(threadKey = key)
            threadMetaDao.upsert(current.copy(isHidden = true, hiddenTimestamp = now))
        }
    }

    suspend fun markThreadRead(
        threadKey: String,
        timestamp: Long = System.currentTimeMillis(),
        address: String? = null
    ) = metaMutex.withLock {
        val current = threadMetaDao.getByKey(threadKey) ?: ThreadMetaEntity(threadKey = threadKey)
        threadMetaDao.upsert(current.copy(markedReadTimestamp = maxOf(current.markedReadTimestamp, timestamp), forcedUnread = false))
        if (!address.isNullOrBlank()) {
            deviceSmsDataSource.markAddressReadInProvider(address)
        }
    }

    suspend fun toggleReadState(thread: SmsThread) = metaMutex.withLock {
        val current = threadMetaDao.getByKey(thread.threadKey) ?: ThreadMetaEntity(threadKey = thread.threadKey)
        if (thread.isUnread) {
            threadMetaDao.upsert(current.copy(markedReadTimestamp = thread.lastTimestampMillis, forcedUnread = false))
        } else {
            threadMetaDao.upsert(current.copy(forcedUnread = true))
        }
    }

    suspend fun setReadStateBulk(threads: List<SmsThread>, markAsRead: Boolean) = metaMutex.withLock {
        threads.forEach { thread ->
            val current = threadMetaDao.getByKey(thread.threadKey) ?: ThreadMetaEntity(threadKey = thread.threadKey)
            if (markAsRead) {
                threadMetaDao.upsert(
                    current.copy(
                        markedReadTimestamp = maxOf(current.markedReadTimestamp, thread.lastTimestampMillis),
                        forcedUnread = false
                    )
                )
            } else {
                threadMetaDao.upsert(current.copy(forcedUnread = true))
            }
        }
    }

    suspend fun cleanupExpiredOtps(expiredThreadKeys: List<String>): Int {
        hideThreadsBulk(expiredThreadKeys.toSet())
        return expiredThreadKeys.size
    }

    suspend fun resetCategoryRules() = metaMutex.withLock {
        threadMetaDao.clearAllCategoryOverrides()
    }

    // Settings updates
    suspend fun setViewByCategory(enabled: Boolean) = settingsDataStore.setViewByCategory(enabled)
    suspend fun setPrimaryCategory(category: MessageCategory) = settingsDataStore.setPrimaryCategory(category)
    suspend fun setAutoDeleteExpiredOtps(enabled: Boolean) = settingsDataStore.setAutoDeleteExpiredOtps(enabled)
    suspend fun setShowOtpCopyChips(enabled: Boolean) = settingsDataStore.setShowOtpCopyChips(enabled)
    suspend fun setShowTransactionPills(enabled: Boolean) = settingsDataStore.setShowTransactionPills(enabled)
    suspend fun setShowUnreadBadges(enabled: Boolean) = settingsDataStore.setShowUnreadBadges(enabled)
    suspend fun setShowCategoryTagsInAll(enabled: Boolean) = settingsDataStore.setShowCategoryTagsInAll(enabled)

    private fun buildThreads(
        messages: List<SmsMessageItem>,
        names: Map<String, String>,
        metaMap: Map<String, ThreadMetaEntity>,
        autoDeleteExpiredOtps: Boolean
    ): List<SmsThread> {
        val now = System.currentTimeMillis()
        val otpExpiryThreshold = 24L * 60L * 60L * 1000L

        return messages
            .groupBy { it.threadKey }
            .mapNotNull { (threadKey, threadMessages) ->
                val meta = metaMap[threadKey]
                val visibleMessages = when {
                    meta?.isHidden == true && meta.hiddenTimestamp > 0L ->
                        threadMessages.filter { it.timestampMillis > meta.hiddenTimestamp }
                    meta?.isHidden == true -> emptyList()
                    else -> threadMessages
                }
                if (visibleMessages.isEmpty()) return@mapNotNull null

                val sorted = if (visibleMessages.size > 1) {
                    visibleMessages.sortedByDescending { it.timestampMillis }
                } else {
                    visibleMessages
                }
                val latest = sorted.firstOrNull() ?: return@mapNotNull null

                // Determine auto category using latest incoming message first, then overall latest
                val latestIncoming = sorted.firstOrNull { !it.isOutgoing } ?: latest
                val autoCategory = latestIncoming.autoCategory
                val customCategory = meta?.customCategoryId?.let { MessageCategory.fromId(it) }
                    ?.takeIf { it.canBeAssignedManually }
                val effectiveCategory = customCategory ?: autoCategory

                // Extract most recent OTP & transaction
                val otpMessage = sorted.firstOrNull { !it.isOutgoing && it.extractedOtp != null }
                val latestOtp = otpMessage?.extractedOtp
                val isOtpExpired = effectiveCategory == MessageCategory.OTPS &&
                    (now - latest.timestampMillis) > otpExpiryThreshold

                if (autoDeleteExpiredOtps && isOtpExpired) {
                    return@mapNotNull null
                }

                val latestTxn = sorted.firstOrNull { !it.isOutgoing && it.parsedTransaction != null }?.parsedTransaction

                val baseUnreadCount = sorted.count { msg ->
                    !msg.isOutgoing && !msg.isRead && msg.timestampMillis > (meta?.markedReadTimestamp ?: 0L)
                }
                val unreadCount = if (meta?.forcedUnread == true && baseUnreadCount == 0) 1 else baseUnreadCount

                val displayName = names[threadKey] ?: latest.address
                val isPhone = SmsCategorizer.isDialablePhoneNumber(latest.address)

                SmsThread(
                    threadKey = threadKey,
                    address = latest.address,
                    displayName = displayName,
                    category = effectiveCategory,
                    autoCategory = autoCategory,
                    isCustomCategory = customCategory != null,
                    messages = if (sorted.size > 1) sorted.reversed() else sorted,
                    latestMessage = latest,
                    unreadCount = unreadCount,
                    isPinned = meta?.isPinned == true,
                    isArchived = meta?.isArchived == true,
                    isPhoneNumber = isPhone,
                    latestOtp = latestOtp,
                    isOtpExpired = isOtpExpired,
                    latestTransaction = latestTxn
                )
            }
            .sortedWith(
                compareByDescending<SmsThread> { it.isPinned }
                    .thenByDescending { it.lastTimestampMillis }
            )
    }

    companion object {
        private const val REFRESH_COALESCE_WINDOW_MS = 1_200L
    }
}
