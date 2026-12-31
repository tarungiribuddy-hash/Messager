package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.model.MessageCategory
import com.example.ui.theme.LocalCategoryPalette

data class CategoryColors(
    val foreground: Color,
    val background: Color
)

@Composable
fun MessageCategory.colors(): CategoryColors {
    val palette = LocalCategoryPalette.current
    return when (this) {
        MessageCategory.ALL -> CategoryColors(
            foreground = MaterialTheme.colorScheme.primary,
            background = MaterialTheme.colorScheme.primaryContainer
        )
        MessageCategory.PERSONAL -> CategoryColors(palette.personalFg, palette.personalBg)
        MessageCategory.TRANSACTIONS -> CategoryColors(palette.txnFg, palette.txnBg)
        MessageCategory.OTPS -> CategoryColors(palette.otpFg, palette.otpBg)
        MessageCategory.OFFERS -> CategoryColors(palette.offerFg, palette.offerBg)
        MessageCategory.UPDATES -> CategoryColors(palette.updateFg, palette.updateBg)
    }
}

fun MessageCategory.icon(selected: Boolean = true): ImageVector = when (this) {
    MessageCategory.ALL -> if (selected) AppIcons.Forum else AppIcons.ForumOutlined
    MessageCategory.PERSONAL -> if (selected) Icons.Rounded.Person else AppIcons.PersonOutline
    MessageCategory.TRANSACTIONS -> if (selected) AppIcons.AccountBalanceWallet else AppIcons.AccountBalanceWalletOutlined
    MessageCategory.OTPS -> AppIcons.Password
    MessageCategory.OFFERS -> if (selected) AppIcons.LocalOffer else AppIcons.LocalOfferOutlined
    MessageCategory.UPDATES -> if (selected) Icons.Rounded.Notifications else AppIcons.NotificationsNone
}

private val WHITESPACE_SPLIT_PATTERN = Regex("\\s+")

fun initialsFor(name: String): String {
    val clean = name.trim()
    if (clean.isEmpty()) return "?"
    val parts = clean.split(WHITESPACE_SPLIT_PATTERN).filter { it.isNotEmpty() }
    return when {
        parts.size >= 2 && parts[0].first().isLetter() && parts[1].first().isLetter() ->
            "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
        clean.first().isLetter() -> clean.first().uppercaseChar().toString()
        else -> "#"
    }
}
