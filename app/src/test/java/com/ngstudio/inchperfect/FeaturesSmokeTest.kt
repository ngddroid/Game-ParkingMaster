package com.ngstudio.carparkingmaster

import com.ngstudio.carparkingmaster.core.Profile
import com.ngstudio.carparkingmaster.core.Settings
import com.ngstudio.carparkingmaster.telemetry.Analytics
import com.ngstudio.carparkingmaster.telemetry.CrashReporter
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturesSmokeTest {

    @Test
    fun settingsDefaultsEnableNotifications() {
        val s = Settings()
        assertTrue(s.notificationsEnabled)
    }

    @Test
    fun telemetryIsSafeWithoutAndroidContext() {
        CrashReporter.setScreen("test_screen")
        CrashReporter.setLevel(1, "Suburbs")
        CrashReporter.syncState(Profile(), Settings(), cleared = 0, totalStars = 0)
        CrashReporter.log("smoke_test")
        CrashReporter.recordNonFatal("smoke", RuntimeException("expected test"))

        Analytics.logScreen("test_screen")
        Analytics.logLevelStart(1, "Suburbs", "rookie")
        Analytics.logLevelWin(1, "Suburbs", 3, 95, 10.5, 0, perfect = true, firstClear = true, coinsEarned = 100)
        Analytics.logLevelCrash(1, "Suburbs", "wall", 3.2)
        Analytics.logBoosterUsed("rewind", 1)
        Analytics.logAdRewarded("REWIND")
        Analytics.logInAppUpdate("manual_check", "up_to_date")
        Analytics.logNotificationPermission(true)
        Analytics.logNotificationOpened("local", "daily_reward")
        Analytics.logPushReceived(hasNotification = true, hasData = false)
    }
}
