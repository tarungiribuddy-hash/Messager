package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        // Notify user that a new MMS message arrived; Android's Telephony/Mms provider
        // or carrier download handles PDU storage and triggers our ContentObserver.
        SmsDeliverReceiver.postIncomingNotification(
            context = context,
            sender = "New MMS",
            body = "You received a new multimedia message"
        )
    }
}
