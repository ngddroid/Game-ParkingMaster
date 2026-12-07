package com.ngstudio.carparkingmaster.telemetry

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.ngstudio.carparkingmaster.BuildConfig
import com.ngstudio.carparkingmaster.core.Profile
import com.ngstudio.carparkingmaster.core.Settings

/**
 * Thin, test-safe wrapper around Firebase Crashlytics.
 * All methods are no-ops when Firebase is not initialized (e.g. JVM unit tests).
 */
object CrashReporter {
    private const val TAG = "CrashReporter"
    private var crashlytics: FirebaseCrashlytics? = null

    fun init(ctx: Context) {
        runCatching {
            if (FirebaseApp.getApps(ctx).isEmpty()) FirebaseApp.initializeApp(ctx)
            FirebaseCrashlytics.getInstance().apply {
                isCrashlyticsCollectionEnabled = true
                setCustomKey("build_type", if (BuildConfig.DEBUG) "debug" else "release")
                setCustomKey("version_name", BuildConfig.VERSION_NAME)
                setCustomKey("version_code", BuildConfig.VERSION_CODE)
                crashlytics = this
            }
        }.onFailure { err ->
            Log.w(TAG, "Crashlytics init skipped: ${err.message}")
        }
    }

    fun setScreen(screen: String) {
        val c = crashlytics ?: return
        runCatching {
            c.setCustomKey("current_screen", screen.take(64))
            c.log("screen:$screen")
        }
    }

    fun setLevel(level: Int, district: String) {
        val c = crashlytics ?: return
        runCatching {
            c.setCustomKey("current_level", level)
            c.setCustomKey("current_district", district.take(64))
            c.log("level_start:$level ($district)")
        }
    }

    fun syncState(profile: Profile, settings: Settings, cleared: Int, totalStars: Int) {
        val c = crashlytics ?: return
        runCatching {
            c.setCustomKey("selected_car", profile.selectedCar)
            c.setCustomKey("ui_theme", profile.uiTheme)
            c.setCustomKey("world_skin", profile.skin)
            c.setCustomKey("cleared_levels", cleared)
            c.setCustomKey("total_stars", totalStars)
            c.setCustomKey("control_scheme", settings.scheme.id)
            c.setCustomKey("quality", settings.quality)
            c.setCustomKey("target_fps", settings.fps)
        }
    }

    fun log(message: String) {
        val c = crashlytics ?: return
        runCatching { c.log(message) }
    }

    fun recordNonFatal(tag: String, err: Throwable) {
        val c = crashlytics
        if (c == null) {
            runCatching { Log.w(tag, err.message, err) }
            return
        }
        runCatching {
            c.log("$tag: ${err.message}")
            c.recordException(err)
        }
    }
}
