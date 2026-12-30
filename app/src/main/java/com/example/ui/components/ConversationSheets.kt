package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MessageCategory
import com.example.data.model.SmsThread

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadActionsSheet(
    thread: SmsThread,
    onDismiss: () -> Unit,
    onPinToggle: () -> Unit,
    onReadToggle: () -> Unit,
    onArchiveToggle: () -> Unit,
    onCopyOtp: (String) -> Unit,
    onOpenMoveCategory: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val catColors = thread.category.colors()
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(catColors.background),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = thread.category.icon(true),
                        contentDescription = null,
                        tint = catColors.foreground,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = thread.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${thread.category.displayName} · ${thread.address}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            if (thread.latestOtp != null) {
                SheetActionRow(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy OTP (${thread.latestOtp})",
                    testTag = "sheet_copy_otp",
                    onClick = {
                        onCopyOtp(thread.latestOtp)
                        onDismiss()
                    }
                )
            }
            SheetActionRow(
                icon = Icons.Rounded.DriveFileMove,
                label = stringResource(R.string.action_move_category),
                testTag = "sheet_move_category",
                onClick = {
                    onDismiss()
                    onOpenMoveCategory()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.PushPin,
                label = stringResource(if (thread.isPinned) R.string.action_unpin else R.string.action_pin),
                testTag = "sheet_pin",
                onClick = {
                    onPinToggle()
                    onDismiss()
                }
            )
            SheetActionRow(
                icon = if (thread.isUnread) Icons.Rounded.MarkEmailRead else Icons.Rounded.MarkEmailUnread,
                label = stringResource(if (thread.isUnread) R.string.action_mark_read else R.string.action_mark_unread),
                testTag = "sheet_read_toggle",
                onClick = {
                    onReadToggle()
                    onDismiss()
                }
            )
            SheetActionRow(
                icon = if (thread.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                label = stringResource(if (thread.isArchived) R.string.action_unarchive else R.string.action_archive),
                testTag = "sheet_archive",
                onClick = {
                    onArchiveToggle()
                    onDismiss()
                }
            )
            SheetActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.action_delete),
                testTag = "sheet_delete",
                isDestructive = true,
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveCategorySheet(
    currentCategory: MessageCategory,
    onSelect: (MessageCategory) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.action_move_category),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
            )
            Text(
                text = "Future messages from this sender will stay in your chosen category.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(16.dp))

            MessageCategory.assignableEntries.forEach { category ->
                val colors = category.colors()
                val selected = category == currentCategory
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) colors.background else MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onSelect(category)
                            onDismiss()
                        }
                        .testTag("move_cat_${category.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (selected) colors.foreground.copy(alpha = 0.14f) else colors.background),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = category.icon(selected),
                                contentDescription = null,
                                tint = colors.foreground,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = category.displayName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) colors.foreground else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = colors.foreground
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    testTag: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = tint
        )
    }
}
