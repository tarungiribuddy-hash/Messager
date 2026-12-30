package com.example.data.source

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.data.categorizer.SmsCategorizer
import com.example.data.model.ContactSuggestion
import com.example.data.model.SmsMessageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeviceSmsDataSource(private val context: Context) {

    private val contactNameCache = mutableMapOf<String, String>()

    fun hasReadSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasSendSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun loadDeviceMessages(limit: Int = 500): Pair<List<SmsMessageItem>, Map<String, String>> =
        withContext(Dispatchers.IO) {
            if (!hasReadSmsPermission()) return@withContext emptyList<SmsMessageItem>() to emptyMap()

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
                    while (cursor.moveToNext() && count < limit) {
                        val id = cursor.getLong(idIdx).toString()
                        val address = cursor.getString(addrIdx)?.trim().orEmpty().ifEmpty { "Unknown" }
                        val body = cursor.getString(bodyIdx).orEmpty()
                        val date = cursor.getLong(dateIdx)
                        val isRead = cursor.getInt(readIdx) == 1
                        val type = cursor.getInt(typeIdx)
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
                return@withContext emptyList<SmsMessageItem>() to emptyMap()
            }

            messages to resolvedNames
        }

    private fun resolveContactName(phoneNumber: String): String? {
        contactNameCache[phoneNumber]?.let { return it.ifEmpty { null } }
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
            val selection = if (query.isNotBlank()) {
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
            } else {
                null
            }
            val args = if (query.isNotBlank()) arrayOf("%$query%", "%$query%") else null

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
                        val number = cursor.getString(numIdx)?.trim().orEmpty()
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
        return try {
            @Suppress("DEPRECATION")
            val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(body)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(address, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(address, null, body, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openExternalSmsComposer(address: String, body: String) {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(address)}")
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // No SMS handler installed
        }
    }

    fun openDialer(phoneNumber: String) {
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(phoneNumber)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // No dialer installed
        }
    }
}
