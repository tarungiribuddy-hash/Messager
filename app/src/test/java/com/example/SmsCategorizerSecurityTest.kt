package com.example

import com.example.data.categorizer.SmsCategorizer
import com.example.data.model.MessageCategory
import com.example.data.model.TransactionDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsCategorizerSecurityTest {

    @Test
    fun `categorizes all five categories accurately`() {
        val otp = SmsCategorizer.categorize(
            "VM-HDFCBK",
            "482910 is your OTP for online payment of Rs. 2,499.00. Do not share."
        )
        assertEquals(MessageCategory.OTPS, otp.category)
        assertEquals("482910", otp.extractedOtp)

        val googleOtp = SmsCategorizer.categorize(
            "AX-GOOGLE",
            "G-739204 is your Google verification code."
        )
        assertEquals(MessageCategory.OTPS, googleOtp.category)
        assertEquals("739204", googleOtp.extractedOtp)

        val debit = SmsCategorizer.categorize(
            "AD-ICICIB",
            "Acct XX4912 debited for Rs.1,450.00 via UPI. Avl Bal: Rs.48,210.45."
        )
        assertEquals(MessageCategory.TRANSACTIONS, debit.category)
        assertEquals(TransactionDirection.DEBIT, debit.parsedTransaction?.direction)
        assertEquals("-₹1,450.00", debit.parsedTransaction?.amountDisplay)

        val credit = SmsCategorizer.categorize(
            "AD-ICICIB",
            "Acct XX4912 credited with Rs.65,000.00 via NEFT Salary."
        )
        assertEquals(MessageCategory.TRANSACTIONS, credit.category)
        assertEquals(TransactionDirection.CREDIT, credit.parsedTransaction?.direction)
        assertEquals("+₹65,000.00", credit.parsedTransaction?.amountDisplay)

        val offer = SmsCategorizer.categorize(
            "VM-MYNTRA",
            "FLASH SALE: Flat 50% OFF! Use code WINTER50. Limited time offer. T&C apply."
        )
        assertEquals(MessageCategory.OFFERS, offer.category)

        val update = SmsCategorizer.categorize(
            "AM-BLUEDT",
            "Out for delivery: Your parcel AWB #BD928410 is arriving today."
        )
        assertEquals(MessageCategory.UPDATES, update.category)

        val personal = SmsCategorizer.categorize(
            "+919820112233",
            "Hey! Are we still meeting at 6 PM for coffee?"
        )
        assertEquals(MessageCategory.PERSONAL, personal.category)
    }

    @Test
    fun `crafted catastrophic backtracking input finishes rapidly`() {
        val adversarial = "code for " + "a ".repeat(25_000) + "!"
        val startMs = System.currentTimeMillis()
        val result = SmsCategorizer.categorize("VM-TEST", adversarial)
        val elapsedMs = System.currentTimeMillis() - startMs

        assertNotNull(result)
        assertTrue("Categorizer took too long on adversarial input: ${elapsedMs}ms", elapsedMs < 500L)
    }

    @Test
    fun `oversized address and body are strictly bounded`() {
        val hugeAddress = "1".repeat(500)
        val hugeBody = "Hello ".repeat(20_000)

        val safeAddress = SmsCategorizer.sanitizeAddress(hugeAddress)
        val safeBody = SmsCategorizer.sanitizeBody(hugeBody)

        assertEquals(SmsCategorizer.MAX_ADDRESS_LENGTH, safeAddress.length)
        assertEquals(SmsCategorizer.MAX_BODY_LENGTH, safeBody.length)
    }

    @Test
    fun `control characters and CRLF are stripped from address and body`() {
        val dirtyAddress = "+919820112233\r\nBcc:evil@example.com\u0000"
        val cleanedAddr = SmsCategorizer.sanitizeAddress(dirtyAddress)
        assertFalse(cleanedAddr.contains("\r"))
        assertFalse(cleanedAddr.contains("\n"))
        assertFalse(cleanedAddr.contains("\u0000"))

        val dirtyBody = "Line 1\nLine 2\u0000\u0007End"
        val cleanedBody = SmsCategorizer.sanitizeBody(dirtyBody)
        assertEquals("Line 1\nLine 2End", cleanedBody)
    }

    @Test
    fun `dialer number validation blocks URI injection and accepts real numbers`() {
        assertNull(SmsCategorizer.sanitizeDialerNumber(""))
        assertNull(SmsCategorizer.sanitizeDialerNumber("   "))
        assertNull(SmsCategorizer.sanitizeDialerNumber("javascript:alert(1)"))
        assertNull(SmsCategorizer.sanitizeDialerNumber("tel:+123456?call=1"))
        assertNull(SmsCategorizer.sanitizeDialerNumber("+12345;ext=99"))
        assertNull(SmsCategorizer.sanitizeDialerNumber("../../etc/passwd"))
        assertNull(SmsCategorizer.sanitizeDialerNumber("9".repeat(40)))
        assertNull(SmsCategorizer.sanitizeDialerNumber("VM-HDFCBK"))

        assertEquals("+91 98201-12233", SmsCategorizer.sanitizeDialerNumber("+91 98201-12233"))
        assertEquals("56789", SmsCategorizer.sanitizeDialerNumber("56789"))
        assertEquals("(415) 555-0199", SmsCategorizer.sanitizeDialerNumber("(415) 555-0199"))
        assertEquals("*#06#", SmsCategorizer.sanitizeDialerNumber("*#06#"))
    }

    @Test
    fun `HTML XSS SQL and NoSQL payloads are handled safely without crashes`() {
        val payloads = listOf(
            "<img src=x onerror=alert(1)>",
            "<script>alert('xss')</script>",
            "' OR '1'='1; DROP TABLE thread_meta; --",
            "{\"${'$'}gt\": \"\"}",
            "مرحبا بالعالم 🚀 \u202Ereversed"
        )
        for (payload in payloads) {
            val res = SmsCategorizer.categorize(payload, payload)
            assertNotNull(res.category)
            assertEquals("UNKNOWN".takeIf { SmsCategorizer.sanitizeAddress(payload).isEmpty() } ?: SmsCategorizer.normalizeThreadKey(payload),
                SmsCategorizer.normalizeThreadKey(payload))
        }
    }

    @Test
    fun `empty and whitespace inputs never crash`() {
        val res = SmsCategorizer.categorize("", "   ")
        assertEquals(MessageCategory.PERSONAL, res.category)
        assertNull(res.extractedOtp)
        assertNull(res.parsedTransaction)
        assertEquals("UNKNOWN", SmsCategorizer.normalizeThreadKey("   "))
    }

    @Test
    fun `does not misidentify dates or amounts as OTP codes`() {
        val dateMsg = SmsCategorizer.categorize("VM-BANK", "Your statement for 12/2026 is ready. Do not share your pin.")
        assertNull(dateMsg.extractedOtp)

        val amountMsg = SmsCategorizer.categorize("VM-SHOP", "Use Rs. 2500 voucher for your order. Verify your email.")
        assertNull(amountMsg.extractedOtp)
    }

    @Test
    fun `spam offers OTPs and business alerts never leak into Personal`() {
        // OTPs with non-standard phrasing or hyphenated codes
        val whatsappOtp = SmsCategorizer.categorize("+16505551234", "<#> Your WhatsApp code: 482-910")
        assertEquals(MessageCategory.OTPS, whatsappOtp.category)
        assertEquals("482910", whatsappOtp.extractedOtp)

        val genericCode = SmsCategorizer.categorize("57575", "Your code is 739204")
        assertEquals(MessageCategory.OTPS, genericCode.category)
        assertEquals("739204", genericCode.extractedOtp)

        val reverseCode = SmsCategorizer.categorize("+919999988888", "842105 is your login code")
        assertEquals(MessageCategory.OTPS, reverseCode.category)
        assertEquals("842105", reverseCode.extractedOtp)

        // Spam & promotional messages from 10-digit numbers or 140 telemarketers
        val loanSpam = SmsCategorizer.categorize("+919876543210", "Pre-approved instant personal loan up to Rs. 5,00,000! Apply now: bit.ly/loan99")
        assertEquals(MessageCategory.OFFERS, loanSpam.category)

        val promo140 = SmsCategorizer.categorize("1408812345", "Get flat 40% discount today at CityMall")
        assertEquals(MessageCategory.OFFERS, promo140.category)

        val dltPromoHeader = SmsCategorizer.categorize("VM-MYNTRA-P", "Season styles just dropped! Check them out")
        assertEquals(MessageCategory.OFFERS, dltPromoHeader.category)

        val gamblingSpam = SmsCategorizer.categorize("+919812345678", "Congratulations! You have won Rs 10,000 bonus in Rummy! Click here to claim.")
        assertEquals(MessageCategory.OFFERS, gamblingSpam.category)

        // Business/DLT service messages without explicit keywords still avoid Personal
        val dltService = SmsCategorizer.categorize("AD-HDFCBK-S", "Dear customer, your request has been logged.")
        assertEquals(MessageCategory.UPDATES, dltService.category)

        // Real human friend chat stays in Personal
        val friendChat = SmsCategorizer.categorize("+919820112233", "Hey! Reaching in 10 mins, wait outside the gate.")
        assertEquals(MessageCategory.PERSONAL, friendChat.category)
    }
}
