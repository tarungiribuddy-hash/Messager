package com.example.data.source

import android.Manifest
import android.app.role.RoleManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import android.text.Html
import androidx.core.content.ContextCompat
import com.example.data.categorizer.SmsCategorizer
import com.example.data.model.ContactSuggestion
import com.example.data.model.SmsMessageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class DeviceSmsDataSource(private val context: Context) {

    private val contactNameCache = ConcurrentHashMap<String, String>()

    fun hasReadSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasSendSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun isDefaultSmsApp(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_SMS)) {
                    return roleManager.isRoleHeld(RoleManager.ROLE_SMS)
                }
            }
            Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
        } catch (_: Exception) {
            false
        }
    }

    fun observeSmsChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                trySend(Unit)
            }
        }
        val resolver = context.contentResolver
        try {
            resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
            resolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer)
            resolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, observer)
        } catch (_: SecurityException) {
            // Permission not granted yet
        } catch (_: Exception) {
            // Provider unavailable in test environment
        }
        awaitClose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun loadDeviceMessages(limit: Int = 5000): Pair<List<SmsMessageItem>, Map<String, String>> =
        withContext(Dispatchers.IO) {
            if (!hasReadSmsPermission()) return@withContext emptyList<SmsMessageItem>() to emptyMap()

            val safeLimit = limit.coerceIn(1, 10000)
            val messages = mutableListOf<SmsMessageItem>()
            val resolvedNames = mutableMapOf<String, String>()
            val canReadContacts = hasContactsPermission()

            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.READ,
                Telephony.Sms.TYPE
            )

            try {
                context.contentResolver.query(
                    Telephony.Sms.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${Telephony.Sms.DATE} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                    val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                    val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                    val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                    val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)
                    val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)

                    var count = 0
                    while (cursor.moveToNext() && count < safeLimit) {
                        val id = "sms_${cursor.getLong(idIdx)}"
                        val rawAddr = cursor.getString(addrIdx).orEmpty()
                        val address = SmsCategorizer.sanitizeAddress(rawAddr).ifEmpty { "Unknown" }
                        val body = cursor.getString(bodyIdx).orEmpty()
                        val date = cursor.getLong(dateIdx).coerceAtLeast(0L)
                        val isRead = cursor.getInt(readIdx) == 1
                        val type = cursor.getInt(typeIdx)
                        if (type == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue
                        val isOutgoing = type == Telephony.Sms.MESSAGE_TYPE_SENT ||
                            type == Telephony.Sms.MESSAGE_TYPE_OUTBOX ||
                            type == Telephony.Sms.MESSAGE_TYPE_QUEUED

                        val threadKey = SmsCategorizer.normalizeThreadKey(address)
                        val result = SmsCategorizer.categorize(address, body)

                        if (canReadContacts && !resolvedNames.containsKey(threadKey) && SmsCategorizer.isDialablePhoneNumber(address)) {
                            resolveContactName(address)?.let { resolvedNames[threadKey] = it }
                        }

                        messages.add(
                            SmsMessageItem(
                                id = id,
                                threadKey = threadKey,
                                address = address,
                                body = body,
                                timestampMillis = date,
                                isOutgoing = isOutgoing,
                                isRead = isRead || isOutgoing,
                                autoCategory = result.category,
                                extractedOtp = result.extractedOtp,
                                parsedTransaction = result.parsedTransaction
                            )
                        )
                        count++
                    }
                }
            } catch (_: SecurityException) {
                return@withContext emptyList<SmsMessageItem>() to emptyMap()
            } catch (_: Exception) {
                // Keep any messages already loaded or continue to MMS
            }

            loadMmsMessages(
                maxItems = minOf(safeLimit, 500),
                canReadContacts = canReadContacts,
                resolvedNames = resolvedNames,
                outMessages = messages
            )

            messages.sortByDescending { it.timestampMillis }
            messages to resolvedNames
        }

    private fun loadMmsMessages(
        maxItems: Int,
        canReadContacts: Boolean,
        resolvedNames: MutableMap<String, String>,
        outMessages: MutableList<SmsMessageItem>
    ) {
        val mmsProjection = arrayOf(
            Telephony.Mms._ID,
            Telephony.Mms.DATE,
            Telephony.Mms.READ,
            Telephony.Mms.MESSAGE_BOX,
            Telephony.Mms.SUBJECT
        )
        try {
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                mmsProjection,
                null,
                null,
                "${Telephony.Mms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Mms._ID)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Mms.DATE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Mms.READ)
                val boxIdx = cursor.getColumnIndexOrThrow(Telephony.Mms.MESSAGE_BOX)
                val subIdx = cursor.getColumnIndex(Telephony.Mms.SUBJECT)

                var count = 0
                while (cursor.moveToNext() && count < maxItems) {
                    val mmsId = cursor.getLong(idIdx)
                    val msgBox = cursor.getInt(boxIdx)
                    if (msgBox == Telephony.Mms.MESSAGE_BOX_DRAFTS) continue

                    val isOutgoing = msgBox == Telephony.Mms.MESSAGE_BOX_SENT ||
                        msgBox == Telephony.Mms.MESSAGE_BOX_OUTBOX
                    val rawDate = cursor.getLong(dateIdx).coerceAtLeast(0L)
                    val timestampMillis = if (rawDate in 1L..99_999_999_999L) rawDate * 1000L else rawDate
                    val isRead = cursor.getInt(readIdx) == 1
                    val subject = if (subIdx >= 0) cursor.getString(subIdx).orEmpty().trim() else ""

                    val rawAddr = resolveMmsAddress(mmsId, isOutgoing) ?: continue
                    val address = SmsCategorizer.sanitizeAddress(rawAddr).ifEmpty { "Unknown" }
                    val body = resolveMmsText(mmsId, subject)
                    if (body.isEmpty()) continue

                    val threadKey = SmsCategorizer.normalizeThreadKey(address)
                    val result = SmsCategorizer.categorize(address, body)

                    if (canReadContacts && !resolvedNames.containsKey(threadKey) && SmsCategorizer.isDialablePhoneNumber(address)) {
                        resolveContactName(address)?.let { resolvedNames[threadKey] = it }
                    }

                    outMessages.add(
                        SmsMessageItem(
                            id = "mms_$mmsId",
                            threadKey = threadKey,
                            address = address,
                            body = body,
                            timestampMillis = timestampMillis,
                            isOutgoing = isOutgoing,
                            isRead = isRead || isOutgoing,
                            autoCategory = result.category,
                            extractedOtp = result.extractedOtp,
                            parsedTransaction = result.parsedTransaction
                        )
                    )
                    count++
                }
            }
        } catch (_: SecurityException) {
            // Ignored
        } catch (_: Exception) {
            // MMS table unavailable or non-standard columns
        }
    }

    private fun resolveMmsAddress(mmsId: Long, isOutgoing: Boolean): String? {
        val targetType = if (isOutgoing) 151 else 137 // PduHeaders.TO : PduHeaders.FROM
        val addrUri = Uri.withAppendedPath(Telephony.Mms.CONTENT_URI, "$mmsId/addr")
        val projection = arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE)
        var fallback: String? = null
        try {
            context.contentResolver.query(addrUri, projection, null, null, null)?.use { cursor ->
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Mms.Addr.ADDRESS)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Mms.Addr.TYPE)
                while (cursor.moveToNext()) {
                    val addr = cursor.getString(addrIdx)?.trim().orEmpty()
                    if (addr.isEmpty() || addr.equals("insert-address-token", ignoreCase = true)) continue
                    val type = cursor.getInt(typeIdx)
                    if (type == targetType) return addr
                    if (fallback == null) fallback = addr
                }
            }
        } catch (_: Exception) {
            return null
        }
        return fallback
    }

    private fun resolveMmsText(mmsId: Long, subject: String): String {
        val partUri = Uri.parse("content://mms/part")
        val projection = arrayOf(Telephony.Mms.Part.CONTENT_TYPE, Telephony.Mms.Part.TEXT)
        val textParts = mutableListOf<String>()
        val mediaLabels = linkedSetOf<String>()
        try {
            context.contentResolver.query(
                partUri,
                projection,
                "${Telephony.Mms.Part.MSG_ID} = ?",
                arrayOf(mmsId.toString()),
                null
            )?.use { cursor ->
                val ctIdx = cursor.getColumnIndexOrThrow(Telephony.Mms.Part.CONTENT_TYPE)
                val textIdx = cursor.getColumnIndexOrThrow(Telephony.Mms.Part.TEXT)
                while (cursor.moveToNext()) {
                    val ct = cursor.getString(ctIdx).orEmpty().lowercase()
                    when {
                        ct == "text/plain" -> {
                            val txt = cursor.getString(textIdx)?.trim().orEmpty()
                            if (txt.isNotEmpty()) textParts.add(txt)
                        }
                        ct == "text/html" -> {
                            val rawHtml = cursor.getString(textIdx)?.trim().orEmpty()
                            if (rawHtml.isNotEmpty()) {
                                val plain = Html.fromHtml(rawHtml, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                                if (plain.isNotEmpty()) textParts.add(plain)
                            }
                        }
                        ct.startsWith("image/") -> mediaLabels.add("[Photo]")
                        ct.startsWith("video/") -> mediaLabels.add("[Video]")
                        ct.startsWith("audio/") -> mediaLabels.add("[Audio]")
                        ct == "text/x-vcard" || ct == "text/vcard" -> mediaLabels.add("[Contact card]")
                    }
                }
            }
        } catch (_: Exception) {
            // Fall through to subject
        }
        val combinedText = textParts.joinToString("\n").trim()
        val mediaTag = mediaLabels.joinToString(" ")
        return when {
            combinedText.isNotEmpty() && subject.isNotEmpty() && mediaTag.isNotEmpty() -> "$subject\n$mediaTag $combinedText"
            combinedText.isNotEmpty() && subject.isNotEmpty() -> "$subject\n$combinedText"
            combinedText.isNotEmpty() && mediaTag.isNotEmpty() -> "$mediaTag $combinedText"
            combinedText.isNotEmpty() -> combinedText
            subject.isNotEmpty() && mediaTag.isNotEmpty() -> "$subject\n$mediaTag"
            subject.isNotEmpty() -> subject
            mediaTag.isNotEmpty() -> mediaTag
            else -> ""
        }
    }

    private fun resolveContactName(phoneNumber: String): String? {
        contactNameCache[phoneNumber]?.let { return it.ifEmpty { null } }
        if (contactNameCache.size >= MAX_CONTACT_CACHE_SIZE) {
            contactNameCache.clear()
        }
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneNumber)
        )
        val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)
        val name = try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
        contactNameCache[phoneNumber] = name.orEmpty()
        return name
    }

    suspend fun loadContactSuggestions(query: String): List<ContactSuggestion> =
        withContext(Dispatchers.IO) {
            if (!hasContactsPermission()) return@withContext emptyList()
            val results = mutableListOf<ContactSuggestion>()
            val seenNumbers = mutableSetOf<String>()
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val safeQuery = query.trim().take(MAX_CONTACT_QUERY_LENGTH)
            val escapedQuery = safeQuery
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")

            val selection = if (escapedQuery.isNotEmpty()) {
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? ESCAPE '\\' OR " +
                    "${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ? ESCAPE '\\'"
            } else {
                null
            }
            val args = if (escapedQuery.isNotEmpty()) arrayOf("%$escapedQuery%", "%$escapedQuery%") else null

            try {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    selection,
                    args,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (cursor.moveToNext() && results.size < 25) {
                        val name = cursor.getString(nameIdx)?.trim().orEmpty()
                        val number = SmsCategorizer.sanitizeAddress(cursor.getString(numIdx).orEmpty())
                        val key = SmsCategorizer.normalizeThreadKey(number)
                        if (number.isNotEmpty() && seenNumbers.add(key)) {
                            results.add(ContactSuggestion(name = name.ifEmpty { number }, phoneNumber = number))
                        }
                    }
                }
            } catch (_: Exception) {
                return@withContext emptyList()
            }
            results
        }

    fun sendSms(address: String, body: String): Boolean {
        if (!hasSendSmsPermission()) return false
        val safeAddr = SmsCategorizer.sanitizeDialerNumber(address) ?: return false
        val safeBody = SmsCategorizer.sanitizeBody(body)
        if (safeBody.isEmpty()) return false

        return try {
            @Suppress("DEPRECATION")
            val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(safeBody)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(safeAddr, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(safeAddr, null, safeBody, null, null)
            }
            if (isDefaultSmsApp()) {
                try {
                    val values = ContentValues().apply {
                        put(Telephony.Sms.ADDRESS, safeAddr)
                        put(Telephony.Sms.BODY, safeBody)
                        put(Telephony.Sms.DATE, System.currentTimeMillis())
                        put(Telephony.Sms.READ, 1)
                        put(Telephony.Sms.SEEN, 1)
                        put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                    }
                    context.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, values)
                } catch (_: Exception) {
                    // Best-effort system sent box insert
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun markAddressReadInProvider(address: String) {
        if (!isDefaultSmsApp()) return
        val safeAddr = SmsCategorizer.sanitizeAddress(address)
        if (safeAddr.isEmpty()) return
        try {
            val values = ContentValues().apply {
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            context.contentResolver.update(
                Telephony.Sms.Inbox.CONTENT_URI,
                values,
                "${Telephony.Sms.ADDRESS} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(safeAddr)
            )
        } catch (_: Exception) {
            // Best-effort system read sync
        }
    }

    fun openExternalSmsComposer(address: String, body: String) {
        val safeAddr = SmsCategorizer.sanitizeDialerNumber(address) ?: return
        val safeBody = SmsCategorizer.sanitizeBody(body)
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(safeAddr)}")
            putExtra("sms_body", safeBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // No SMS handler installed
        }
    }

    fun openDialer(phoneNumber: String) {
        val safeNumber = SmsCategorizer.sanitizeDialerNumber(phoneNumber) ?: return
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(safeNumber)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // No dialer installed
        }
    }

    companion object {
        private const val MAX_CONTACT_CACHE_SIZE = 1000
        private const val MAX_CONTACT_QUERY_LENGTH = 64
    }
}
