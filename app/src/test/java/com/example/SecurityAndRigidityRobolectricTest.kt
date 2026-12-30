package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MessagesDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.model.MessageCategory
import com.example.data.model.SmsMessageItem
import com.example.data.model.SmsThread
import com.example.data.repository.MessagesRepository
import com.example.data.source.DeviceSmsDataSource
import com.example.ui.MessagesUiState
import com.example.ui.screens.ComposeMessageScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MessagesTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityAndRigidityRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: MessagesDatabase
    private lateinit var repository: MessagesRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, MessagesDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MessagesRepository(
            deviceSmsDataSource = DeviceSmsDataSource(context),
            threadMetaDao = database.threadMetaDao(),
            settingsDataStore = SettingsDataStore(context)
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `manifest enforces allowBackup false and default SMS handler requirements`() {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES
        )
        val appFlags = pkgInfo.applicationInfo?.flags ?: 0
        assertEquals(
            "allowBackup must be disabled to protect SMS metadata",
            0,
            appFlags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )

        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("INTERNET must not be requested (on-device only)", permissions.contains(Manifest.permission.INTERNET))
        assertTrue(permissions.contains(Manifest.permission.READ_SMS))
        assertTrue(permissions.contains(Manifest.permission.SEND_SMS))
        assertTrue(permissions.contains(Manifest.permission.RECEIVE_SMS))
        assertTrue(permissions.contains(Manifest.permission.RECEIVE_MMS))
        assertTrue(permissions.contains(Manifest.permission.READ_CONTACTS))

        val receiverNames = pkgInfo.receivers?.map { it.name }.orEmpty()
        assertTrue(receiverNames.any { it.endsWith("SmsDeliverReceiver") })
        assertTrue(receiverNames.any { it.endsWith("MmsDeliverReceiver") })

        val serviceNames = pkgInfo.services?.map { it.name }.orEmpty()
        assertTrue(serviceNames.any { it.endsWith("HeadlessSmsSendService") })
    }

    @Test
    fun `route key base64 encoding round-trips special and adversarial sender IDs`() {
        val keys = listOf(
            "+919820112233",
            "VM-HDFCBK",
            "BANK/ALERT",
            "100%OFF",
            "A?B#C&D=1",
            "../../admin",
            "SMS 🚀 Sender"
        )
        for (raw in keys) {
            val encoded = encodeRouteKey(raw)
            assertFalse("Encoded key must not contain /", encoded.contains("/"))
            assertFalse("Encoded key must not contain ?", encoded.contains("?"))
            assertFalse("Encoded key must not contain #", encoded.contains("#"))
            assertEquals(raw, decodeRouteKey(encoded))
        }
        assertNull(decodeRouteKey(null))
        assertNull(decodeRouteKey(""))
        assertNull(decodeRouteKey("!!!not-valid-base64!!!"))
    }

    @Test
    fun `incoming smsto intent parser validates schemes and clamps huge bodies`() {
        // Valid smsto intent
        val valid = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:+919820112233")
            putExtra("sms_body", "Hello there")
        }
        val parsed = parseSafeSmsIntent(valid)
        assertNotNull(parsed)
        assertEquals("+919820112233", parsed?.recipient)
        assertEquals("Hello there", parsed?.body)

        // Rejected schemes
        val httpIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("http://evil.example"))
        assertNull(parseSafeSmsIntent(httpIntent))

        val jsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("javascript:alert(1)"))
        assertNull(parseSafeSmsIntent(jsIntent))

        val wrongAction = Intent(Intent.ACTION_VIEW, Uri.parse("smsto:+919820112233"))
        assertNull(parseSafeSmsIntent(wrongAction))

        // Query stripping & oversized body clamping
        val hugeIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("sms:+14155550199?evil=1")
            putExtra("sms_body", "X".repeat(10_000))
        }
        val clamped = parseSafeSmsIntent(hugeIntent)
        assertEquals("+14155550199", clamped?.recipient)
        assertEquals(1600, clamped?.body?.length)

        // mmsto scheme and ACTION_SEND plain text share
        val mmsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mmsto:+14155550199")).apply {
            putExtra("sms_body", "Photo caption")
        }
        val parsedMms = parseSafeSmsIntent(mmsIntent)
        assertEquals("+14155550199", parsedMms?.recipient)
        assertEquals("Photo caption", parsedMms?.body)

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Shared snippet")
        }
        val parsedShare = parseSafeSmsIntent(shareIntent)
        assertEquals("", parsedShare?.recipient)
        assertEquals("Shared snippet", parsedShare?.body)
    }

    @Test
    fun `concurrent Room metadata mutations do not overwrite each other`() = runBlocking {
        val key = "VM-HDFCBK"
        val ops = listOf(
            async { repository.togglePin(key) },
            async { repository.toggleArchive(key) },
            async { repository.setCustomCategory(key, MessageCategory.UPDATES) },
            async { repository.markThreadRead(key, 123456L) }
        )
        ops.awaitAll()

        val saved = database.threadMetaDao().getByKey(key)
        assertNotNull(saved)
        assertTrue("Expected pinned to survive concurrent updates", saved!!.isPinned)
        assertTrue("Expected archived to survive concurrent updates", saved.isArchived)
        assertEquals(MessageCategory.UPDATES.id, saved.customCategoryId)
        assertEquals(123456L, saved.markedReadTimestamp)

        // ALL is not manually assignable and must be rejected
        repository.setCustomCategory(key, MessageCategory.ALL)
        assertEquals(MessageCategory.UPDATES.id, database.threadMetaDao().getByKey(key)?.customCategoryId)
    }

    @Test
    fun `expired OTP cleanup and preview toggle behave deterministically`() = runBlocking {
        repository.enableSamplePreview()
        val initialThreads = repository.threadsFlow.first()
        val expiredOtps = initialThreads.filter { it.category == MessageCategory.OTPS && it.isOtpExpired }
        val freshOtps = initialThreads.filter { it.category == MessageCategory.OTPS && !it.isOtpExpired }
        assertTrue("Sample data should include expired OTPs", expiredOtps.isNotEmpty())
        assertTrue("Sample data should include fresh OTPs", freshOtps.isNotEmpty())

        // Clean up expired OTPs only
        val removedCount = repository.cleanupExpiredOtps(expiredOtps.map { it.threadKey })
        assertEquals(expiredOtps.size, removedCount)

        val afterCleanup = repository.threadsFlow.first()
        assertTrue(afterCleanup.none { it.category == MessageCategory.OTPS && it.isOtpExpired })
        assertEquals(freshOtps.size, afterCleanup.count { it.category == MessageCategory.OTPS })

        // Reject blank/whitespace sends cleanly
        assertFalse(repository.sendMessage("", "hello"))
        assertFalse(repository.sendMessage("+919820112233", "   "))

        // Exiting preview clears sample messages
        repository.exitSamplePreview()
        assertTrue(repository.threadsFlow.first().isEmpty())
    }

    @Test
    fun `bulk multi-select actions update multiple threads atomically`() = runBlocking {
        repository.enableSamplePreview()
        val initial = repository.threadsFlow.first()
        val targetThreads = initial.take(3)
        val keys = targetThreads.map { it.threadKey }.toSet()
        assertEquals(3, keys.size)

        // Bulk move category
        repository.setCustomCategoryBulk(keys, MessageCategory.UPDATES)
        val afterMove = repository.threadsFlow.first().filter { it.threadKey in keys }
        assertTrue(afterMove.all { it.category == MessageCategory.UPDATES })

        // Bulk pin
        repository.setPinnedBulk(keys, true)
        val afterPin = repository.threadsFlow.first().filter { it.threadKey in keys }
        assertTrue(afterPin.all { it.isPinned })

        // Bulk mark unread, then read
        repository.setReadStateBulk(afterPin, markAsRead = false)
        assertTrue(repository.threadsFlow.first().filter { it.threadKey in keys }.all { it.isUnread })

        val toMarkRead = repository.threadsFlow.first().filter { it.threadKey in keys }
        repository.setReadStateBulk(toMarkRead, markAsRead = true)
        assertTrue(repository.threadsFlow.first().filter { it.threadKey in keys }.none { it.isUnread })

        // Bulk archive & unarchive
        repository.setArchivedBulk(keys, true)
        assertTrue(repository.threadsFlow.first().filter { it.threadKey in keys }.all { it.isArchived })

        repository.setArchivedBulk(keys, false)
        assertTrue(repository.threadsFlow.first().filter { it.threadKey in keys }.none { it.isArchived })

        // Bulk delete (hide)
        repository.hideThreadsBulk(keys)
        assertTrue(repository.threadsFlow.first().none { it.threadKey in keys })
    }

    @Test
    fun `conversation compose and settings top bars respect status bar insets`() {
        val sampleMessage = SmsMessageItem(
            id = "1",
            threadKey = "9820112233",
            address = "+919820112233",
            body = "Hey, are we still meeting at 6?",
            timestampMillis = 1_700_000_000_000L,
            isOutgoing = false,
            isRead = true,
            autoCategory = MessageCategory.PERSONAL
        )
        val sampleThread = SmsThread(
            threadKey = "9820112233",
            address = "+919820112233",
            displayName = "Aarav Sharma",
            category = MessageCategory.PERSONAL,
            autoCategory = MessageCategory.PERSONAL,
            isCustomCategory = false,
            messages = listOf(sampleMessage),
            latestMessage = sampleMessage,
            unreadCount = 0,
            isPinned = false,
            isArchived = false,
            isPhoneNumber = true,
            latestOtp = null,
            isOtpExpired = false,
            latestTransaction = null
        )

        fun dispatchTopInset(view: View, topPx: Int) {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, topPx, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }

        lateinit var hostView: View
        var screenIndex by mutableStateOf(0)
        val topInsetPx = 96

        composeRule.setContent {
            hostView = LocalView.current
            MessagesTheme {
                when (screenIndex) {
                    0 -> ConversationScreen(
                        thread = sampleThread,
                        onBack = {},
                        onSendMessage = { _, _ -> },
                        onCopyOtp = {},
                        onCall = {},
                        onPinToggle = {},
                        onReadToggle = {},
                        onArchiveToggle = {},
                        onMoveCategory = {},
                        onDelete = {}
                    )
                    1 -> ComposeMessageScreen(
                        contactSuggestions = emptyList(),
                        onQueryContacts = {},
                        onBack = {},
                        onSend = { _, _ -> }
                    )
                    else -> SettingsScreen(
                        uiState = MessagesUiState(),
                        onBack = {},
                        onToggleViewByCategory = {},
                        onSelectPrimaryCategory = {},
                        onToggleAutoDeleteOtps = {},
                        onToggleOtpCopyChips = {},
                        onToggleTransactionPills = {},
                        onToggleUnreadBadges = {},
                        onToggleCategoryTagsInAll = {},
                        onRequestSmsPermission = {},
                        onEnableSamplePreview = {},
                        onExitSamplePreview = {},
                        onRefreshInbox = {},
                        onResetCategoryRules = {}
                    )
                }
            }
        }

        composeRule.runOnIdle { dispatchTopInset(hostView.rootView, topInsetPx) }
        composeRule.waitForIdle()
        val expectedMinTopDp = with(Density(context)) { topInsetPx.toDp() }
        val convBackBounds = composeRule.onNodeWithTag("conversation_back_button").getBoundsInRoot()
        assertTrue(
            "Conversation back button (${convBackBounds.top}) must sit below status bar ($expectedMinTopDp)",
            convBackBounds.top >= expectedMinTopDp
        )

        composeRule.runOnIdle { screenIndex = 1 }
        composeRule.waitForIdle()
        composeRule.runOnIdle { dispatchTopInset(hostView.rootView, topInsetPx) }
        composeRule.waitForIdle()
        val composeBackBounds = composeRule.onNodeWithTag("compose_back_button").getBoundsInRoot()
        assertTrue(
            "Compose back button (${composeBackBounds.top}) must sit below status bar ($expectedMinTopDp)",
            composeBackBounds.top >= expectedMinTopDp
        )

        composeRule.runOnIdle { screenIndex = 2 }
        composeRule.waitForIdle()
        composeRule.runOnIdle { dispatchTopInset(hostView.rootView, topInsetPx) }
        composeRule.waitForIdle()
        val settingsBackBounds = composeRule.onNodeWithTag("settings_back_button").getBoundsInRoot()
        assertTrue(
            "Settings back button (${settingsBackBounds.top}) must sit below status bar ($expectedMinTopDp)",
            settingsBackBounds.top >= expectedMinTopDp
        )
    }
}
