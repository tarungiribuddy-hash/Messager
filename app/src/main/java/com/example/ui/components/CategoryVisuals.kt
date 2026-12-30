package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Password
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
    MessageCategory.ALL -> if (selected) Icons.Rounded.Forum else Icons.Outlined.Forum
    MessageCategory.PERSONAL -> if (selected) Icons.Rounded.Person else Icons.Outlined.PersonOutline
    MessageCategory.TRANSACTIONS -> if (selected) Icons.Rounded.AccountBalanceWallet else Icons.Outlined.AccountBalanceWallet
    MessageCategory.OTPS -> if (selected) Icons.Rounded.Password else Icons.Outlined.Password
    MessageCategory.OFFERS -> if (selected) Icons.Rounded.LocalOffer else Icons.Outlined.LocalOffer
    MessageCategory.UPDATES -> if (selected) Icons.Rounded.Notifications else Icons.Outlined.NotificationsNone
}

fun initialsFor(name: String): String {
    val clean = name.trim()
    if (clean.isEmpty()) return "?"
    val parts = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.size >= 2 && parts[0].first().isLetter() && parts[1].first().isLetter() ->
            "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
        clean.first().isLetter() -> clean.first().uppercaseChar().toString()
        else -> "#"
    }
}
