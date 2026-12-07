package com.ngstudio.carparkingmaster.notifications

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.ngstudio.carparkingmaster.BuildConfig
import com.ngstudio.carparkingmaster.R
import com.ngstudio.carparkingmaster.core.GameRepo
import com.ngstudio.carparkingmaster.telemetry.Analytics
import com.ngstudio.carparkingmaster.telemetry.CrashReporter

object PushNotifications {
    private const val TAG = "IPPush"
    private const val TOPIC_ALL = "all_players"
    private const val TOPIC_DEBUG = "debug_testers"
    private const val PREF_TOKEN = "fcm_token"

    fun init(ctx: Context) {
        runCatching {
            if (FirebaseApp.getApps(ctx).isEmpty()) FirebaseApp.initializeApp(ctx)
            val fm = FirebaseMessaging.getInstance()
            fm.isAutoInitEnabled = true
            fm.token.addOnSuccessListener { token ->
                saveToken(ctx, token)
            }.addOnFailureListener { err ->
                Log.w(TAG, "FCM token fetch failed: ${err.message}")
            }
            syncSubscription(GameRepo.settings.value.notificationsEnabled)
        }.onFailure { err ->
            Log.w(TAG, "Push init skipped: ${err.message}")
        }
    }

    fun syncSubscription(enabled: Boolean) {
        runCatching {
            val fm = FirebaseMessaging.getInstance()
            if (enabled) {
                fm.subscribeToTopic(TOPIC_ALL)
                if (BuildConfig.DEBUG) fm.subscribeToTopic(TOPIC_DEBUG)
            } else {
                fm.unsubscribeFromTopic(TOPIC_ALL)
                if (BuildConfig.DEBUG) fm.unsubscribeFromTopic(TOPIC_DEBUG)
            }
        }.onFailure { err ->
            CrashReporter.recordNonFatal("PushNotifications.syncTopic", err)
        }
    }

    internal fun saveToken(ctx: Context, token: String) {
        ctx.getSharedPreferences("inch_perfect", Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_TOKEN, token)
            .apply()
        if (BuildConfig.DEBUG) Log.d(TAG, "FCM_TOKEN: $token")
        CrashReporter.log("fcm_token_ready")
    }
}

class PushMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        PushNotifications.saveToken(applicationContext, token)
        PushNotifications.syncSubscription(GameRepo.settings.value.notificationsEnabled)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val hasNotif = message.notification != null
        val hasData = message.data.isNotEmpty()
        Analytics.logPushReceived(hasNotif, hasData)

        val title = message.notification?.title
            ?: message.data["title"]
            ?: getString(R.string.app_name)
        val body = message.notification?.body
            ?: message.data["body"]
            ?: message.data["message"]
            ?: return

        val tab = message.data["tab"]
        val level = message.data["level"]?.toIntOrNull()
        val channelId = message.notification?.channelId
            ?: message.data["channel_id"]
            ?: getString(R.string.fcm_default_channel_id)
        val notifId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()

        NotificationHelper.showNotification(
            ctx = applicationContext,
            notificationId = notifId,
            channelId = channelId,
            title = title,
            body = body,
            source = "push",
            type = message.data["type"] ?: "fcm",
            targetTab = tab,
            targetLevel = level,
        )
    }
}
