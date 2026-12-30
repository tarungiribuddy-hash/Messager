package com.example.data.categorizer

import com.example.data.model.MessageCategory
import com.example.data.model.ParsedTransaction
import com.example.data.model.TransactionDirection
import java.util.Locale

data class CategorizationResult(
    val category: MessageCategory,
    val extractedOtp: String? = null,
    val parsedTransaction: ParsedTransaction? = null
)

object SmsCategorizer {

    private val OTP_KEYWORDS = listOf(
        "otp", "one time password", "one-time password", "one-time code",
        "verification code", "verify your", "security code", "passcode",
        "login code", "auth code", "authentication code", "2fa",
        "do not share", "never share", "valid for", "secret code", "reset code"
    )

    private val OTP_CODE_PATTERNS = listOf(
        Regex("""(?:otp|code|pin|passcode|password)\s*(?:is|:|-|for\s+[\w\s]+is)?\s*(\d{4,8})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(\d{4,8})\s+is\s+(?:your|the)\s+(?:otp|one[- ]time|verification|security|login|auth|reset)""", RegexOption.IGNORE_CASE),
        Regex("""(?:use|enter)\s+(\d{4,8})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(\d{6})\b""")
    )

    private val TRANSACTION_KEYWORDS = listOf(
        "debited", "credited", "txn", "transaction", "a/c", "acct", "upi",
        "neft", "rtgs", "imps", "withdrawn", "deposited", "spent", "paid ",
        "payment received", "payment of", "sent rs", "received rs", "avl bal",
        "available balance", "card ending", "ending in", "bank", "invoice",
        "receipt", "refund", "salary", "emi ", "autodebit", "auto-debit",
        "purchase of", "charged ", "bill payment", "wallet", "mandate"
    )

    private val DEBIT_KEYWORDS = listOf(
        "debited", "spent", "paid", "withdrawn", "sent", "charged", "purchase", "deducted", "emi"
    )

    private val CREDIT_KEYWORDS = listOf(
        "credited", "received", "deposited", "refund", "cashback credited", "salary"
    )

    private val AMOUNT_PATTERN = Regex(
        """(₹|Rs\.?|INR|\$|USD|€|EUR|£|GBP)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val OFFER_KEYWORDS = listOf(
        "% off", "flat rs", "flat ₹", "flat $", "offer", "discount", "sale",
        "cashback", "promo", "coupon", "voucher", "deal", "limited time",
        "buy 1", "bogo", "free delivery", "save up to", "save rs", "save $",
        "reward", "shop now", "exclusive", "t&c", "use code", "flash sale",
        "extra ", "bonus points", "redeem", "unsubscribe", "stop to opt out",
        "unlock ", "claim now", "mega sale", "hurry"
    )

    private val UPDATE_KEYWORDS = listOf(
        "shipped", "delivered", "out for delivery", "order ", "tracking",
        "booking", "confirmed", "appointment", "flight", "train", "pnr",
        "ticket", "scheduled", "reminder", "parcel", "courier", "bill due",
        "due on", "recharge", "plan expires", "expiring", "subscription",
        "renew", "statement", "alert", "dispatched", "arriving", "delayed",
        "gate ", "boarding", "pickup", "service request", "resolved"
    )

    private val SHORTCODE_HEADER_PATTERN = Regex("""^[A-Za-z]{2}-[A-Za-z0-9]{3,10}$|^[A-Za-z]{3,11}$""")

    fun categorize(address: String, body: String): CategorizationResult {
        val lower = body.lowercase(Locale.ROOT)
        val isBusinessSender = isBusinessOrShortcode(address)

        val hasOtpKeyword = OTP_KEYWORDS.any { lower.contains(it) }
        val otpCode = if (hasOtpKeyword) extractOtpCode(body) else null
        if (hasOtpKeyword && (otpCode != null || lower.contains("otp") || lower.contains("verification code"))) {
            return CategorizationResult(
                category = MessageCategory.OTPS,
                extractedOtp = otpCode
            )
        }

        val parsedTxn = extractTransaction(body, lower)
        val hasTxnKeyword = TRANSACTION_KEYWORDS.any { lower.contains(it) }
        val isPromotionalCashback = lower.contains("upto") || lower.contains("up to") || lower.contains("win ") || lower.contains("get flat")
        if ((hasTxnKeyword && !isPromotionalCashback) || (parsedTxn != null && isBusinessSender && !lower.contains("off") && !lower.contains("sale"))) {
            val isOfferInstead = OFFER_KEYWORDS.count { lower.contains(it) } >= 2 &&
                !lower.contains("debited") && !lower.contains("credited") && !lower.contains("avl bal")
            if (!isOfferInstead) {
                return CategorizationResult(
                    category = MessageCategory.TRANSACTIONS,
                    parsedTransaction = parsedTxn
                )
            }
        }

        val offerScore = OFFER_KEYWORDS.count { lower.contains(it) }
        if (offerScore >= 2 || (offerScore >= 1 && (isBusinessSender || lower.contains("% off") || lower.contains("coupon") || lower.contains("promo")))) {
            return CategorizationResult(category = MessageCategory.OFFERS)
        }

        val updateScore = UPDATE_KEYWORDS.count { lower.contains(it) }
        if (updateScore >= 1 && (isBusinessSender || updateScore >= 2 || lower.contains("pnr") || lower.contains("out for delivery") || lower.contains("delivered"))) {
            return CategorizationResult(
                category = MessageCategory.UPDATES,
                parsedTransaction = parsedTxn
            )
        }

        return CategorizationResult(category = MessageCategory.PERSONAL)
    }

    fun isBusinessOrShortcode(address: String): Boolean {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return false
        if (SHORTCODE_HEADER_PATTERN.matches(trimmed)) return true
        if (trimmed.any { it.isLetter() }) return true
        val digitsOnly = trimmed.filter { it.isDigit() }
        return digitsOnly.length in 3..6
    }

    fun isDialablePhoneNumber(address: String): Boolean {
        val digits = address.filter { it.isDigit() }
        return digits.length >= 7 && address.none { it.isLetter() }
    }

    fun extractOtpCode(body: String): String? {
        for (pattern in OTP_CODE_PATTERNS) {
            val match = pattern.find(body)
            val candidate = match?.groupValues?.getOrNull(1)
            if (candidate != null && !isLikelyYearOrAmount(candidate, body, match.range)) {
                return candidate
            }
        }
        return null
    }

    private fun isLikelyYearOrAmount(candidate: String, body: String, range: IntRange): Boolean {
        if (candidate.length == 4 && candidate.toIntOrNull() in 2020..2035) {
            val before = body.substring(maxOf(0, range.first - 3), range.first)
            if (before.contains("/") || before.contains("-")) return true
        }
        val before = body.substring(maxOf(0, range.first - 4), range.first).lowercase(Locale.ROOT)
        return before.contains("rs") || before.contains("₹") || before.contains("$") || before.contains("inr")
    }

    fun extractTransaction(body: String, lowerBody: String = body.lowercase(Locale.ROOT)): ParsedTransaction? {
        val match = AMOUNT_PATTERN.find(body) ?: return null
        val rawCurrency = match.groupValues[1].uppercase(Locale.ROOT)
        val rawNumber = match.groupValues[2]
        val numeric = rawNumber.replace(",", "").toDoubleOrNull() ?: return null
        val symbol = when {
            rawCurrency.startsWith("RS") || rawCurrency == "INR" || rawCurrency == "₹" -> "₹"
            rawCurrency == "USD" || rawCurrency == "$" -> "$"
            rawCurrency == "EUR" || rawCurrency == "€" -> "€"
            rawCurrency == "GBP" || rawCurrency == "£" -> "£"
            else -> rawCurrency
        }
        val direction = when {
            CREDIT_KEYWORDS.any { lowerBody.contains(it) } && !DEBIT_KEYWORDS.any { lowerBody.contains(it) } ->
                TransactionDirection.CREDIT
            DEBIT_KEYWORDS.any { lowerBody.contains(it) } ->
                TransactionDirection.DEBIT
            else -> TransactionDirection.UNKNOWN
        }
        val prefix = when (direction) {
            TransactionDirection.DEBIT -> "-"
            TransactionDirection.CREDIT -> "+"
            TransactionDirection.UNKNOWN -> ""
        }
        return ParsedTransaction(
            amountDisplay = "$prefix$symbol$rawNumber",
            numericValue = numeric,
            currencySymbol = symbol,
            direction = direction
        )
    }

    fun normalizeThreadKey(address: String): String {
        val trimmed = address.trim()
        return if (isDialablePhoneNumber(trimmed)) {
            val digits = trimmed.filter { it.isDigit() }
            if (digits.length > 10) digits.takeLast(10) else digits
        } else {
            trimmed.uppercase(Locale.ROOT)
        }
    }
}
