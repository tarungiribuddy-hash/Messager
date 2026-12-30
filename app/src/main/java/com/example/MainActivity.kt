package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.ui.MessagesUiState
import com.example.ui.MessagesViewModel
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

class MainActivity : ComponentActivity() {

    private var appViewModel: MessagesViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = (application as MessagesApp).container.messagesRepository
        val factory = MessagesViewModel.Factory(repository)

        setContent {
            MessagesTheme {
                val vm: MessagesViewModel = viewModel(factory = factory)
                appViewModel = vm
                MessagesRoot(viewModel = vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appViewModel?.refreshInbox(showToast = false)
    }
}

@Composable
private fun MessagesRoot(viewModel: MessagesViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()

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
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.READ_SMS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.READ_CONTACTS
            )
        )
    }

    val copyOtpToClipboard: (String) -> Unit = { code ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("OTP Code", code))
        scope.launch {
            snackbarHostState.showSnackbar("Copied code $code")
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
                                onEnableSamplePreview = viewModel::enableSamplePreview,
                                onExitSamplePreview = viewModel::exitSamplePreview,
                                onSelectCategory = viewModel::selectCategory,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onToggleArchiveView = viewModel::setShowingArchived,
                                onOpenThread = { thread -> viewModel.selectThread(thread.threadKey) },
                                onOpenCompose = { navController.navigate(ROUTE_COMPOSE) },
                                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                onCopyOtp = copyOtpToClipboard,
                                onCleanupExpiredOtps = viewModel::cleanupExpiredOtps,
                                onRefreshInbox = { viewModel.refreshInbox(showToast = true) },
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
                            onEnableSamplePreview = viewModel::enableSamplePreview,
                            onExitSamplePreview = viewModel::exitSamplePreview,
                            onSelectCategory = viewModel::selectCategory,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onToggleArchiveView = viewModel::setShowingArchived,
                            onOpenThread = { thread ->
                                viewModel.selectThread(thread.threadKey)
                                navController.navigate("$ROUTE_CONVERSATION/${Uri.encode(thread.threadKey)}")
                            },
                            onOpenCompose = { navController.navigate(ROUTE_COMPOSE) },
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onCopyOtp = copyOtpToClipboard,
                            onCleanupExpiredOtps = viewModel::cleanupExpiredOtps,
                            onRefreshInbox = { viewModel.refreshInbox(showToast = true) },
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
                val key = encoded?.let { Uri.decode(it) }
                val thread = uiState.activeThreads.firstOrNull { it.threadKey == key }
                    ?: uiState.archivedThreads.firstOrNull { it.threadKey == key }

                if (thread != null) {
                    ConversationScreen(
                        thread = thread,
                        showBackButton = true,
                        onBack = { navController.popBackStack() },
                        onSendMessage = { addr, body -> viewModel.sendMessage(addr, body) },
                        onCopyOtp = copyOtpToClipboard,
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
                    }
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
                    imageVector = Icons.Rounded.Forum,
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
