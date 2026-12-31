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

    const val MAX_SCAN_LENGTH = 2000
    const val MAX_ADDRESS_LENGTH = 32
    const val MAX_BODY_LENGTH = 1600

    private val OTP_KEYWORDS = listOf(
        "otp", "one time password", "one-time password", "one time pin",
        "one-time pin", "one-time code", "one time code",
        "verification code", "verify your", "verify account", "verify login",
        "security code", "passcode", "pass code", "login code", "auth code",
        "authentication code", "2fa", "two-factor", "two factor", "totp",
        "do not share", "never share", "don't share", "valid for",
        "secret code", "reset code", "confirmation code", "confirm code",
        "access code", "mpin", "tpin", "<#>"
    )

    // Bounded repetition prevents catastrophic backtracking on crafted long messages.
    private val OTP_CODE_PATTERNS = listOf(
        Regex("""(?:otp|code|pin|passcode|password)\s*(?:is|:|-|for\s+(?:\w+\s+){0,5}is)?\s*(?:G-)?(\d{4,8}|\d{3}-\d{3})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(\d{4,8}|\d{3}-\d{3})\s+is\s+(?:your|the)\s+(?:\w+\s+){0,3}(?:otp|one[- ]time|verification|security|login|auth|reset|code|pin)""", RegexOption.IGNORE_CASE),
        Regex("""(?:your|the)\s+(?:\w+\s+){0,3}(?:code|pin)\s*(?:is|:|-)\s*(?:G-)?(\d{4,8}|\d{3}-\d{3})\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:use|enter)\s+(?:code\s+)?(\d{4,8}|\d{3}-\d{3})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(\d{6})\b""")
    )

    private val IMPLICIT_OTP_PATTERN = Regex(
        """(?:(?:your|the)\s+(?:\w+\s+){0,3}(?:code|pin)\s*(?:is|:|-)\s*(?:G-)?(?:\d{4,8}|\d{3}-\d{3})\b|\b(?:\d{4,8}|\d{3}-\d{3})\s+is\s+(?:your|the)\s+(?:\w+\s+){0,3}(?:code|pin)\b|\b(?:use|enter)\s+(?:code\s+)?(?:\d{4,8}|\d{3}-\d{3})\s+(?:to\s+(?:verify|login|log\s+in|sign\s+in|confirm|authenticate))\b)""",
        RegexOption.IGNORE_CASE
    )

    private val TRANSACTION_KEYWORDS = listOf(
        "debited", "credited", "txn", "transaction", "a/c", "acct", "ac no",
        "upi", "neft", "rtgs", "imps", "withdrawn", "deposited", "spent",
        "paid ", "payment received", "payment of", "payment successful",
        "sent rs", "sent inr", "sent $", "received rs", "received inr",
        "avl bal", "available balance", "bal is", "balance is", "clear bal",
        "card ending", "card xx", "ending in", "bank", "invoice",
        "receipt", "refund", "salary", "emi ", "autodebit", "auto-debit",
        "autopay", "auto-pay", "nach", "purchase of", "charged ",
        "bill payment", "bill paid", "wallet", "mandate", "atm "
    )

    private val STRICT_BANK_INDICATORS = listOf(
        "debited", "credited", "avl bal", "available balance", "clear bal",
        "a/c", "acct", "ac no", "spent", "withdrawn", "deposited",
        "upi/", "neft", "rtgs", "imps", "payment received", "refunded",
        "card ending", "card xx", "emi of"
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

    private val STRONG_OFFER_SPAM_KEYWORDS = listOf(
        "% off", "% discount", "flat rs", "flat ₹", "flat $", "flat off",
        "cashback", "coupon", "voucher", "promo code", "use code",
        "flash sale", "mega sale", "festive sale", "clearance sale",
        "limited time", "limited period", "buy 1", "bogo", "free delivery",
        "save up to", "save upto", "save rs", "save $",
        "shop now", "buy now", "apply now", "claim now", "grab now", "avail now",
        "unsubscribe", "stop to opt out", "reply stop", "opt out", "opt-out",
        "t&c", "congratulations", "you have won", "you won",
        "pre-approved", "pre approved", "instant loan", "personal loan", "home loan",
        "credit card", "no cost emi", "0% interest", "zero down",
        "rummy", "jackpot", "lottery", "lucky draw", "betting", "casino",
        "click here", "tap here", "refer & earn", "refer and earn",
        "free gift", "free trial", "bonus points", "welcome bonus",
        "last chance", "ending soon", "lowest price", "special price"
    )

    private val SOFT_OFFER_KEYWORDS = listOf(
        "offer", "discount", "sale", "promo", "deal", "reward",
        "exclusive", "extra ", "redeem", "unlock ", "hurry",
        "book now", "order now", "download now", "know more",
        "valid till", "valid until", "starting at", "prize", "loan"
    )

    private val UPDATE_KEYWORDS = listOf(
        "shipped", "delivered", "out for delivery", "order ", "tracking",
        "awb", "booking", "confirmed", "appointment", "flight", "train", "pnr",
        "ticket", "scheduled", "rescheduled", "cancelled", "canceled",
        "reminder", "parcel", "courier", "bill due", "bill generated",
        "due on", "due date", "recharge", "plan expires", "expiring",
        "validity", "data exhausted", "data alert", "subscription",
        "renew", "renewal", "statement", "alert", "dispatched", "arriving",
        "delayed", "gate ", "boarding", "pickup", "service request",
        "resolved", "complaint", "kyc", "warranty", "dear customer",
        "dear user", "dear subscriber", "dear member", "do not reply"
    )

    private val URL_PATTERN = Regex("""(?:https?://|www\.|bit\.ly/|tinyurl\.com/|t\.co/|goo\.gl/|wa\.me/|rb\.gy/|cutt\.ly/|shorturl\.at/)\S*""", RegexOption.IGNORE_CASE)
    private val SHORT_URL_PATTERN = Regex("""(?:bit\.ly/|tinyurl\.com/|t\.co/|goo\.gl/|rb\.gy/|cutt\.ly/|shorturl\.at/)""", RegexOption.IGNORE_CASE)
    private val DLT_PROMO_HEADER_PATTERN = Regex("""^[A-Za-z]{2}-[A-Za-z0-9]{2,12}-P$""", RegexOption.IGNORE_CASE)
    private val TELEMARKETER_140_PATTERN = Regex("""^(?:\+?91)?140\d{7}$""")
    private val SHORTCODE_HEADER_PATTERN = Regex("""^[A-Za-z]{2}-[A-Za-z0-9]{2,12}(?:-[A-Za-z])?$|^[A-Za-z0-9\-]{3,14}$""")
    private val DIALABLE_PHONE_PATTERN = Regex("""^[0-9+*#()\-\s]{1,32}$""")
    private val ALL_CNTRL_PATTERN = Regex("""[\p{Cntrl}]""")
    private val CONTROL_CHARS_PATTERN = Regex("""[\p{Cntrl}&&[^\n\t]]""")

    fun sanitizeAddress(raw: String): String {
        val cleaned = if (raw.any { it.isISOControl() }) raw.replace(ALL_CNTRL_PATTERN, "") else raw
        return cleaned.trim().take(MAX_ADDRESS_LENGTH)
    }

    fun sanitizeBody(raw: String): String {
        val cleaned = if (raw.any { it.isISOControl() && it != '\n' && it != '\t' }) {
            raw.replace(CONTROL_CHARS_PATTERN, "")
        } else {
            raw
        }
        return cleaned.trim().take(MAX_BODY_LENGTH)
    }

    fun sanitizeDialerNumber(raw: String): String? {
        val noCtrl = if (raw.any { it.isISOControl() }) raw.replace(ALL_CNTRL_PATTERN, "") else raw
        val cleaned = noCtrl.trim()
        if (cleaned.isEmpty() || !DIALABLE_PHONE_PATTERN.matches(cleaned)) return null
        return cleaned
    }

    private fun countKeywordsUpTo(lower: String, keywords: List<String>, maxCount: Int): Int {
        var hits = 0
        for (i in keywords.indices) {
            if (lower.contains(keywords[i])) {
                hits++
                if (hits >= maxCount) return hits
            }
        }
        return hits
    }

    private fun containsAnyKeyword(lower: String, keywords: List<String>): Boolean {
        for (i in keywords.indices) {
            if (lower.contains(keywords[i])) return true
        }
        return false
    }

    fun categorize(address: String, body: String): CategorizationResult {
        val safeAddress = sanitizeAddress(address)
        val safeBody = if (body.length > MAX_SCAN_LENGTH) body.substring(0, MAX_SCAN_LENGTH) else body
        val lower = safeBody.lowercase(Locale.ROOT)
        val isBusinessSender = isBusinessOrShortcode(safeAddress)
        val isPromoSender = isPromotionalSender(safeAddress)

        // 1. OTPs
        val hasOtpKeyword = containsAnyKeyword(lower, OTP_KEYWORDS)
        val hasImplicitOtp = !hasOtpKeyword &&
            (lower.contains("code") || lower.contains("pin")) &&
            IMPLICIT_OTP_PATTERN.containsMatchIn(safeBody)
        val otpCode = if (hasOtpKeyword || hasImplicitOtp) extractOtpCode(safeBody) else null
        if ((hasOtpKeyword && (otpCode != null || lower.contains("otp") || lower.contains("verification code"))) ||
            (hasImplicitOtp && otpCode != null)
        ) {
            return CategorizationResult(
                category = MessageCategory.OTPS,
                extractedOtp = otpCode
            )
        }

        // 2. Promotional/Spam vs Transaction disambiguation
        val parsedTxn = if (safeBody.any { it.isDigit() }) extractTransaction(safeBody, lower) else null
        val hasStrictBankSignal = containsAnyKeyword(lower, STRICT_BANK_INDICATORS)
        val hasTxnKeyword = hasStrictBankSignal || containsAnyKeyword(lower, TRANSACTION_KEYWORDS)
        val hasStrongOffer = containsAnyKeyword(lower, STRONG_OFFER_SPAM_KEYWORDS)
        val softOfferHits = countKeywordsUpTo(lower, SOFT_OFFER_KEYWORDS, 2)
        val mightHaveLink = lower.contains("http") || lower.contains("www.") || lower.contains(".ly/") ||
            lower.contains(".co/") || lower.contains(".gl/") || lower.contains(".me/") ||
            lower.contains(".gy/") || lower.contains(".at/")
        val hasShortUrl = mightHaveLink && SHORT_URL_PATTERN.containsMatchIn(safeBody)
        val hasUrl = hasShortUrl || (mightHaveLink && URL_PATTERN.containsMatchIn(safeBody))

        val isPromotionalCashback = lower.contains("upto") || lower.contains("up to") ||
            lower.contains("win ") || lower.contains("get flat") ||
            lower.contains("pre-approved") || lower.contains("loan")

        if (!isPromoSender &&
            ((hasStrictBankSignal && !isPromotionalCashback) ||
                (hasTxnKeyword && !isPromotionalCashback && !hasStrongOffer) ||
                (parsedTxn != null && isBusinessSender && !hasStrongOffer && softOfferHits == 0 && !hasShortUrl))
        ) {
            return CategorizationResult(
                category = MessageCategory.TRANSACTIONS,
                parsedTransaction = parsedTxn
            )
        }

        // 3. Offers & Promotional / Spam messages (from shortcodes OR 10-digit numbers)
        val updateScore = countKeywordsUpTo(lower, UPDATE_KEYWORDS, 2)
        if (isPromoSender ||
            hasStrongOffer ||
            softOfferHits >= 2 ||
            (softOfferHits >= 1 && (isBusinessSender || hasUrl)) ||
            (hasShortUrl && updateScore == 0)
        ) {
            return CategorizationResult(category = MessageCategory.OFFERS)
        }

        // 4. Service / Delivery / Travel / Bill / Automated Updates
        if (updateScore >= 1 && (isBusinessSender || updateScore >= 2 || hasUrl ||
                lower.contains("pnr") || lower.contains("out for delivery") ||
                lower.contains("delivered") || lower.contains("dear customer"))
        ) {
            return CategorizationResult(
                category = MessageCategory.UPDATES,
                parsedTransaction = parsedTxn
            )
        }

        // Any remaining alphanumeric/shortcode/automated business sender should not clutter Personal
        if (isBusinessSender) {
            return CategorizationResult(
                category = MessageCategory.UPDATES,
                parsedTransaction = parsedTxn
            )
        }

        return CategorizationResult(category = MessageCategory.PERSONAL)
    }

    fun isPromotionalSender(address: String): Boolean {
        val trimmed = address.trim()
        if (DLT_PROMO_HEADER_PATTERN.matches(trimmed)) return true
        val digitsOnly = trimmed.filter { it.isDigit() }
        return TELEMARKETER_140_PATTERN.matches(digitsOnly)
    }

    fun isBusinessOrShortcode(address: String): Boolean {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return false
        if (isPromotionalSender(trimmed)) return true
        if (trimmed.any { it.isLetter() }) return true
        if (SHORTCODE_HEADER_PATTERN.matches(trimmed) && !isDialablePhoneNumber(trimmed)) return true
        val digitsOnly = trimmed.filter { it.isDigit() }
        return digitsOnly.length in 3..6
    }

    fun isDialablePhoneNumber(address: String): Boolean {
        val trimmed = address.trim()
        if (!DIALABLE_PHONE_PATTERN.matches(trimmed)) return false
        val digits = trimmed.filter { it.isDigit() }
        return digits.length >= 7 && trimmed.none { it.isLetter() }
    }

    fun extractOtpCode(body: String): String? {
        val bounded = if (body.length > MAX_SCAN_LENGTH) body.substring(0, MAX_SCAN_LENGTH) else body
        for (pattern in OTP_CODE_PATTERNS) {
            val match = pattern.find(bounded)
            val rawCandidate = match?.groupValues?.getOrNull(1)
            val normalized = rawCandidate?.replace("-", "")
            if (normalized != null && !isLikelyYearOrAmount(normalized, bounded, match.range)) {
                return normalized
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
        val bounded = if (body.length > MAX_SCAN_LENGTH) body.substring(0, MAX_SCAN_LENGTH) else body
        val match = AMOUNT_PATTERN.find(bounded) ?: return null
        val rawCurrency = match.groupValues[1].uppercase(Locale.ROOT)
        val rawNumber = match.groupValues[2]
        val numeric = rawNumber.replace(",", "").toDoubleOrNull() ?: return null
        if (!numeric.isFinite() || numeric < 0.0) return null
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
        val trimmed = sanitizeAddress(address)
        if (trimmed.isEmpty()) return "UNKNOWN"
        return if (isDialablePhoneNumber(trimmed)) {
            val digits = trimmed.filter { it.isDigit() }
            if (digits.length > 10) digits.takeLast(10) else digits
        } else {
            trimmed.uppercase(Locale.ROOT)
        }
    }
}
