package com.masroofy.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.text.NumberFormat
import java.util.Locale

object NotificationHelper {
    private const val CHANNEL = "transactions"

    fun show(context: Context, tx: Transaction, category: String, balance: Double) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "العمليات البنكية", NotificationManager.IMPORTANCE_HIGH))

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val income = tx.direction == Direction.INCOME
        val title = (if (income) "💰 دخل جديد: +" else "💸 مصروف جديد: −") + money(tx.amount)
        val what = listOfNotNull(Categorizer.merchantOf(tx.description), category).distinct().joinToString(" · ")
        val text = what + "\nالرصيد المحسوب: " + money(balance)

        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(what)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify(tx.key.hashCode(), notification)
    }

    private fun money(v: Double) = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 2 }.format(v) + " EGP"
}
