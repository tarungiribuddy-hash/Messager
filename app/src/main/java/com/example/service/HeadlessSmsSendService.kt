package com.example.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.TelephonyManager
import com.example.MessagesApp
import com.example.data.categorizer.SmsCategorizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class HeadlessSmsSendService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val extras = intent.extras
        val body = SmsCategorizer.sanitizeBody(extras?.getString(Intent.EXTRA_TEXT).orEmpty())
        val rawRecipient = intent.data?.schemeSpecificPart?.substringBefore("?").orEmpty()
        val recipient = SmsCategorizer.sanitizeDialerNumber(rawRecipient)

        if (recipient != null && body.isNotEmpty()) {
            val dataSource = (application as MessagesApp).container.deviceSmsDataSource
            serviceScope.launch {
                try {
                    dataSource.sendSms(recipient, body)
                } finally {
                    stopSelf(startId)
                }
            }
        } else {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
