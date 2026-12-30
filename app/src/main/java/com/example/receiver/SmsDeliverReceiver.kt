package com.example.receiver

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.categorizer.SmsCategorizer
import com.example.data.model.MessageCategory

class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (parts.isNullOrEmpty()) return

        val groupedBodies = linkedMapOf<String, StringBuilder>()
        val groupedTimestamps = linkedMapOf<String, Long>()

        for (sms in parts) {
            val rawAddress = sms.displayOriginatingAddress ?: sms.originatingAddress.orEmpty()
            val address = SmsCategorizer.sanitizeAddress(rawAddress).ifEmpty { "Unknown" }
            groupedBodies.getOrPut(address) { StringBuilder() }.append(sms.displayMessageBody.orEmpty())
            val ts = sms.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            groupedTimestamps[address] = maxOf(groupedTimestamps[address] ?: 0L, ts)
        }

        for ((address, bodyBuilder) in groupedBodies) {
            val body = bodyBuilder.toString()
            val timestamp = groupedTimestamps[address] ?: System.currentTimeMillis()

            // Persist incoming SMS in the system Telephony provider as required for the Default SMS App
            try {
                val values = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, address)
                    put(Telephony.Sms.BODY, body)
                    put(Telephony.Sms.DATE, timestamp)
                    put(Telephony.Sms.DATE_SENT, timestamp)
                    put(Telephony.Sms.READ, 0)
                    put(Telephony.Sms.SEEN, 0)
                    put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
                }
                context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
            } catch (_: Exception) {
                // Ignored if not default SMS app or provider rejects insert
            }

            postIncomingNotification(context, address, body)
        }
    }

    companion object {
        const val CHANNEL_ID = "incoming_messages_channel"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java) ?: return
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.notification_channel_messages),
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = context.getString(R.string.notification_channel_messages_desc)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        fun postIncomingNotification(context: Context, sender: String, body: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }

            ensureChannel(context)
            val category = SmsCategorizer.categorize(sender, body).category
            val categoryLabel = if (category != MessageCategory.ALL) " · ${category.displayName}" else ""

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                sender.hashCode(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.sym_action_chat)
                .setContentTitle("$sender$categoryLabel")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            try {
                NotificationManagerCompat.from(context).notify(sender.hashCode(), notification)
            } catch (_: SecurityException) {
                // Notification permission denied
            }
        }
    }
}
