package com.masroofy.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val store = TransactionStore(context)
        try {
            val rules = store.rules()
            // A long SMS arrives as several parts from the same sender: join them before parsing.
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
                .groupBy { it.originatingAddress.orEmpty() }
                .forEach { (sender, parts) ->
                    val body = parts.joinToString("") { it.messageBody.orEmpty() }
                    val tx = SmsParser.parse(sender, body, System.currentTimeMillis()) ?: return@forEach
                    if (store.addIfNew(tx, realtime = true) && store.notificationsEnabled()) {
                        NotificationHelper.show(context, tx, Categorizer.effective(tx, rules), store.balance())
                    }
                }
        } finally {
            store.close()
        }
    }
}
