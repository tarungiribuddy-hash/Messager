package com.example.data.source

import com.example.data.categorizer.SmsCategorizer
import com.example.data.model.SmsMessageItem

object SampleInboxData {

    fun buildMessages(now: Long = System.currentTimeMillis()): Pair<List<SmsMessageItem>, Map<String, String>> {
        val min = 60_000L
        val hr = 60 * min
        val day = 24 * hr

        val raw = listOf(
            // Personal
            SampleSeed("p1", "+919820112233", "Hey! Are we still meeting at 6 PM near Indiranagar? Let me know if you want coffee first.", now - 4 * min, false, false),
            SampleSeed("p2", "+919820112233", "Yes, 6 PM works great! See you at the cafe.", now - 3 * min, true, true),
            SampleSeed("p3", "+919820112233", "Perfect, grabbing a window table now.", now - 2 * min, false, false),

            SampleSeed("p4", "+919811445566", "Dad reached Mumbai safely. He'll call you after dinner tonight.", now - 52 * min, false, false),
            SampleSeed("p5", "+919845009988", "Sent you the trip photos on Drive! That sunset shot turned out amazing.", now - 6 * hr, false, true),
            SampleSeed("p6", "+919845009988", "Thank you!! Going to print the group photo.", now - 5 * hr - 40 * min, true, true),

            // OTPs (including fresh & expired >24h so auto-delete OTPs is immediately testable!)
            SampleSeed("o1", "VM-HDFCBK", "482910 is your OTP for online payment of Rs. 2,499.00 at Metro Mart. Valid for 10 mins. Do not share this code with anyone.", now - 3 * min, false, false),
            SampleSeed("o2", "AX-GOOGLE", "G-739204 is your Google verification code. Never share this code with anyone.", now - 35 * min, false, false),
            SampleSeed("o3", "JM-AMAZON", "591842 is your One Time Password (OTP) to sign in to your account. Valid for 5 minutes.", now - 29 * hr, false, true),
            SampleSeed("o4", "VK-SWIGGY", "8245 is your login OTP. Do not share it with anyone.", now - 41 * hr, false, true),

            // Transactions (debits & credits)
            SampleSeed("t1", "AD-ICICIB", "Acct XX4912 debited for Rs.1,450.00 on 30-Dec-26; UPI/Cafe Bloom. Avl Bal: Rs.48,210.45.", now - 18 * min, false, false),
            SampleSeed("t2", "AD-ICICIB", "Acct XX4912 credited with Rs.65,000.00 via NEFT Salary Dec 2026. Avl Bal: Rs.1,13,210.45.", now - 1 * day - 2 * hr, false, true),
            SampleSeed("t3", "VM-HDFCBK", "Spent Rs.3,299.00 on HDFC Bank Card ending 8821 at CloudStore. Avl Lmt: Rs.1,42,500.00.", now - 3 * hr, false, false),
            SampleSeed("t4", "BP-GPAYIN", "You received Rs.850.00 from Priya Nair via UPI. Ref: 6328492011.", now - 9 * hr, false, true),
            SampleSeed("t5", "JD-AXISBK", "INR 1,249.00 refunded to your A/c XX3014 from QuickShip Marketplace.", now - 2 * day, false, true),

            // Offers
            SampleSeed("f1", "VM-MYNTRA", "FLASH SALE: Flat 50% OFF on winter jackets & sneakers! Use code WINTER50 at checkout. Limited time offer. T&C apply.", now - 44 * min, false, false),
            SampleSeed("f2", "BP-ZOMATO", "Craving dinner? Get flat Rs.150 OFF + Free Delivery on orders above Rs.399. Hurry, exclusive coupon expires tonight!", now - 4 * hr, false, true),
            SampleSeed("f3", "AD-NYKAA", "Weekend Beauty Deal: Buy 1 Get 1 free on skincare favorites. Extra 10% cashback with code GLOW10.", now - 1 * day - 5 * hr, false, true),

            // Updates
            SampleSeed("u1", "AM-BLUEDT", "Out for delivery: Your parcel AWB #BD928410 is arriving today between 2 PM - 5 PM. Courier partner is on the way.", now - 12 * min, false, false),
            SampleSeed("u2", "JD-INDIGO", "Flight 6E-512 BLR → DEL is confirmed for tomorrow 07:45 AM. Gate 14. Web check-in opens 48 hrs before departure.", now - 2 * hr, false, false),
            SampleSeed("u3", "VK-AIRTEL", "Reminder: Your monthly fiber broadband bill of Rs.999 is due on 03-Jan-27. Plan expires in 4 days.", now - 11 * hr, false, true),
            SampleSeed("u4", "BZ-IRCTC", "PNR 4829103847 Confirmed! Train 12628 on 05 Jan, Coach B3, Seat 42 Lower. Have a safe journey.", now - 3 * day, false, true)
        )

        val names = mapOf(
            SmsCategorizer.normalizeThreadKey("+919820112233") to "Ananya Verma",
            SmsCategorizer.normalizeThreadKey("+919811445566") to "Mom",
            SmsCategorizer.normalizeThreadKey("+919845009988") to "Rohan Kulkarni",
            "VM-HDFCBK" to "HDFC Bank",
            "AD-ICICIB" to "ICICI Bank",
            "JD-AXISBK" to "Axis Bank",
            "BP-GPAYIN" to "GPay Alerts",
            "AX-GOOGLE" to "Google",
            "JM-AMAZON" to "Amazon",
            "VK-SWIGGY" to "Swiggy",
            "VM-MYNTRA" to "Myntra",
            "BP-ZOMATO" to "Zomato",
            "AD-NYKAA" to "Nykaa",
            "AM-BLUEDT" to "BlueDart",
            "JD-INDIGO" to "IndiGo Airlines",
            "VK-AIRTEL" to "Airtel",
            "BZ-IRCTC" to "IRCTC"
        )

        val messages = raw.map { seed ->
            val result = SmsCategorizer.categorize(seed.address, seed.body)
            SmsMessageItem(
                id = seed.id,
                threadKey = SmsCategorizer.normalizeThreadKey(seed.address),
                address = seed.address,
                body = seed.body,
                timestampMillis = seed.timestamp,
                isOutgoing = seed.isOutgoing,
                isRead = seed.isRead,
                autoCategory = result.category,
                extractedOtp = result.extractedOtp,
                parsedTransaction = result.parsedTransaction
            )
        }

        return messages to names
    }

    private data class SampleSeed(
        val id: String,
        val address: String,
        val body: String,
        val timestamp: Long,
        val isOutgoing: Boolean,
        val isRead: Boolean
    )
}
