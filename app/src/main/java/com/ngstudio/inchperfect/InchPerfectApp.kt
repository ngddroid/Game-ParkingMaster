package com.ngstudio.carparkingmaster

import android.app.Application
import com.ngstudio.carparkingmaster.audio.Audio
import com.ngstudio.carparkingmaster.core.GameRepo
import com.ngstudio.carparkingmaster.core.Haptics
import com.ngstudio.carparkingmaster.notifications.NotificationHelper
import com.ngstudio.carparkingmaster.notifications.PushNotifications
import com.ngstudio.carparkingmaster.telemetry.Analytics
import com.ngstudio.carparkingmaster.telemetry.CrashReporter

class InchPerfectApp : Application() {
    override fun onCreate() {
        super.onCreate()
        GameRepo.init(this)
        CrashReporter.init(this)
        Analytics.init(this)
        NotificationHelper.createChannels(this)
        PushNotifications.init(this)
        val s = GameRepo.settings.value
        CrashReporter.syncState(GameRepo.profile.value, s, GameRepo.cleared, GameRepo.totalStars)
        Analytics.syncUserProperties(GameRepo.cleared, s.scheme.id, s.notificationsEnabled)
        Haptics.init(this)
        Audio.sfxVolume = s.sfx; Audio.musicVolume = s.music; Audio.engineVolume = s.engine
        Audio.init(this)
        com.ngstudio.carparkingmaster.game.render.Textures.diskDir = java.io.File(cacheDir, "tex")
    }
}
