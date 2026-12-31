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
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

class DeviceSmsDataSource(private val context: Context) {

    @Volatile
    private var cachedContactNames: Map<String, String>? = null

    @Volatile
    private var lastContactsLoadAtMs: Long = 0L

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

    suspend fun loadDeviceMessages(limit: Int = DEFAULT_SMS_LIMIT): Pair<List<SmsMessageItem>, Map<String, String>> =
        loadDeviceMessagesProgressive(limit = limit) { _, _ -> }

    suspend fun loadDeviceMessagesProgressive(
        limit: Int = DEFAULT_SMS_LIMIT,
        initialBatchSize: Int = INITIAL_FAST_BATCH_SIZE,
        onInitialBatch: suspend (List<SmsMessageItem>, Map<String, String>) -> Unit
    ): Pair<List<SmsMessageItem>, Map<String, String>> = withContext(Dispatchers.IO) {
        if (!hasReadSmsPermission()) return@withContext emptyList<SmsMessageItem>() to emptyMap()

        val safeLimit = limit.coerceIn(1, 5000)
        val fastBatchTarget = initialBatchSize.coerceIn(1, safeLimit)
        val canReadContacts = hasContactsPermission()

        coroutineScope {
            // Start bulk contacts query concurrently; Phase 1 will not block on it.
            val contactsDeferred = async(Dispatchers.IO) {
                if (canReadContacts) loadBulkContactNames() else emptyMap()
            }

            // Phase 1: Bounded SQLite LIMIT query (~10-20ms on real phones) for instant inbox display.
            val initialMessages = querySmsBatch(limit = fastBatchTarget)
            if (initialMessages.isNotEmpty()) {
                onInitialBatch(initialMessages, cachedContactNames.orEmpty())
            }

            // Phase 2: Full bounded SMS history + recent batched MMS + complete contact names.
            val allMessages = if (safeLimit > fastBatchTarget && initialMessages.size >= fastBatchTarget) {
                querySmsBatch(limit = safeLimit)
            } else {
                initialMessages
            }

            val mutableMessages = allMessages.toMutableList()
            loadMmsMessages(
                maxItems = minOf(safeLimit, DEFAULT_MMS_LIMIT),
                outMessages = mutableMessages
            )

            val finalNames = contactsDeferred.await()
            mutableMessages.sortByDescending { it.timestampMillis }
            mutableMessages to finalNames
        }
    }

    private fun querySmsBatch(limit: Int): ArrayList<SmsMessageItem> {
        val messages = ArrayList<SmsMessageItem>(minOf(limit, 128))
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE
        )

        val cursor = try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC LIMIT $limit"
            )
        } catch (_: IllegalArgumentException) {
            // Fallback for custom providers that disallow LIMIT inside sortOrder
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )
        } catch (_: SecurityException) {
            return messages
        } catch (_: Exception) {
            return messages
        }

        cursor?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(Telephony.Sms._ID)
            val addrIdx = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIdx = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIdx = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val readIdx = c.getColumnIndexOrThrow(Telephony.Sms.READ)
            val typeIdx = c.getColumnIndexOrThrow(Telephony.Sms.TYPE)

            while (c.moveToNext() && messages.size < limit) {
                val type = c.getInt(typeIdx)
                if (type == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue

                val id = "sms_${c.getLong(idIdx)}"
                val rawAddr = c.getString(addrIdx).orEmpty()
                val address = SmsCategorizer.sanitizeAddress(rawAddr).ifEmpty { "Unknown" }
                val body = c.getString(bodyIdx).orEmpty()
                val date = c.getLong(dateIdx).coerceAtLeast(0L)
                val isRead = c.getInt(readIdx) == 1
                val isOutgoing = type == Telephony.Sms.MESSAGE_TYPE_SENT ||
                    type == Telephony.Sms.MESSAGE_TYPE_OUTBOX ||
                    type == Telephony.Sms.MESSAGE_TYPE_QUEUED

                val threadKey = SmsCategorizer.normalizeThreadKey(address)
                val result = SmsCategorizer.categorize(address, body)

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
            }
        }
        return messages
    }

    private fun loadBulkContactNames(): Map<String, String> {
        val now = System.currentTimeMillis()
        cachedContactNames?.let { cached ->
            if (now - lastContactsLoadAtMs < CONTACTS_CACHE_TTL_MS) {
                return cached
            }
        }
        val namesMap = HashMap<String, String>(256)
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} IS NOT NULL AND " +
            "${ContactsContract.CommonDataKinds.Phone.NUMBER} IS NOT NULL"
        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (nameIdx < 0 || numIdx < 0) return emptyMap()
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx)?.trim().orEmpty()
                    if (name.isEmpty()) continue
                    val number = cursor.getString(numIdx).orEmpty()
                    if (number.isEmpty()) continue
                    val key = SmsCategorizer.normalizeThreadKey(number)
                    if (key != "UNKNOWN" && !namesMap.containsKey(key)) {
                        namesMap[key] = name
                    }
                }
            }
        } catch (_: Exception) {
            return cachedContactNames ?: emptyMap()
        }
        cachedContactNames = namesMap
        lastContactsLoadAtMs = now
        return namesMap
    }

    private data class MmsHeader(
        val id: Long,
        val timestampMillis: Long,
        val isOutgoing: Boolean,
        val isRead: Boolean,
        val subject: String
    )

    private fun loadMmsMessages(
        maxItems: Int,
        outMessages: MutableList<SmsMessageItem>
    ) {
        val headers = ArrayList<MmsHeader>(minOf(maxItems, 64))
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

                while (cursor.moveToNext() && headers.size < maxItems) {
                    val msgBox = cursor.getInt(boxIdx)
                    if (msgBox == Telephony.Mms.MESSAGE_BOX_DRAFTS) continue
                    val mmsId = cursor.getLong(idIdx)
                    val isOutgoing = msgBox == Telephony.Mms.MESSAGE_BOX_SENT ||
                        msgBox == Telephony.Mms.MESSAGE_BOX_OUTBOX
                    val rawDate = cursor.getLong(dateIdx).coerceAtLeast(0L)
                    val timestampMillis = if (rawDate in 1L..99_999_999_999L) rawDate * 1000L else rawDate
                    val isRead = cursor.getInt(readIdx) == 1
                    val subject = if (subIdx >= 0) cursor.getString(subIdx).orEmpty().trim() else ""
                    headers.add(MmsHeader(mmsId, timestampMillis, isOutgoing, isRead, subject))
                }
            }
        } catch (_: SecurityException) {
            return
        } catch (_: Exception) {
            return
        }

        if (headers.isEmpty()) return

        // Batch-fetch text/media parts in chunks instead of 1 ContentResolver IPC per MMS.
        val partsByMmsId = batchLoadMmsParts(headers)

        for (header in headers) {
            val body = formatMmsBody(header.subject, partsByMmsId[header.id])
            if (body.isEmpty()) continue
            val rawAddr = resolveMmsAddress(header.id, header.isOutgoing) ?: continue
            val address = SmsCategorizer.sanitizeAddress(rawAddr).ifEmpty { "Unknown" }
            val threadKey = SmsCategorizer.normalizeThreadKey(address)
            val result = SmsCategorizer.categorize(address, body)

            outMessages.add(
                SmsMessageItem(
                    id = "mms_${header.id}",
                    threadKey = threadKey,
                    address = address,
                    body = body,
                    timestampMillis = header.timestampMillis,
                    isOutgoing = header.isOutgoing,
                    isRead = header.isRead || header.isOutgoing,
                    autoCategory = result.category,
                    extractedOtp = result.extractedOtp,
                    parsedTransaction = result.parsedTransaction
                )
            )
        }
    }

    private class MmsPartAccumulator {
        val textParts = mutableListOf<String>()
        val mediaLabels = linkedSetOf<String>()
    }

    private fun batchLoadMmsParts(headers: List<MmsHeader>): Map<Long, MmsPartAccumulator> {
        val result = HashMap<Long, MmsPartAccumulator>(headers.size)
        val partUri = Uri.parse("content://mms/part")
        val projection = arrayOf(
            Telephony.Mms.Part.MSG_ID,
            Telephony.Mms.Part.CONTENT_TYPE,
            Telephony.Mms.Part.TEXT
        )

        headers.chunked(50).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val args = chunk.map { it.id.toString() }.toTypedArray()
            try {
                context.contentResolver.query(
                    partUri,
                    projection,
                    "${Telephony.Mms.Part.MSG_ID} IN ($placeholders)",
                    args,
                    null
                )?.use { cursor ->
                    val midIdx = cursor.getColumnIndex(Telephony.Mms.Part.MSG_ID)
                    val ctIdx = cursor.getColumnIndex(Telephony.Mms.Part.CONTENT_TYPE)
                    val textIdx = cursor.getColumnIndex(Telephony.Mms.Part.TEXT)
                    if (midIdx < 0 || ctIdx < 0 || textIdx < 0) return@use
                    while (cursor.moveToNext()) {
                        val mmsId = cursor.getLong(midIdx)
                        val ct = cursor.getString(ctIdx).orEmpty().lowercase()
                        val acc = result.getOrPut(mmsId) { MmsPartAccumulator() }
                        when {
                            ct == "text/plain" -> {
                                val txt = cursor.getString(textIdx)?.trim().orEmpty()
                                if (txt.isNotEmpty()) acc.textParts.add(txt)
                            }
                            ct == "text/html" -> {
                                val rawHtml = cursor.getString(textIdx)?.trim().orEmpty()
                                if (rawHtml.isNotEmpty()) {
                                    val plain = Html.fromHtml(rawHtml, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                                    if (plain.isNotEmpty()) acc.textParts.add(plain)
                                }
                            }
                            ct.startsWith("image/") -> acc.mediaLabels.add("[Photo]")
                            ct.startsWith("video/") -> acc.mediaLabels.add("[Video]")
                            ct.startsWith("audio/") -> acc.mediaLabels.add("[Audio]")
                            ct == "text/x-vcard" || ct == "text/vcard" -> acc.mediaLabels.add("[Contact card]")
                        }
                    }
                }
            } catch (_: Exception) {
                // Continue with subject fallback
            }
        }
        return result
    }

    private fun formatMmsBody(subject: String, parts: MmsPartAccumulator?): String {
        val combinedText = parts?.textParts?.joinToString("\n")?.trim().orEmpty()
        val mediaTag = parts?.mediaLabels?.joinToString(" ").orEmpty()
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
        private const val DEFAULT_SMS_LIMIT = 1200
        private const val DEFAULT_MMS_LIMIT = 60
        private const val INITIAL_FAST_BATCH_SIZE = 40
        private const val CONTACTS_CACHE_TTL_MS = 60_000L
        private const val MAX_CONTACT_QUERY_LENGTH = 64
    }
}
