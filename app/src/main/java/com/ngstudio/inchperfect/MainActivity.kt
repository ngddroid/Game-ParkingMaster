package com.ngstudio.carparkingmaster

import android.Manifest
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ngstudio.carparkingmaster.audio.Audio
import com.ngstudio.carparkingmaster.core.GameRepo
import com.ngstudio.carparkingmaster.core.UiThemes
import com.ngstudio.carparkingmaster.game.input.ActiveInput
import com.ngstudio.carparkingmaster.game.input.Scheme
import com.ngstudio.carparkingmaster.notifications.LocalNotifications
import com.ngstudio.carparkingmaster.notifications.NotificationHelper
import com.ngstudio.carparkingmaster.notifications.PushNotifications
import com.ngstudio.carparkingmaster.telemetry.Analytics
import com.ngstudio.carparkingmaster.ui.AppNav
import com.ngstudio.carparkingmaster.ui.NotificationDeepLink
import com.ngstudio.carparkingmaster.ui.components.ChunkyButton
import com.ngstudio.carparkingmaster.ui.components.GlassPanel
import com.ngstudio.carparkingmaster.ui.components.Ic
import com.ngstudio.carparkingmaster.ui.components.Icon
import com.ngstudio.carparkingmaster.ui.theme.InchPerfectTheme
import com.ngstudio.carparkingmaster.ui.theme.Palette
import com.ngstudio.carparkingmaster.ui.theme.Type
import com.ngstudio.carparkingmaster.update.InAppUpdateController
import com.ngstudio.carparkingmaster.update.UpdateUiState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), SensorEventListener {
    private var sensors: SensorManager? = null
    private var tiltListening = false
    private var tiltRaw = false          // true when falling back to the raw accelerometer (needs more smoothing)
    private var tiltLastNs = 0L
    private var tiltSmoothed = 0f
    private lateinit var updateController: InAppUpdateController
    private lateinit var notifPermissionLauncher: ActivityResultLauncher<String>
    private var openSystemSettingsOnDeny = false
    private val deepLink = MutableStateFlow<NotificationDeepLink?>(null)

    /** Landscape game layouts: cap very large system font sizes so text never overflows. */
    override fun attachBaseContext(newBase: android.content.Context) {
        val cfg = android.content.res.Configuration(newBase.resources.configuration)
        if (cfg.fontScale > 1.15f) cfg.fontScale = 1.15f
        super.attachBaseContext(newBase.createConfigurationContext(cfg))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        immersive()
        sensors = getSystemService(SENSOR_SERVICE) as SensorManager
        // The tilt sensor runs while the activity is resumed and Tilt to Steer is the chosen scheme.
        // Following the setting (not just onResume) means picking Tilt in Settings works straight away.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    GameRepo.settings.map { it.scheme == Scheme.TILT }.distinctUntilChanged().collect { setTiltListening(it) }
                } finally {
                    setTiltListening(false)
                }
            }
        }

        updateController = InAppUpdateController(this)
        notifPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Analytics.logNotificationPermission(granted)
            if (granted) {
                GameRepo.updateSettings { it.copy(notificationsEnabled = true) }
                PushNotifications.syncSubscription(true)
                LocalNotifications.scheduleAll(this)
            } else if (openSystemSettingsOnDeny && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                openAppNotificationSettings()
            }
            openSystemSettingsOnDeny = false
        }

        // Debug builds only: `adb shell am start -n <pkg>/.MainActivity --ez debug_unlock_all true` unlocks everything (store screenshots).
        if (com.ngstudio.carparkingmaster.BuildConfig.DEBUG_TOOLS && intent?.getBooleanExtra("debug_unlock_all", false) == true) {
            GameRepo.debugUnlockAll()
        }
        handleNotificationIntent(intent)
        updateController.checkForUpdates(manual = false)

        setContent {
            val profile by GameRepo.profile.collectAsState()
            val updateState by updateController.state.collectAsState()
            val pendingDeepLink by deepLink.collectAsState()

            InchPerfectTheme(UiThemes.of(profile.uiTheme)) {
                Box(Modifier.fillMaxSize()) {
                    AppNav(
                        deepLink = pendingDeepLink,
                        onConsumeDeepLink = { deepLink.value = null },
                        onRequestNotificationPermission = { openIfDenied ->
                            requestNotificationPermission(openIfDenied)
                        },
                        updateState = updateState,
                        onCheckForUpdates = { updateController.checkForUpdates(manual = true) },
                        onCompleteUpdate = { updateController.completeFlexibleUpdate() },
                        onClearUpdateStatus = { updateController.clearStatusMessage() },
                    )
                    AnimatedVisibility(
                        visible = updateState is UpdateUiState.Downloaded,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) {
                        GlassPanel(Modifier.widthIn(max = 500.dp), glow = Palette.Lime, padding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Ic.DOWNLOAD, Palette.Lime, 26.dp)
                                Column(Modifier.weight(1f)) {
                                    Text("UPDATE READY", style = Type.Section.copy(color = Palette.Lime, fontSize = 14.sp))
                                    Text("Restart Car Parking Master to finish installing the new version.", style = Type.Small.copy(color = Palette.TextDim))
                                }
                                ChunkyButton("LATER", Modifier.width(90.dp), color = Color(0xFF4A5378), height = 40.dp, style = Type.Button.copy(fontSize = 13.sp)) {
                                    updateController.dismissBanner()
                                }
                                ChunkyButton("RESTART", Modifier.width(120.dp), color = Palette.Lime, textColor = Palette.Midnight, height = 40.dp, style = Type.Button.copy(fontSize = 13.sp)) {
                                    updateController.completeFlexibleUpdate()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        intent ?: return
        val source = intent.getStringExtra(NotificationHelper.EXTRA_NOTIF_SOURCE)
        val type = intent.getStringExtra(NotificationHelper.EXTRA_NOTIF_TYPE)
        val tab = intent.getStringExtra(NotificationHelper.EXTRA_TARGET_TAB)
        val level = intent.getIntExtra(NotificationHelper.EXTRA_TARGET_LEVEL, -1).takeIf { it > 0 }
        if (source != null || tab != null || level != null) {
            Analytics.logNotificationOpened(source ?: "unknown", type ?: "general")
            deepLink.value = NotificationDeepLink(tab = tab, level = level)
            intent.removeExtra(NotificationHelper.EXTRA_NOTIF_SOURCE)
            intent.removeExtra(NotificationHelper.EXTRA_NOTIF_TYPE)
            intent.removeExtra(NotificationHelper.EXTRA_TARGET_TAB)
            intent.removeExtra(NotificationHelper.EXTRA_TARGET_LEVEL)
        }
    }

    private fun requestNotificationPermission(openIfDenied: Boolean) {
        GameRepo.markNotificationPromptShown()
        if (NotificationHelper.hasPermission(this)) {
            GameRepo.updateSettings { it.copy(notificationsEnabled = true) }
            PushNotifications.syncSubscription(true)
            LocalNotifications.scheduleAll(this)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            openSystemSettingsOnDeny = openIfDenied
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!NotificationManagerCompat.from(this).areNotificationsEnabled() && openIfDenied) {
            openAppNotificationSettings()
        }
    }

    private fun openAppNotificationSettings() {
        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(i) }
    }

    private fun immersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    override fun onStart() {
        super.onStart()
        LocalNotifications.cancelAll(this)
    }

    override fun onResume() {
        super.onResume()
        Audio.resumeMusic()
        updateController.onResume()
    }

    override fun onPause() {
        super.onPause()
        Audio.pauseMusic()
    }

    override fun onStop() {
        super.onStop()
        LocalNotifications.scheduleAll(this)
    }

    override fun onDestroy() {
        updateController.destroy()
        super.onDestroy()
    }

    private fun setTiltListening(on: Boolean) {
        val sm = sensors ?: return
        if (on == tiltListening) return
        if (on) {
            // The gravity sensor already filters out shakes and bumps; plain accelerometers need more smoothing.
            val gravity = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            val sensor = gravity ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            tiltRaw = gravity == null
            tiltLastNs = 0L
            tiltSmoothed = 0f
            tiltListening = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        } else {
            sm.unregisterListener(this)
            tiltListening = false
            ActiveInput.roll = 0f
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        // Landscape: tilt the phone like a steering wheel. The roll angle is measured against the gravity
        // vector's full length, so it stays correct however far the phone is tipped towards the player.
        val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
        var roll = Math.toDegrees(Math.atan2(y.toDouble(), Math.sqrt((x * x + z * z).toDouble()))).toFloat()
        @Suppress("DEPRECATION")
        val rot = windowManager.defaultDisplay.rotation
        if (rot == Surface.ROTATION_270) roll = -roll
        // Low-pass filter with a fixed time constant, so smoothing is the same at any sensor rate.
        val dt = if (tiltLastNs == 0L) 0f else ((e.timestamp - tiltLastNs) / 1e9f).coerceIn(0f, 0.1f)
        tiltLastNs = e.timestamp
        val tau = if (tiltRaw) 0.09f else 0.04f
        tiltSmoothed = if (dt == 0f) roll else tiltSmoothed + (roll - tiltSmoothed) * (dt / (tau + dt))
        ActiveInput.roll = tiltSmoothed
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val st = ActiveInput.state
        val ctl = ActiveInput.controls
        if (st != null && ctl != null) {
            val down = event.action == KeyEvent.ACTION_DOWN
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> { ctl.keySteer = if (down) -1 else 0; return true }
                    KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> { ctl.keySteer = if (down) 1 else 0; return true }
                    KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> { if (down) st.gear = 1; st.gasHeld = down; st.gasAmount = 1.0; st.touched = true; return true }
                    KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) st.gear = -1; st.gasHeld = down; st.gasAmount = 0.8; st.touched = true; return true }
                    KeyEvent.KEYCODE_SPACE -> { st.brakeHeld = down; return true }
                    KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_E -> { if (down) st.gear = -st.gear; return true }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
