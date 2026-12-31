package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.DataSourceMode
import com.example.data.model.MessageCategory
import com.example.data.model.SmsThread
import com.example.data.model.TransactionDirection
import com.example.ui.MessagesUiState
import com.example.ui.TransactionSummary
import com.example.ui.components.AppIcons
import com.example.ui.components.MoveCategorySheet
import com.example.ui.components.ThreadActionsSheet
import com.example.ui.components.colors
import com.example.ui.components.icon
import com.example.ui.components.initialsFor
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalCategoryPalette
import com.example.util.TimeFormatters

@Composable
fun InboxScreen(
    uiState: MessagesUiState,
    selectedThreadKeyForSplit: String?,
    onRequestSmsPermission: () -> Unit,
    onRequestDefaultSmsApp: () -> Unit = {},
    onEnableSamplePreview: () -> Unit,
    onExitSamplePreview: () -> Unit,
    onSelectCategory: (MessageCategory) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleArchiveView: (Boolean) -> Unit,
    onOpenThread: (SmsThread) -> Unit,
    onOpenCompose: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyOtp: (String) -> Unit,
    onCleanupExpiredOtps: () -> Unit,
    onRefreshInbox: () -> Unit,
    onToggleThreadSelection: (String) -> Unit,
    onSelectAllVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onPinSelected: () -> Unit,
    onToggleReadSelected: () -> Unit,
    onArchiveSelected: () -> Unit,
    onMoveSelectedCategory: (MessageCategory) -> Unit,
    onDeleteSelected: () -> Unit,
    onPinToggle: (String) -> Unit,
    onReadToggle: (SmsThread) -> Unit,
    onArchiveToggle: (SmsThread) -> Unit,
    onMoveCategory: (String, MessageCategory) -> Unit,
    onDeleteThread: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var sheetThread by remember { mutableStateOf<SmsThread?>(null) }
    var moveCategoryThread by remember { mutableStateOf<SmsThread?>(null) }
    var showBulkMoveSheet by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var dismissDefaultBanner by remember { mutableStateOf(false) }

    val haptics = LocalHapticFeedback.current
    val inSelectionMode = uiState.multiSelectedKeys.isNotEmpty()
    val selectedThreads = remember(uiState.multiSelectedKeys, uiState.activeThreads, uiState.archivedThreads) {
        (uiState.activeThreads + uiState.archivedThreads).filter { it.threadKey in uiState.multiSelectedKeys }
    }

    if (inSelectionMode) {
        BackHandler(onBack = onClearSelection)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (!uiState.showingArchived && !inSelectionMode) {
                ExtendedFloatingActionButton(
                    onClick = onOpenCompose,
                    icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    text = { Text(stringResource(R.string.start_chat)) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("start_chat_fab")
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = inSelectionMode,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                SelectionBottomActionBar(
                    selectedThreads = selectedThreads,
                    showingArchived = uiState.showingArchived,
                    onMoveCategory = { showBulkMoveSheet = true },
                    onPinToggle = onPinSelected,
                    onReadToggle = onToggleReadSelected,
                    onArchiveToggle = onArchiveSelected,
                    onDelete = onDeleteSelected
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top Selection Bar, Archived Header, or Search Pill Bar
            when {
                inSelectionMode -> {
                    val singleOtp = selectedThreads.singleOrNull()?.latestOtp
                    SelectionTopBar(
                        selectedCount = uiState.multiSelectedKeys.size,
                        allVisibleSelected = uiState.visibleThreads.isNotEmpty() &&
                            uiState.visibleThreads.all { it.threadKey in uiState.multiSelectedKeys },
                        singleOtp = singleOtp,
                        onClearSelection = onClearSelection,
                        onSelectAll = onSelectAllVisible,
                        onCopyOtp = onCopyOtp
                    )
                }
                uiState.showingArchived -> {
                    ArchivedTopBar(
                        onBack = { onToggleArchiveView(false) },
                        onOpenSettings = onOpenSettings
                    )
                }
                else -> {
                    SearchPillBar(
                        query = uiState.searchQuery,
                        onQueryChange = onSearchQueryChange,
                        archivedCount = uiState.archivedThreads.size,
                        menuExpanded = menuExpanded,
                        onMenuExpandedChange = { menuExpanded = it },
                        onOpenSettings = onOpenSettings,
                        onOpenArchived = { onToggleArchiveView(true) },
                        onRefresh = onRefreshInbox
                    )
                }
            }

            // Default SMS app quick-switch strip when not yet default handler
            AnimatedVisibility(
                visible = uiState.dataSourceMode == DataSourceMode.DEVICE_SMS &&
                    !uiState.isDefaultSmsApp &&
                    !uiState.showingArchived &&
                    !dismissDefaultBanner,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                DefaultSmsPromptBanner(
                    onSetDefault = onRequestDefaultSmsApp,
                    onDismiss = { dismissDefaultBanner = true }
                )
            }

            // Sample Preview Indicator Strip
            AnimatedVisibility(
                visible = uiState.dataSourceMode == DataSourceMode.SAMPLE_PREVIEW && !uiState.showingArchived,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                SampleModeBanner(
                    onConnectSms = onRequestSmsPermission,
                    onExitPreview = onExitSamplePreview
                )
            }

            // Category Filter Chips — directly controlled by "View messages by category"!
            AnimatedVisibility(
                visible = uiState.settings.viewByCategory &&
                    !uiState.showingArchived &&
                    uiState.dataSourceMode != DataSourceMode.PERMISSION_REQUIRED,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                CategoryFilterRow(
                    selectedCategory = uiState.selectedCategory,
                    unreadCounts = uiState.categoryUnreadCounts,
                    totalCounts = uiState.categoryTotalCounts,
                    showUnreadBadges = uiState.settings.showUnreadBadges,
                    onSelectCategory = onSelectCategory
                )
            }

            // Main Content
            if (uiState.dataSourceMode == DataSourceMode.PERMISSION_REQUIRED && !uiState.showingArchived) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        ConnectSmsHeroCard(
                            viewByCategoryEnabled = uiState.settings.viewByCategory,
                            onAllowSms = onRequestSmsPermission,
                            onPreviewSample = onEnableSamplePreview,
                            onOpenSettings = onOpenSettings
                        )
                    }
                    item {
                        CategoryOverviewGrid(onOpenSettings = onOpenSettings)
                    }
                }
            } else {
                AnimatedContent(
                    targetState = Triple(uiState.selectedCategory, uiState.showingArchived, uiState.searchQuery.isNotBlank()),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "inbox_list_transition",
                    modifier = Modifier.weight(1f)
                ) { (category, archived, isSearching) ->
                    if (uiState.visibleThreads.isEmpty()) {
                        if (uiState.isInitialLoading &&
                            !archived &&
                            !isSearching &&
                            uiState.dataSourceMode == DataSourceMode.DEVICE_SMS
                        ) {
                            InitialInboxLoadingPlaceholder()
                        } else {
                            EmptyInboxState(
                                category = category,
                                isArchived = archived,
                                isSearching = isSearching,
                                onOpenCompose = onOpenCompose,
                                onPreviewSample = if (uiState.dataSourceMode == DataSourceMode.DEVICE_SMS && uiState.activeThreads.isEmpty()) onEnableSamplePreview else null
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("conversations_list"),
                            contentPadding = PaddingValues(
                                top = 4.dp,
                                bottom = 96.dp
                            )
                        ) {
                            // Contextual OTP Cleanup Strip
                            if (!archived && !isSearching && category == MessageCategory.OTPS && uiState.expiredOtpKeys.isNotEmpty()) {
                                item(key = "otp_cleanup_strip") {
                                    ExpiredOtpStrip(
                                        expiredCount = uiState.expiredOtpKeys.size,
                                        onCleanup = onCleanupExpiredOtps
                                    )
                                }
                            }

                            // Contextual Transactions Summary Strip
                            if (!archived && !isSearching && category == MessageCategory.TRANSACTIONS && uiState.transactionSummary != null) {
                                item(key = "txn_summary_strip") {
                                    TransactionSummaryStrip(summary = uiState.transactionSummary)
                                }
                            }

                            // Small status note when View by Category is OFF
                            if (!archived && !uiState.settings.viewByCategory && !isSearching) {
                                item(key = "unified_inbox_banner") {
                                    UnifiedInboxNotice(onTurnOn = onOpenSettings)
                                }
                            }

                            items(
                                items = uiState.visibleThreads,
                                key = { it.threadKey }
                            ) { thread ->
                                val isChecked = thread.threadKey in uiState.multiSelectedKeys
                                ConversationRow(
                                    thread = thread,
                                    isSelected = thread.threadKey == selectedThreadKeyForSplit,
                                    isMultiSelectionMode = inSelectionMode,
                                    isChecked = isChecked,
                                    showCategoryTag = uiState.settings.viewByCategory &&
                                        uiState.settings.showCategoryTagsInAll &&
                                        category == MessageCategory.ALL &&
                                        !archived,
                                    showOtpCopyChip = uiState.settings.showOtpCopyChips,
                                    showTransactionPill = uiState.settings.showTransactionPills,
                                    onClick = {
                                        if (inSelectionMode) {
                                            onToggleThreadSelection(thread.threadKey)
                                        } else {
                                            onOpenThread(thread)
                                        }
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleThreadSelection(thread.threadKey)
                                    },
                                    onCopyOtp = onCopyOtp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    sheetThread?.let { thread ->
        ThreadActionsSheet(
            thread = thread,
            onDismiss = { sheetThread = null },
            onPinToggle = { onPinToggle(thread.threadKey) },
            onReadToggle = { onReadToggle(thread) },
            onArchiveToggle = { onArchiveToggle(thread) },
            onCopyOtp = onCopyOtp,
            onOpenMoveCategory = { moveCategoryThread = thread },
            onDelete = { onDeleteThread(thread.threadKey) }
        )
    }

    moveCategoryThread?.let { thread ->
        MoveCategorySheet(
            currentCategory = thread.category,
            onSelect = { newCat -> onMoveCategory(thread.threadKey, newCat) },
            onDismiss = { moveCategoryThread = null }
        )
    }

    if (showBulkMoveSheet && selectedThreads.isNotEmpty()) {
        val sharedCategory = selectedThreads.map { it.category }.distinct().singleOrNull()
            ?: MessageCategory.PERSONAL
        MoveCategorySheet(
            currentCategory = sharedCategory,
            onSelect = { newCat ->
                onMoveSelectedCategory(newCat)
                showBulkMoveSheet = false
            },
            onDismiss = { showBulkMoveSheet = false }
        )
    }
}

@Composable
private fun SearchPillBar(
    query: String,
    onQueryChange: (String) -> Unit,
    archivedCount: Int,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenArchived: () -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (query.isEmpty()) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.ChatBubble,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_placeholder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input")
                )
            }

            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("clear_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("open_settings_button")
                ) {
                    Icon(
                        imageVector = AppIcons.Tune,
                        contentDescription = stringResource(R.string.settings_tooltip),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Box {
                    IconButton(
                        onClick = { onMenuExpandedChange(true) },
                        modifier = Modifier.testTag("more_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.more_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { onMenuExpandedChange(false) }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_title)) },
                            leadingIcon = { Icon(AppIcons.Tune, contentDescription = null) },
                            onClick = {
                                onMenuExpandedChange(false)
                                onOpenSettings()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (archivedCount > 0) "${stringResource(R.string.archive)} ($archivedCount)"
                                    else stringResource(R.string.archive)
                                )
                            },
                            leadingIcon = { Icon(AppIcons.ArchiveOutlined, contentDescription = null) },
                            onClick = {
                                onMenuExpandedChange(false)
                                onOpenArchived()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.refresh_inbox)) },
                            leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                            onClick = {
                                onMenuExpandedChange(false)
                                onRefresh()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    allVisibleSelected: Boolean,
    singleOtp: String?,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onCopyOtp: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClearSelection,
                modifier = Modifier.testTag("selection_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear selection",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "$selectedCount selected",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .weight(1f)
                    .testTag("selection_count_text")
            )
            if (singleOtp != null) {
                IconButton(
                    onClick = { onCopyOtp(singleOtp) },
                    modifier = Modifier.testTag("selection_copy_otp_button")
                ) {
                    Icon(
                        imageVector = AppIcons.ContentCopy,
                        contentDescription = "Copy OTP",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            IconButton(
                onClick = onSelectAll,
                modifier = Modifier.testTag("selection_select_all_button")
            ) {
                Icon(
                    imageVector = AppIcons.SelectAll,
                    contentDescription = if (allVisibleSelected) "Deselect all" else "Select all",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun SelectionBottomActionBar(
    selectedThreads: List<SmsThread>,
    showingArchived: Boolean,
    onMoveCategory: () -> Unit,
    onPinToggle: () -> Unit,
    onReadToggle: () -> Unit,
    onArchiveToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val anyUnpinned = selectedThreads.any { !it.isPinned }
    val anyUnread = selectedThreads.any { it.isUnread }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("selection_bottom_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectionActionItem(
                icon = AppIcons.DriveFileMove,
                label = "Category",
                tint = MaterialTheme.colorScheme.primary,
                testTag = "bulk_move_category_button",
                onClick = onMoveCategory,
                modifier = Modifier.weight(1f)
            )
            SelectionActionItem(
                icon = AppIcons.PushPin,
                label = if (anyUnpinned) "Pin" else "Unpin",
                tint = MaterialTheme.colorScheme.onSurface,
                testTag = "bulk_pin_button",
                onClick = onPinToggle,
                modifier = Modifier.weight(1f)
            )
            SelectionActionItem(
                icon = if (anyUnread) AppIcons.MarkEmailRead else AppIcons.MarkEmailUnread,
                label = if (anyUnread) "Read" else "Unread",
                tint = MaterialTheme.colorScheme.onSurface,
                testTag = "bulk_read_button",
                onClick = onReadToggle,
                modifier = Modifier.weight(1f)
            )
            SelectionActionItem(
                icon = if (showingArchived) AppIcons.Unarchive else AppIcons.Archive,
                label = if (showingArchived) "Inbox" else "Archive",
                tint = MaterialTheme.colorScheme.onSurface,
                testTag = "bulk_archive_button",
                onClick = onArchiveToggle,
                modifier = Modifier.weight(1f)
            )
            SelectionActionItem(
                icon = AppIcons.DeleteOutline,
                label = "Delete",
                tint = MaterialTheme.colorScheme.error,
                testTag = "bulk_delete_button",
                onClick = onDelete,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SelectionActionItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ArchivedTopBar(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("archive_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Text(
            text = stringResource(R.string.archive),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
        )
        IconButton(onClick = onOpenSettings) {
            Icon(AppIcons.Tune, contentDescription = stringResource(R.string.settings_tooltip))
        }
    }
}

@Composable
private fun SampleModeBanner(
    onConnectSms: () -> Unit,
    onExitPreview: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.sample_mode_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onConnectSms,
                modifier = Modifier.testTag("connect_real_sms_button")
            ) {
                Text(
                    text = stringResource(R.string.connect_real_sms),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            IconButton(
                onClick = onExitPreview,
                modifier = Modifier.testTag("exit_preview_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.exit_preview),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun DefaultSmsPromptBanner(
    onSetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.Sms,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.set_default_sms_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.set_default_sms_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onSetDefault,
                modifier = Modifier.testTag("set_default_sms_banner_button")
            ) {
                Text(
                    text = stringResource(R.string.set_default_button),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_default_sms_banner_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryFilterRow(
    selectedCategory: MessageCategory,
    unreadCounts: Map<MessageCategory, Int>,
    totalCounts: Map<MessageCategory, Int>,
    showUnreadBadges: Boolean,
    onSelectCategory: (MessageCategory) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("category_chips_row"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(MessageCategory.entries, key = { it.id }) { category ->
            val selected = category == selectedCategory
            val colors = category.colors()
            val unread = unreadCounts[category] ?: 0
            val total = totalCounts[category] ?: 0

            val containerColor = when {
                selected -> colors.background
                else -> MaterialTheme.colorScheme.surfaceContainerLowest
            }
            val contentColor = when {
                selected -> colors.foreground
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val borderColor = if (selected) colors.foreground.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outlineVariant

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = containerColor,
                modifier = Modifier
                    .height(48.dp)
                    .border(width = 1.dp, color = borderColor, shape = RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectCategory(category) }
                    .testTag("category_chip_${category.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = category.icon(selected),
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = category.displayName,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = contentColor,
                        maxLines = 1
                    )
                    if (showUnreadBadges && unread > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) colors.foreground else MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = unread.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) colors.background else MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    } else if (selected && total > 0 && !showUnreadBadges) {
                        Text(
                            text = total.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    thread: SmsThread,
    isSelected: Boolean,
    isMultiSelectionMode: Boolean,
    isChecked: Boolean,
    showCategoryTag: Boolean,
    showOtpCopyChip: Boolean,
    showTransactionPill: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopyOtp: (String) -> Unit
) {
    val categoryColors = thread.category.colors()
    val palette = LocalCategoryPalette.current
    val rowBg = when {
        isChecked -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f)
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else -> Color.Transparent
    }
    val rowShape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .then(
                if (isChecked) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        shape = rowShape
                    )
                } else {
                    Modifier
                }
            )
            .clip(rowShape)
            .background(rowBg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 10.dp, vertical = 12.dp)
            .testTag("thread_row_${thread.threadKey}"),
        verticalAlignment = Alignment.Top
    ) {
        // Avatar / Selection Checkmark
        val avatarShape = if (isChecked || thread.isPhoneNumber) CircleShape else RoundedCornerShape(16.dp)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(avatarShape)
                .background(if (isChecked) MaterialTheme.colorScheme.primary else categoryColors.background)
                .then(
                    if (isMultiSelectionMode && !isChecked) {
                        Modifier.border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = avatarShape
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isChecked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp)
                )
            } else if (thread.category == MessageCategory.PERSONAL && thread.isPhoneNumber) {
                Text(
                    text = initialsFor(thread.displayName),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = categoryColors.foreground
                )
            } else {
                Icon(
                    imageVector = thread.category.icon(true),
                    contentDescription = thread.category.displayName,
                    tint = categoryColors.foreground,
                    modifier = Modifier.size(23.dp)
                )
            }
        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = thread.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (thread.isUnread) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (thread.isPinned) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = AppIcons.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = TimeFormatters.formatRelative(thread.lastTimestampMillis),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (thread.isUnread) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = if (thread.isUnread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(3.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val previewPrefix = if (thread.latestMessage.isOutgoing) "You: " else ""
                Text(
                    text = previewPrefix + thread.latestMessage.body.replace("\n", " "),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (thread.isUnread) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = if (thread.isUnread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (thread.isUnread) {
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }

            val showOtpAction = showOtpCopyChip && thread.latestOtp != null && thread.category == MessageCategory.OTPS
            val showTxn = showTransactionPill && thread.latestTransaction != null && thread.category == MessageCategory.TRANSACTIONS

            if (showOtpAction || showTxn || showCategoryTag || thread.isOtpExpired) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showOtpAction && thread.latestOtp != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = categoryColors.background,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .border(1.dp, categoryColors.foreground.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onCopyOtp(thread.latestOtp) }
                                .testTag("copy_otp_chip_${thread.threadKey}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.ContentCopy,
                                    contentDescription = "Copy OTP",
                                    tint = categoryColors.foreground,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${stringResource(R.string.copy_otp)} ${thread.latestOtp}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = categoryColors.foreground
                                )
                            }
                        }
                    }

                    if (showTxn && thread.latestTransaction != null) {
                        val txn = thread.latestTransaction
                        val amtColor = when (txn.direction) {
                            TransactionDirection.DEBIT -> palette.debit
                            TransactionDirection.CREDIT -> palette.credit
                            TransactionDirection.UNKNOWN -> categoryColors.foreground
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = amtColor.copy(alpha = 0.11f)
                        ) {
                            Text(
                                text = txn.amountDisplay,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = amtColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (showCategoryTag) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = categoryColors.background.copy(alpha = 0.75f)
                        ) {
                            Text(
                                text = thread.category.displayName,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = categoryColors.foreground,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (thread.isOtpExpired) {
                        Text(
                            text = "Expired",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpiredOtpStrip(
    expiredCount: Int,
    onCleanup: () -> Unit
) {
    val palette = LocalCategoryPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = palette.otpBg.copy(alpha = 0.75f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.AutoDelete,
                contentDescription = null,
                tint = palette.otpFg,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "$expiredCount OTP${if (expiredCount == 1) "" else "s"} older than 24 hrs",
                style = MaterialTheme.typography.labelLarge,
                color = palette.otpFg,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onCleanup,
                modifier = Modifier.testTag("cleanup_expired_otps_button")
            ) {
                Text(
                    text = "Clean up",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = palette.otpFg
                )
            }
        }
    }
}

@Composable
private fun TransactionSummaryStrip(summary: TransactionSummary) {
    val palette = LocalCategoryPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.debit.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.TrendingDown,
                        contentDescription = null,
                        tint = palette.debit,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = "Spent",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = TimeFormatters.formatCurrencyTotal(summary.currencySymbol, summary.totalDebited),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.credit.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.TrendingUp,
                        contentDescription = null,
                        tint = palette.credit,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = "Received",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = TimeFormatters.formatCurrencyTotal(summary.currencySymbol, summary.totalCredited),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun UnifiedInboxNotice(onTurnOn: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.GridView,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Category tabs are turned off",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onTurnOn, modifier = Modifier.testTag("turn_on_categories_inline")) {
                Text("Turn on")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectSmsHeroCard(
    viewByCategoryEnabled: Boolean,
    onAllowSms: () -> Unit,
    onPreviewSample: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
            MaterialTheme.colorScheme.surfaceContainerLow
        )
    )
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(gradient)
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                RoundedCornerShape(28.dp)
            )
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Sms,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.connect_sms_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (viewByCategoryEnabled) "Category view is ON" else "Category view is OFF",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.connect_sms_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MessageCategory.assignableEntries.forEach { cat ->
                    val colors = cat.colors()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.background
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = cat.icon(true),
                                contentDescription = null,
                                tint = colors.foreground,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = cat.displayName,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.foreground
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAllowSms,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("allow_sms_button")
            ) {
                Text(
                    text = stringResource(R.string.allow_sms_access),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onPreviewSample,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("preview_sample_button")
                ) {
                    Icon(
                        imageVector = AppIcons.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Preview inbox",
                        maxLines = 1
                    )
                }
                FilledTonalButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hero_settings_button")
                ) {
                    Icon(
                        imageVector = AppIcons.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Settings",
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryOverviewGrid(onOpenSettings: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "What gets sorted automatically",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        val descriptions = mapOf(
            MessageCategory.PERSONAL to "Chats from contacts & friends",
            MessageCategory.TRANSACTIONS to "Bank alerts, UPI debits & credits with amounts",
            MessageCategory.OTPS to "Verification codes with 1-tap copy & 24h cleanup",
            MessageCategory.OFFERS to "Coupons, cashback & store promotions",
            MessageCategory.UPDATES to "Deliveries, flights, PNR & bill reminders"
        )
        MessageCategory.assignableEntries.forEach { cat ->
            val colors = cat.colors()
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenSettings)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.background),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = cat.icon(true),
                            contentDescription = null,
                            tint = colors.foreground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cat.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = descriptions[cat].orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(72.dp))
    }
}

@Composable
private fun EmptyInboxState(
    category: MessageCategory,
    isArchived: Boolean,
    isSearching: Boolean,
    onOpenCompose: () -> Unit,
    onPreviewSample: (() -> Unit)?
) {
    val colors = category.colors()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.background),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isSearching -> Icons.Rounded.Search
                        isArchived -> AppIcons.ArchiveOutlined
                        else -> category.icon(false)
                    },
                    contentDescription = null,
                    tint = colors.foreground,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = when {
                    isSearching -> stringResource(R.string.empty_search_title)
                    isArchived -> stringResource(R.string.empty_archive_title)
                    category == MessageCategory.ALL -> stringResource(R.string.empty_inbox_title)
                    else -> stringResource(R.string.empty_category_title, category.displayName)
                },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = when {
                    isSearching -> stringResource(R.string.empty_search_body)
                    isArchived -> stringResource(R.string.empty_archive_body)
                    category == MessageCategory.ALL -> stringResource(R.string.empty_inbox_body)
                    else -> stringResource(R.string.empty_category_body)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (!isSearching && !isArchived && onPreviewSample != null) {
                Spacer(Modifier.height(6.dp))
                FilledTonalButton(
                    onClick = onPreviewSample,
                    modifier = Modifier.testTag("empty_preview_sample_button")
                ) {
                    Icon(AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.preview_sample_inbox))
                }
            } else if (!isSearching && !isArchived && category == MessageCategory.ALL) {
                Spacer(Modifier.height(6.dp))
                Button(onClick = onOpenCompose) {
                    Text(stringResource(R.string.start_chat))
                }
            }
        }
    }
}

@Composable
private fun InitialInboxLoadingPlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        repeat(6) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                    )
                }
            }
        }
    }
}
