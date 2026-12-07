package com.ngstudio.carparkingmaster.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ngstudio.carparkingmaster.R
import com.ngstudio.carparkingmaster.core.GameRepo
import com.ngstudio.carparkingmaster.game.level.Districts

class LocalReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!GameRepo.settings.value.notificationsEnabled) return Result.success()
        if (!NotificationHelper.hasPermission(applicationContext)) return Result.success()

        val type = inputData.getString(KEY_TYPE) ?: TYPE_DAILY
        val channelId = applicationContext.getString(R.string.notif_channel_daily_id)
        val profile = GameRepo.profile.value
        val today = GameRepo.today()
        val level = GameRepo.currentLevel()
        val district = Districts.of(level).name

        when (type) {
            TYPE_DAILY -> {
                val (title, body, tab) = when {
                    profile.chestStars >= 50 -> Triple(
                        "Star Chest Ready!",
                        "You have ${profile.chestStars} stars! Open your Star Chest for 750 coins & a Rewind.",
                        "play",
                    )
                    profile.loginClaimedDay != today && profile.loginStreak > 0 -> Triple(
                        "Keep Your ${profile.loginStreak}-Day Streak!",
                        "Your Daily Reward and Free Lucky Spin are ready to claim in Car Parking Master.",
                        "rewards",
                    )
                    profile.loginClaimedDay != today || profile.spinDay != today -> Triple(
                        "Daily Reward & Spin Ready!",
                        "Claim today's bonus coins and take your free Lucky Spin in Car Parking Master.",
                        "rewards",
                    )
                    else -> Triple(
                        "Ready for an Inch Perfect Park?",
                        "Level $level in $district awaits. Aim for 90%+ precision!",
                        "play",
                    )
                }
                NotificationHelper.showNotification(
                    ctx = applicationContext,
                    notificationId = NotificationHelper.ID_DAILY,
                    channelId = channelId,
                    title = title,
                    body = body,
                    source = "local",
                    type = TYPE_DAILY,
                    targetTab = tab,
                )
                LocalNotifications.scheduleDailyOnly(applicationContext)
            }

            TYPE_COMEBACK -> {
                NotificationHelper.showNotification(
                    ctx = applicationContext,
                    notificationId = NotificationHelper.ID_COMEBACK,
                    channelId = channelId,
                    title = "Your Garage Misses You!",
                    body = "Jump back into Car Parking Master — Level $level in $district is waiting for a 3-star run!",
                    source = "local",
                    type = TYPE_COMEBACK,
                    targetTab = "play",
                )
            }
        }
        return Result.success()
    }

    companion object {
        const val KEY_TYPE = "reminder_type"
        const val TYPE_DAILY = "daily_reward"
        const val TYPE_COMEBACK = "comeback"
    }
}
