package com.ngstudio.carparkingmaster.telemetry

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.ngstudio.carparkingmaster.core.Economy

/**
 * Centralized Firebase Analytics event and user-property logger.
 * Safe to invoke from any context; no-ops if Firebase isn't initialized.
 */
object Analytics {
    private const val TAG = "IPAnalytics"
    private var fa: FirebaseAnalytics? = null

    fun init(ctx: Context) {
        runCatching {
            if (FirebaseApp.getApps(ctx).isEmpty()) FirebaseApp.initializeApp(ctx)
            fa = FirebaseAnalytics.getInstance(ctx).apply {
                setAnalyticsCollectionEnabled(true)
            }
        }.onFailure { err ->
            Log.w(TAG, "Analytics init skipped: ${err.message}")
        }
    }

    fun syncUserProperties(
        cleared: Int,
        controlScheme: String,
        notificationsEnabled: Boolean,
    ) {
        val a = fa ?: return
        runCatching {
            a.setUserProperty("rank_title", Economy.rankTitle(cleared).take(36))
            a.setUserProperty("control_scheme", controlScheme.take(36))
            a.setUserProperty("notifications_on", notificationsEnabled.toString())
        }
    }

    fun logScreen(screenName: String, screenClass: String = "MainActivity") {
        val a = fa ?: return
        runCatching {
            val b = Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, screenName.take(100))
                putString(FirebaseAnalytics.Param.SCREEN_CLASS, screenClass.take(100))
            }
            a.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, b)
        }
        CrashReporter.setScreen(screenName)
    }

    fun logOnboardingComplete(scheme: String) = log("onboarding_complete") {
        putString("control_scheme", scheme.take(100))
    }

    fun logLevelStart(level: Int, district: String, carId: String) {
        log(FirebaseAnalytics.Event.LEVEL_START) {
            putString(FirebaseAnalytics.Param.LEVEL_NAME, "level_$level")
            putLong("level_number", level.toLong())
            putString("district", district.take(100))
            putString("car_id", carId.take(100))
        }
        CrashReporter.setLevel(level, district)
    }

    fun logLevelWin(
        level: Int,
        district: String,
        stars: Int,
        precision: Int,
        timeSec: Double,
        cones: Int,
        perfect: Boolean,
        firstClear: Boolean,
        coinsEarned: Int,
    ) {
        log(FirebaseAnalytics.Event.LEVEL_END) {
            putString(FirebaseAnalytics.Param.LEVEL_NAME, "level_$level")
            putLong(FirebaseAnalytics.Param.SUCCESS, 1L)
            putLong("level_number", level.toLong())
            putString("district", district.take(100))
            putLong("stars", stars.toLong())
            putLong("precision", precision.toLong())
            putDouble("time_sec", timeSec)
            putLong("cones_hit", cones.toLong())
            putLong("inch_perfect", if (perfect) 1L else 0L)
            putLong("first_clear", if (firstClear) 1L else 0L)
        }
        if (coinsEarned > 0) {
            logEarnCurrency("level_$level", coinsEarned)
        }
    }

    fun logLevelCrash(
        level: Int,
        district: String,
        crashKind: String,
        timeSec: Double,
    ) {
        log(FirebaseAnalytics.Event.LEVEL_END) {
            putString(FirebaseAnalytics.Param.LEVEL_NAME, "level_$level")
            putLong(FirebaseAnalytics.Param.SUCCESS, 0L)
            putLong("level_number", level.toLong())
            putString("district", district.take(100))
            putString("crash_kind", crashKind.take(100))
            putDouble("time_sec", timeSec)
        }
    }

    fun logBoosterUsed(kind: String, level: Int) = log("booster_used") {
        putString("booster_kind", kind.take(100))
        putLong("level_number", level.toLong())
    }

    fun logAdRewarded(placement: String) = log("ad_rewarded") {
        putString("placement", placement.lowercase().take(100))
    }

    fun logSpendCurrency(itemType: String, itemName: String, currency: String, amount: Int) =
        log(FirebaseAnalytics.Event.SPEND_VIRTUAL_CURRENCY) {
            putString(FirebaseAnalytics.Param.ITEM_NAME, itemName.take(100))
            putString("item_category", itemType.take(100))
            putString(FirebaseAnalytics.Param.VIRTUAL_CURRENCY_NAME, currency.take(100))
            putLong(FirebaseAnalytics.Param.VALUE, amount.toLong())
        }

    fun logEarnCurrency(source: String, amount: Int) =
        log(FirebaseAnalytics.Event.EARN_VIRTUAL_CURRENCY) {
            putString(FirebaseAnalytics.Param.VIRTUAL_CURRENCY_NAME, "coins")
            putLong(FirebaseAnalytics.Param.VALUE, amount.toLong())
            putString("source", source.take(100))
        }

    fun logAchievementUnlocked(id: String, title: String) =
        log(FirebaseAnalytics.Event.UNLOCK_ACHIEVEMENT) {
            putString(FirebaseAnalytics.Param.ACHIEVEMENT_ID, id.take(100))
            putString("achievement_title", title.take(100))
        }

    fun logDailyRewardClaimed(dayIndex: Int, streak: Int, coins: Int) {
        log("daily_reward_claimed") {
            putLong("day", dayIndex.toLong())
            putLong("streak", streak.toLong())
            putLong("coins", coins.toLong())
        }
        logEarnCurrency("daily_login", coins)
    }

    fun logLuckySpin(prizeLabel: String, viaAd: Boolean) = log("lucky_spin") {
        putString("prize", prizeLabel.take(100))
        putLong("via_ad", if (viaAd) 1L else 0L)
    }

    fun logMissionClaimed(kind: String, reward: Int) {
        log("mission_claimed") {
            putString("mission_kind", kind.take(100))
            putLong("reward", reward.toLong())
        }
        logEarnCurrency("daily_mission", reward)
    }

    fun logChestOpened(source: String, prize: String) = log("chest_opened") {
        putString("source", source.take(100))
        putString("prize", prize.take(100))
    }

    fun logShare() = log(FirebaseAnalytics.Event.SHARE) {
        putString(FirebaseAnalytics.Param.CONTENT_TYPE, "game")
        putString(FirebaseAnalytics.Param.ITEM_ID, "inch_perfect")
    }

    fun logNotificationPermission(granted: Boolean) = log("notification_permission") {
        putLong("granted", if (granted) 1L else 0L)
    }

    fun logNotificationSettingChanged(enabled: Boolean) = log("notification_setting") {
        putLong("enabled", if (enabled) 1L else 0L)
    }

    fun logNotificationOpened(source: String, type: String) = log("notification_opened") {
        putString("source", source.take(100))
        putString("type", type.take(100))
    }

    fun logPushReceived(hasNotification: Boolean, hasData: Boolean) = log("push_received") {
        putLong("has_notification", if (hasNotification) 1L else 0L)
        putLong("has_data", if (hasData) 1L else 0L)
    }

    fun logInAppUpdate(action: String, status: String) = log("in_app_update") {
        putString("action", action.take(100))
        putString("status", status.take(100))
    }

    private inline fun log(name: String, block: Bundle.() -> Unit = {}) {
        val a = fa ?: return
        runCatching {
            val b = Bundle().apply(block)
            a.logEvent(name, b)
        }
    }
}
