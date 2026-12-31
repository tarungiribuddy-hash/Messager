package com.example

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Telephony
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.categorizer.SmsCategorizer
import com.example.ui.MessagesUiState
import com.example.ui.MessagesViewModel
import com.example.ui.components.AppIcons
import com.example.ui.screens.ComposeMessageScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MessagesTheme
import kotlinx.coroutines.launch

private const val ROUTE_INBOX = "inbox"
private const val ROUTE_CONVERSATION = "conversation"
private const val ROUTE_COMPOSE = "compose"
private const val ROUTE_SETTINGS = "settings"

data class IncomingSmsPrefill(
    val recipient: String,
    val body: String
)

internal fun encodeRouteKey(rawKey: String): String =
    Base64.encodeToString(
        rawKey.toByteArray(Charsets.UTF_8),
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    )

private val URL_SAFE_BASE64_PATTERN = Regex("""^[A-Za-z0-9\-_]+$""")

internal fun decodeRouteKey(encoded: String?): String? {
    if (encoded.isNullOrBlank() || !URL_SAFE_BASE64_PATTERN.matches(encoded)) return null
    return try {
        String(
            Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
            Charsets.UTF_8
        )
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun parseSafeSmsIntent(intent: Intent?): IncomingSmsPrefill? {
    if (intent == null) return null
    if (intent.action == Intent.ACTION_SEND) {
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val safeBody = SmsCategorizer.sanitizeBody(sharedText)
        return if (safeBody.isEmpty()) null else IncomingSmsPrefill(recipient = "", body = safeBody)
    }
    if (intent.action != Intent.ACTION_SENDTO) return null
    val data = intent.data ?: return null
    val scheme = data.scheme?.lowercase() ?: return null
    if (scheme != "sms" && scheme != "smsto" && scheme != "mms" && scheme != "mmsto") return null
    val rawRecipient = data.schemeSpecificPart.orEmpty().substringBefore("?")
    val safeRecipient = SmsCategorizer.sanitizeDialerNumber(rawRecipient).orEmpty()
    val rawBody = intent.getStringExtra("sms_body").orEmpty()
    val safeBody = SmsCategorizer.sanitizeBody(rawBody)
    if (safeRecipient.isEmpty() && safeBody.isEmpty()) return null
    return IncomingSmsPrefill(recipient = safeRecipient, body = safeBody)
}

class MainActivity : ComponentActivity() {

    private var appViewModel: MessagesViewModel? = null
    private var pendingPrefill by mutableStateOf<IncomingSmsPrefill?>(null)
    private var skipInitialResumeRefresh = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingPrefill = parseSafeSmsIntent(intent)
        skipInitialResumeRefresh = true

        val repository = (application as MessagesApp).container.messagesRepository
        val factory = MessagesViewModel.Factory(repository)

        setContent {
            MessagesTheme {
                val vm: MessagesViewModel = viewModel(factory = factory)
                appViewModel = vm
                MessagesRoot(
                    viewModel = vm,
                    incomingPrefill = pendingPrefill,
                    onConsumePrefill = { pendingPrefill = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingPrefill = parseSafeSmsIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (skipInitialResumeRefresh) {
            skipInitialResumeRefresh = false
            return
        }
        appViewModel?.refreshInbox(showToast = false, force = false)
    }
}

@Composable
private fun MessagesRoot(
    viewModel: MessagesViewModel,
    incomingPrefill: IncomingSmsPrefill? = null,
    onConsumePrefill: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    var composeRecipient by remember { mutableStateOf("") }
    var composeBody by remember { mutableStateOf("") }

    LaunchedEffect(incomingPrefill) {
        if (incomingPrefill != null) {
            composeRecipient = incomingPrefill.recipient
            composeBody = incomingPrefill.body
            onConsumePrefill()
            navController.navigate(ROUTE_COMPOSE)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val readGranted = grants[Manifest.permission.READ_SMS] == true
        if (readGranted) {
            viewModel.onSmsPermissionsGranted()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("SMS permission is needed to read your phone's messages.")
            }
        }
    }

    val requestSmsPermissions: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.READ_SMS)
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.RECEIVE_SMS)
            add(Manifest.permission.RECEIVE_MMS)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    val defaultSmsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.refreshDefaultSmsStatus()
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onSmsPermissionsGranted()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        } else {
            viewModel.refreshInbox(showToast = false)
        }
    }

    val requestDefaultSmsApp: () -> Unit = {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_SMS)) {
                    defaultSmsLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS))
                } else {
                    val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
                        putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, context.packageName)
                    }
                    defaultSmsLauncher.launch(intent)
                }
            } else {
                val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
                    putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, context.packageName)
                }
                defaultSmsLauncher.launch(intent)
            }
        } catch (_: Exception) {
            scope.launch {
                snackbarHostState.showSnackbar("Open Android Default apps settings to choose Messages.")
            }
        }
    }

    val copyOtpToClipboard: (String) -> Unit = { code ->
        val safeCode = code.filter { it.isDigit() }.take(10)
        if (safeCode.isNotEmpty()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("OTP Code", safeCode).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    description.extras = PersistableBundle().apply {
                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
            }
            clipboard.setPrimaryClip(clip)
            scope.launch {
                snackbarHostState.showSnackbar("Copied code $safeCode")
            }
        }
    }

    val copyTextToClipboard: (String) -> Unit = { text ->
        val safeText = SmsCategorizer.sanitizeBody(text)
        if (safeText.isNotEmpty()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Message text", safeText))
            scope.launch {
                snackbarHostState.showSnackbar("Copied to clipboard")
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = ROUTE_INBOX,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(ROUTE_INBOX) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWideScreen = maxWidth >= 700.dp
                    if (isWideScreen) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            InboxScreen(
                                uiState = uiState,
                                selectedThreadKeyForSplit = uiState.selectedThreadKey,
                                onRequestSmsPermission = requestSmsPermissions,
                                onRequestDefaultSmsApp = requestDefaultSmsApp,
                                onEnableSamplePreview = viewModel::enableSamplePreview,
                                onExitSamplePreview = viewModel::exitSamplePreview,
                                onSelectCategory = viewModel::selectCategory,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onToggleArchiveView = viewModel::setShowingArchived,
                                onOpenThread = { thread -> viewModel.selectThread(thread.threadKey) },
                                onOpenCompose = {
                                    composeRecipient = ""
                                    composeBody = ""
                                    navController.navigate(ROUTE_COMPOSE)
                                },
                                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                onCopyOtp = copyOtpToClipboard,
                                onCleanupExpiredOtps = viewModel::cleanupExpiredOtps,
                                onRefreshInbox = { viewModel.refreshInbox(showToast = true) },
                                onToggleThreadSelection = viewModel::toggleThreadSelection,
                                onSelectAllVisible = viewModel::selectAllVisibleThreads,
                                onClearSelection = viewModel::clearThreadSelection,
                                onPinSelected = viewModel::togglePinSelected,
                                onToggleReadSelected = viewModel::toggleReadSelected,
                                onArchiveSelected = viewModel::toggleArchiveSelected,
                                onMoveSelectedCategory = viewModel::moveSelectedToCategory,
                                onDeleteSelected = viewModel::deleteSelected,
                                onPinToggle = viewModel::togglePin,
                                onReadToggle = viewModel::toggleReadState,
                                onArchiveToggle = viewModel::toggleArchive,
                                onMoveCategory = viewModel::moveThreadToCategory,
                                onDeleteThread = viewModel::deleteThread,
                                modifier = Modifier
                                    .width(380.dp)
                                    .fillMaxHeight()
                            )
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            val detailThread = viewModel.getThreadByKey(uiState.selectedThreadKey)
                            if (detailThread != null) {
                                ConversationScreen(
                                    thread = detailThread,
                                    showBackButton = false,
                                    onBack = { viewModel.selectThread(null) },
                                    onSendMessage = { addr, body -> viewModel.sendMessage(addr, body) },
                                    onCopyOtp = copyOtpToClipboard,
                                    onCopyText = copyTextToClipboard,
                                    onCall = viewModel::openDialer,
                                    onPinToggle = { viewModel.togglePin(detailThread.threadKey) },
                                    onReadToggle = { viewModel.toggleReadState(detailThread) },
                                    onArchiveToggle = { viewModel.toggleArchive(detailThread) },
                                    onMoveCategory = { cat -> viewModel.moveThreadToCategory(detailThread.threadKey, cat) },
                                    onDelete = { viewModel.deleteThread(detailThread.threadKey) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            } else {
                                EmptyDetailPane(
                                    uiState = uiState,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    } else {
                        InboxScreen(
                            uiState = uiState,
                            selectedThreadKeyForSplit = null,
                            onRequestSmsPermission = requestSmsPermissions,
                            onRequestDefaultSmsApp = requestDefaultSmsApp,
                            onEnableSamplePreview = viewModel::enableSamplePreview,
                            onExitSamplePreview = viewModel::exitSamplePreview,
                            onSelectCategory = viewModel::selectCategory,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onToggleArchiveView = viewModel::setShowingArchived,
                            onOpenThread = { thread ->
                                viewModel.selectThread(thread.threadKey)
                                navController.navigate("$ROUTE_CONVERSATION/${encodeRouteKey(thread.threadKey)}")
                            },
                            onOpenCompose = {
                                composeRecipient = ""
                                composeBody = ""
                                navController.navigate(ROUTE_COMPOSE)
                            },
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onCopyOtp = copyOtpToClipboard,
                            onCleanupExpiredOtps = viewModel::cleanupExpiredOtps,
                            onRefreshInbox = { viewModel.refreshInbox(showToast = true) },
                            onToggleThreadSelection = viewModel::toggleThreadSelection,
                            onSelectAllVisible = viewModel::selectAllVisibleThreads,
                            onClearSelection = viewModel::clearThreadSelection,
                            onPinSelected = viewModel::togglePinSelected,
                            onToggleReadSelected = viewModel::toggleReadSelected,
                            onArchiveSelected = viewModel::toggleArchiveSelected,
                            onMoveSelectedCategory = viewModel::moveSelectedToCategory,
                            onDeleteSelected = viewModel::deleteSelected,
                            onPinToggle = viewModel::togglePin,
                            onReadToggle = viewModel::toggleReadState,
                            onArchiveToggle = viewModel::toggleArchive,
                            onMoveCategory = viewModel::moveThreadToCategory,
                            onDeleteThread = viewModel::deleteThread
                        )
                    }
                }
            }

            composable(
                route = "$ROUTE_CONVERSATION/{threadKey}",
                arguments = listOf(navArgument("threadKey") { type = NavType.StringType })
            ) { backStackEntry ->
                val encoded = backStackEntry.arguments?.getString("threadKey")
                val key = decodeRouteKey(encoded)
                val thread = key?.let { k ->
                    uiState.activeThreads.firstOrNull { it.threadKey == k }
                        ?: uiState.archivedThreads.firstOrNull { it.threadKey == k }
                }

                if (thread != null) {
                    ConversationScreen(
                        thread = thread,
                        showBackButton = true,
                        onBack = { navController.popBackStack() },
                        onSendMessage = { addr, body -> viewModel.sendMessage(addr, body) },
                        onCopyOtp = copyOtpToClipboard,
                        onCopyText = copyTextToClipboard,
                        onCall = viewModel::openDialer,
                        onPinToggle = { viewModel.togglePin(thread.threadKey) },
                        onReadToggle = { viewModel.toggleReadState(thread) },
                        onArchiveToggle = { viewModel.toggleArchive(thread) },
                        onMoveCategory = { cat -> viewModel.moveThreadToCategory(thread.threadKey, cat) },
                        onDelete = { viewModel.deleteThread(thread.threadKey) }
                    )
                } else {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                }
            }

            composable(ROUTE_COMPOSE) {
                ComposeMessageScreen(
                    contactSuggestions = uiState.contactSuggestions,
                    onQueryContacts = viewModel::loadContacts,
                    onBack = { navController.popBackStack() },
                    onSend = { recipient, body ->
                        viewModel.sendMessage(recipient, body) {
                            navController.popBackStack()
                        }
                    },
                    initialRecipient = composeRecipient,
                    initialBody = composeBody
                )
            }

            composable(ROUTE_SETTINGS) {
                SettingsScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onToggleViewByCategory = viewModel::setViewByCategory,
                    onSelectPrimaryCategory = viewModel::setPrimaryCategory,
                    onToggleAutoDeleteOtps = viewModel::setAutoDeleteExpiredOtps,
                    onToggleOtpCopyChips = viewModel::setShowOtpCopyChips,
                    onToggleTransactionPills = viewModel::setShowTransactionPills,
                    onToggleUnreadBadges = viewModel::setShowUnreadBadges,
                    onToggleCategoryTagsInAll = viewModel::setShowCategoryTagsInAll,
                    onRequestSmsPermission = requestSmsPermissions,
                    onRequestDefaultSmsApp = requestDefaultSmsApp,
                    onEnableSamplePreview = {
                        viewModel.enableSamplePreview()
                        navController.popBackStack()
                    },
                    onExitSamplePreview = viewModel::exitSamplePreview,
                    onRefreshInbox = { viewModel.refreshInbox(showToast = true) },
                    onResetCategoryRules = viewModel::resetCategoryRules
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
        )
    }
}

@Composable
private fun EmptyDetailPane(
    uiState: MessagesUiState,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Forum,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.select_detail_prompt),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (uiState.settings.viewByCategory) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Viewing ${uiState.selectedCategory.displayName} messages",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}
