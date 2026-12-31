package com.example.data.source

import com.example.data.model.MessageCategory
import com.example.data.model.ParsedTransaction
import com.example.data.model.SmsMessageItem
import com.example.data.model.TransactionDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Ultra-fast binary cold-start snapshot of recent SMS messages and contact names (~3-5ms read).
 * Keeps zero sensitive data in backups (lives inside filesDir with allowBackup=false).
 */
class InboxSnapshotCache(private val filesDir: File) {

    private val cacheFile: File
        get() = File(filesDir, CACHE_FILE_NAME)

    suspend fun loadSnapshot(): Pair<List<SmsMessageItem>, Map<String, String>>? = withContext(Dispatchers.IO) {
        val file = cacheFile
        if (!file.exists() || file.length() > MAX_CACHE_BYTES) return@withContext null
        try {
            DataInputStream(BufferedInputStream(file.inputStream(), 16 * 1024)).use { input ->
                val version = input.readInt()
                if (version != FORMAT_VERSION) return@withContext null

                val msgCount = input.readInt().coerceIn(0, MAX_CACHED_MESSAGES)
                val messages = ArrayList<SmsMessageItem>(msgCount)
                repeat(msgCount) {
                    val id = input.readUTF()
                    val threadKey = input.readUTF()
                    val address = input.readUTF()
                    val body = input.readUTF()
                    val timestampMillis = input.readLong()
                    val isOutgoing = input.readBoolean()
                    val isRead = input.readBoolean()
                    val catId = input.readUTF()
                    val autoCategory = MessageCategory.fromId(catId)
                    val hasOtp = input.readBoolean()
                    val extractedOtp = if (hasOtp) input.readUTF() else null
                    val hasTxn = input.readBoolean()
                    val parsedTxn = if (hasTxn) {
                        ParsedTransaction(
                            amountDisplay = input.readUTF(),
                            numericValue = input.readDouble(),
                            currencySymbol = input.readUTF(),
                            direction = TransactionDirection.entries.getOrElse(input.readInt()) {
                                TransactionDirection.UNKNOWN
                            }
                        )
                    } else null

                    messages.add(
                        SmsMessageItem(
                            id = id,
                            threadKey = threadKey,
                            address = address,
                            body = body,
                            timestampMillis = timestampMillis,
                            isOutgoing = isOutgoing,
                            isRead = isRead,
                            autoCategory = autoCategory,
                            extractedOtp = extractedOtp,
                            parsedTransaction = parsedTxn
                        )
                    )
                }

                val nameCount = input.readInt().coerceIn(0, MAX_CACHED_NAMES)
                val names = HashMap<String, String>(nameCount * 2)
                repeat(nameCount) {
                    val key = input.readUTF()
                    val value = input.readUTF()
                    names[key] = value
                }
                messages to names
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveSnapshot(
        messages: List<SmsMessageItem>,
        names: Map<String, String>
    ) = withContext(Dispatchers.IO) {
        try {
            val trimmedMessages = if (messages.size > MAX_CACHED_MESSAGES) {
                messages.subList(0, MAX_CACHED_MESSAGES)
            } else {
                messages
            }
            val activeKeys = HashSet<String>(trimmedMessages.size * 2)
            for (msg in trimmedMessages) activeKeys.add(msg.threadKey)

            val filteredNames = HashMap<String, String>(activeKeys.size * 2)
            for ((k, v) in names) {
                if (k in activeKeys && filteredNames.size < MAX_CACHED_NAMES) {
                    filteredNames[k] = v
                }
            }

            val tmpFile = File(filesDir, "$CACHE_FILE_NAME.tmp")
            DataOutputStream(BufferedOutputStream(tmpFile.outputStream(), 16 * 1024)).use { out ->
                out.writeInt(FORMAT_VERSION)
                out.writeInt(trimmedMessages.size)
                for (msg in trimmedMessages) {
                    out.writeUTF(msg.id.take(64))
                    out.writeUTF(msg.threadKey.take(64))
                    out.writeUTF(msg.address.take(64))
                    out.writeUTF(msg.body.take(1600))
                    out.writeLong(msg.timestampMillis)
                    out.writeBoolean(msg.isOutgoing)
                    out.writeBoolean(msg.isRead)
                    out.writeUTF(msg.autoCategory.id)
                    val otp = msg.extractedOtp
                    if (otp != null) {
                        out.writeBoolean(true)
                        out.writeUTF(otp.take(16))
                    } else {
                        out.writeBoolean(false)
                    }
                    val txn = msg.parsedTransaction
                    if (txn != null) {
                        out.writeBoolean(true)
                        out.writeUTF(txn.amountDisplay.take(32))
                        out.writeDouble(txn.numericValue)
                        out.writeUTF(txn.currencySymbol.take(8))
                        out.writeInt(txn.direction.ordinal)
                    } else {
                        out.writeBoolean(false)
                    }
                }

                out.writeInt(filteredNames.size)
                for ((k, v) in filteredNames) {
                    out.writeUTF(k.take(64))
                    out.writeUTF(v.take(128))
                }
            }
            if (!tmpFile.renameTo(cacheFile)) {
                tmpFile.copyTo(cacheFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (_: Exception) {
            // Best-effort cache write
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        try {
            cacheFile.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "inbox_snapshot_v1.bin"
        private const val FORMAT_VERSION = 1
        private const val MAX_CACHED_MESSAGES = 120
        private const val MAX_CACHED_NAMES = 250
        private const val MAX_CACHE_BYTES = 512L * 1024L
    }
}
