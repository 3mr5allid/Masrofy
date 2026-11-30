package com.masroofy.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val store = TransactionStore(context)
        Telephony.Sms.Intents.getMessagesFromIntent(intent).forEach { sms ->
            val tx = SmsParser.parse(sms.originatingAddress.orEmpty(), sms.messageBody.orEmpty(), sms.timestampMillis)
            if (tx != null) store.addIfNew(tx)
        }
        store.close()
    }
}
