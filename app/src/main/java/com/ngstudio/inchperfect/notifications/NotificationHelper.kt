package com.ngstudio.carparkingmaster.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ngstudio.carparkingmaster.MainActivity
import com.ngstudio.carparkingmaster.R
import com.ngstudio.carparkingmaster.core.GameRepo
import com.ngstudio.carparkingmaster.telemetry.CrashReporter

object NotificationHelper {
    const val EXTRA_NOTIF_SOURCE = "notif_source"
    const val EXTRA_NOTIF_TYPE = "notif_type"
    const val EXTRA_TARGET_TAB = "notif_tab"
    const val EXTRA_TARGET_LEVEL = "notif_level"

    const val ID_DAILY = 1001
    const val ID_COMEBACK = 1002

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val daily = NotificationChannel(
            ctx.getString(R.string.notif_channel_daily_id),
            ctx.getString(R.string.notif_channel_daily_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = ctx.getString(R.string.notif_channel_daily_desc)
        }

        val updates = NotificationChannel(
            ctx.getString(R.string.fcm_default_channel_id),
            ctx.getString(R.string.fcm_default_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = ctx.getString(R.string.fcm_default_channel_desc)
        }

        nm.createNotificationChannels(listOf(daily, updates))
    }

    fun hasPermission(ctx: Context): Boolean {
        val osEnabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        if (!osEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showNotification(
        ctx: Context,
        notificationId: Int,
        channelId: String,
        title: String,
        body: String,
        source: String,
        type: String,
        targetTab: String? = null,
        targetLevel: Int? = null,
    ) {
        if (!GameRepo.settings.value.notificationsEnabled) return
        if (!hasPermission(ctx)) return
        createChannels(ctx)

        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NOTIF_SOURCE, source)
            putExtra(EXTRA_NOTIF_TYPE, type)
            if (!targetTab.isNullOrBlank()) putExtra(EXTRA_TARGET_TAB, targetTab)
            if (targetLevel != null && targetLevel > 0) putExtra(EXTRA_TARGET_LEVEL, targetLevel)
        }

        val pendingIntent = PendingIntent.getActivity(
            ctx,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(ctx, R.color.brand_cyan))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (channelId == ctx.getString(R.string.fcm_default_channel_id)) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                },
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(ctx).notify(notificationId, notification)
        }.onFailure { err ->
            CrashReporter.recordNonFatal("NotificationHelper.show", err)
        }
    }
}
