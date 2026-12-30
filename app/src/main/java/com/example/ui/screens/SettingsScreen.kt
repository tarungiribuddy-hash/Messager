package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DataSourceMode
import com.example.data.model.MessageCategory
import com.example.ui.MessagesUiState
import com.example.ui.components.colors
import com.example.ui.components.icon

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MessagesUiState,
    onBack: () -> Unit,
    onToggleViewByCategory: (Boolean) -> Unit,
    onSelectPrimaryCategory: (MessageCategory) -> Unit,
    onToggleAutoDeleteOtps: (Boolean) -> Unit,
    onToggleOtpCopyChips: (Boolean) -> Unit,
    onToggleTransactionPills: (Boolean) -> Unit,
    onToggleUnreadBadges: (Boolean) -> Unit,
    onToggleCategoryTagsInAll: (Boolean) -> Unit,
    onRequestSmsPermission: () -> Unit,
    onRequestDefaultSmsApp: () -> Unit = {},
    onEnableSamplePreview: () -> Unit,
    onExitSamplePreview: () -> Unit,
    onRefreshInbox: () -> Unit,
    onResetCategoryRules: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val settings = uiState.settings
    var showPrimaryDialog by remember { mutableStateOf(false) }
    var guideExpanded by remember { mutableStateOf(true) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Live Toggle Card for "View messages by category"
            item {
                val cardColor by animateColorAsState(
                    targetValue = if (settings.viewByCategory) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    label = "hero_toggle_color"
                )
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = cardColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (settings.viewByCategory) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GridView,
                                    contentDescription = null,
                                    tint = if (settings.viewByCategory) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.setting_view_by_category),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (settings.viewByCategory) "Turned ON in your inbox" else "Turned OFF · Unified list",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (settings.viewByCategory) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.viewByCategory,
                                onCheckedChange = onToggleViewByCategory,
                                modifier = Modifier.testTag("toggle_view_by_category")
                            )
                        }

                        AnimatedVisibility(visible = settings.viewByCategory) {
                            Column {
                                Spacer(Modifier.height(14.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MessageCategory.entries.forEach { cat ->
                                        val colors = cat.colors()
                                        Surface(
                                            shape = RoundedCornerShape(9.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLowest
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Organization Controls
            item {
                SectionLabel("Category options")
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ClickableSettingRow(
                            icon = Icons.Rounded.Tab,
                            title = stringResource(R.string.setting_primary_category),
                            subtitle = "Opens on \"${settings.primaryCategory.displayName}\" tab",
                            testTag = "setting_primary_category",
                            onClick = { showPrimaryDialog = true }
                        )
                        SettingsDivider()
                        SwitchSettingRow(
                            icon = Icons.Rounded.AutoDelete,
                            title = stringResource(R.string.setting_auto_delete_otp),
                            subtitle = stringResource(R.string.setting_auto_delete_otp_desc),
                            checked = settings.autoDeleteExpiredOtps,
                            testTag = "toggle_auto_delete_otps",
                            onCheckedChange = onToggleAutoDeleteOtps
                        )
                        SettingsDivider()
                        SwitchSettingRow(
                            icon = Icons.Rounded.ContentCopy,
                            title = stringResource(R.string.setting_otp_copy_chips),
                            subtitle = stringResource(R.string.setting_otp_copy_chips_desc),
                            checked = settings.showOtpCopyChips,
                            testTag = "toggle_otp_copy_chips",
                            onCheckedChange = onToggleOtpCopyChips
                        )
                        SettingsDivider()
                        SwitchSettingRow(
                            icon = Icons.Rounded.Payments,
                            title = stringResource(R.string.setting_amount_pills),
                            subtitle = stringResource(R.string.setting_amount_pills_desc),
                            checked = settings.showTransactionPills,
                            testTag = "toggle_transaction_pills",
                            onCheckedChange = onToggleTransactionPills
                        )
                        SettingsDivider()
                        SwitchSettingRow(
                            icon = Icons.Rounded.MarkChatUnread,
                            title = stringResource(R.string.setting_unread_badges),
                            subtitle = stringResource(R.string.setting_unread_badges_desc),
                            checked = settings.showUnreadBadges,
                            testTag = "toggle_unread_badges",
                            onCheckedChange = onToggleUnreadBadges
                        )
                        SettingsDivider()
                        SwitchSettingRow(
                            icon = Icons.Rounded.Label,
                            title = stringResource(R.string.setting_category_badges_all),
                            subtitle = stringResource(R.string.setting_category_badges_all_desc),
                            checked = settings.showCategoryTagsInAll,
                            testTag = "toggle_category_tags_all",
                            onCheckedChange = onToggleCategoryTagsInAll
                        )
                    }
                }
            }

            // Data Source & Permissions
            item {
                SectionLabel("Inbox source & rules")
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ClickableSettingRow(
                            icon = if (uiState.isDefaultSmsApp) Icons.Rounded.CheckCircle else Icons.Rounded.Sms,
                            title = if (uiState.isDefaultSmsApp) {
                                stringResource(R.string.default_sms_active_title)
                            } else {
                                stringResource(R.string.set_default_sms_title)
                            },
                            subtitle = if (uiState.isDefaultSmsApp) {
                                stringResource(R.string.default_sms_active_subtitle)
                            } else {
                                stringResource(R.string.set_default_sms_subtitle)
                            },
                            testTag = "setting_default_sms_app",
                            onClick = onRequestDefaultSmsApp
                        )
                        SettingsDivider()
                        val statusTitle = when (uiState.dataSourceMode) {
                            DataSourceMode.DEVICE_SMS -> "Connected to phone SMS & MMS"
                            DataSourceMode.SAMPLE_PREVIEW -> "Sample preview mode active"
                            DataSourceMode.PERMISSION_REQUIRED -> "SMS permission needed"
                        }
                        val statusSubtitle = when (uiState.dataSourceMode) {
                            DataSourceMode.DEVICE_SMS -> "Showing ${uiState.activeThreads.size} real conversations on-device"
                            DataSourceMode.SAMPLE_PREVIEW -> "Showing sample messages to test category sorting"
                            DataSourceMode.PERMISSION_REQUIRED -> "Grant SMS access to categorize your real texts"
                        }
                        ClickableSettingRow(
                            icon = if (uiState.dataSourceMode == DataSourceMode.DEVICE_SMS) Icons.Rounded.CheckCircle else Icons.Rounded.Sms,
                            title = statusTitle,
                            subtitle = statusSubtitle,
                            testTag = "setting_sms_source",
                            onClick = {
                                if (uiState.dataSourceMode == DataSourceMode.DEVICE_SMS) onRefreshInbox()
                                else onRequestSmsPermission()
                            }
                        )
                        SettingsDivider()
                        if (uiState.dataSourceMode == DataSourceMode.SAMPLE_PREVIEW) {
                            ClickableSettingRow(
                                icon = Icons.Rounded.AutoAwesome,
                                title = "Exit sample preview",
                                subtitle = "Clear sample messages and return to phone SMS",
                                testTag = "setting_exit_preview",
                                onClick = onExitSamplePreview
                            )
                        } else {
                            ClickableSettingRow(
                                icon = Icons.Rounded.AutoAwesome,
                                title = stringResource(R.string.preview_sample_inbox),
                                subtitle = "Test all 5 category tabs with sample SMS messages",
                                testTag = "setting_enable_preview",
                                onClick = onEnableSamplePreview
                            )
                        }
                        SettingsDivider()
                        ClickableSettingRow(
                            icon = Icons.Rounded.Refresh,
                            title = stringResource(R.string.open_app_settings),
                            subtitle = "Manage SMS & Contacts permissions in Android Settings",
                            testTag = "setting_open_android_settings",
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                context.startActivity(intent)
                            }
                        )
                        SettingsDivider()
                        ClickableSettingRow(
                            icon = Icons.Rounded.RestartAlt,
                            title = stringResource(R.string.reset_rules),
                            subtitle = "Revert manually moved senders back to auto-categorization",
                            testTag = "setting_reset_rules",
                            onClick = onResetCategoryRules
                        )
                    }
                }
            }

            // RCS & Google Messages Compatibility Note
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sms,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.rcs_info_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Text(
                            text = stringResource(R.string.rcs_info_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Helpful Phone Guide Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { guideExpanded = !guideExpanded }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HelpOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.guide_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.guide_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (guideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (guideExpanded) "Collapse" else "Expand",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedVisibility(visible = guideExpanded) {
                            Text(
                                text = stringResource(R.string.guide_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 16.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPrimaryDialog) {
        AlertDialog(
            onDismissRequest = { showPrimaryDialog = false },
            title = { Text(stringResource(R.string.setting_primary_category)) },
            text = {
                Column {
                    listOf(MessageCategory.ALL, MessageCategory.PERSONAL).forEach { cat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectPrimaryCategory(cat)
                                    showPrimaryDialog = false
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.primaryCategory == cat,
                                onClick = {
                                    onSelectPrimaryCategory(cat)
                                    showPrimaryDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(cat.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (cat == MessageCategory.ALL) "Show every conversation together with tabs"
                                    else "Focus on real people first",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrimaryDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    )
}

@Composable
private fun SwitchSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun ClickableSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
