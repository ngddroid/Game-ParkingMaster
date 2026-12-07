package com.ngstudio.carparkingmaster.notifications

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ngstudio.carparkingmaster.core.GameRepo
import com.ngstudio.carparkingmaster.telemetry.CrashReporter
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object LocalNotifications {
    private const val WORK_DAILY = "inch_perfect_daily_reminder"
    private const val WORK_COMEBACK = "inch_perfect_comeback_reminder"

    fun scheduleAll(ctx: Context) {
        if (!GameRepo.settings.value.notificationsEnabled || !NotificationHelper.hasPermission(ctx)) {
            cancelAll(ctx)
            return
        }
        scheduleDailyOnly(ctx)
        scheduleComebackOnly(ctx)
    }

    fun scheduleDailyOnly(ctx: Context) {
        if (!GameRepo.settings.value.notificationsEnabled || !NotificationHelper.hasPermission(ctx)) return
        val delayMinutes = nextEveningDelayMinutes()
        val req = OneTimeWorkRequestBuilder<LocalReminderWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setInputData(workDataOf(LocalReminderWorker.KEY_TYPE to LocalReminderWorker.TYPE_DAILY))
            .build()
        runCatching {
            WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_DAILY, ExistingWorkPolicy.REPLACE, req)
        }.onFailure { CrashReporter.recordNonFatal("LocalNotifications.daily", it) }
    }

    private fun scheduleComebackOnly(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<LocalReminderWorker>()
            .setInitialDelay(72L, TimeUnit.HOURS)
            .setInputData(workDataOf(LocalReminderWorker.KEY_TYPE to LocalReminderWorker.TYPE_COMEBACK))
            .build()
        runCatching {
            WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_COMEBACK, ExistingWorkPolicy.REPLACE, req)
        }.onFailure { CrashReporter.recordNonFatal("LocalNotifications.comeback", it) }
    }

    fun cancelAll(ctx: Context) {
        runCatching {
            val wm = WorkManager.getInstance(ctx)
            wm.cancelUniqueWork(WORK_DAILY)
            wm.cancelUniqueWork(WORK_COMEBACK)
        }.onFailure { CrashReporter.recordNonFatal("LocalNotifications.cancel", it) }
    }

    /** Schedules next reminder at ~18:30 local time, at least 12 hours from now. */
    private fun nextEveningDelayMinutes(): Long {
        val now = LocalDateTime.now()
        var target = now.toLocalDate().atTime(LocalTime.of(18, 30))
        if (Duration.between(now, target).toHours() < 12) {
            target = target.plusDays(1)
            if (Duration.between(now, target).toHours() < 12) {
                target = target.plusDays(1)
            }
        }
        return Duration.between(now, target).toMinutes().coerceAtLeast(12L * 60L)
    }
}
