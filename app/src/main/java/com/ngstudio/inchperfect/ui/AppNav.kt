package com.ngstudio.carparkingmaster.ui

import android.os.Build
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ngstudio.carparkingmaster.audio.Audio
import com.ngstudio.carparkingmaster.audio.Track
import com.ngstudio.carparkingmaster.core.GameRepo
import com.ngstudio.carparkingmaster.notifications.NotificationHelper
import com.ngstudio.carparkingmaster.telemetry.Analytics
import com.ngstudio.carparkingmaster.ui.components.ChunkyButton
import com.ngstudio.carparkingmaster.ui.components.GameDialog
import com.ngstudio.carparkingmaster.ui.components.Ic
import com.ngstudio.carparkingmaster.ui.components.Icon
import com.ngstudio.carparkingmaster.ui.game.GameScreen
import com.ngstudio.carparkingmaster.ui.home.MainScreen
import com.ngstudio.carparkingmaster.ui.legal.LegalScreen
import com.ngstudio.carparkingmaster.ui.onboarding.OnboardingScreen
import com.ngstudio.carparkingmaster.ui.settings.SettingsScreen
import com.ngstudio.carparkingmaster.ui.splash.SplashScreen
import com.ngstudio.carparkingmaster.ui.theme.LocalAccent
import com.ngstudio.carparkingmaster.ui.theme.Palette
import com.ngstudio.carparkingmaster.ui.theme.Type
import com.ngstudio.carparkingmaster.update.UpdateUiState

data class NotificationDeepLink(val tab: String? = null, val level: Int? = null)

@Composable
fun AppNav(
    deepLink: NotificationDeepLink? = null,
    onConsumeDeepLink: () -> Unit = {},
    onRequestNotificationPermission: (openIfDenied: Boolean) -> Unit = {},
    updateState: UpdateUiState = UpdateUiState.Idle,
    onCheckForUpdates: () -> Unit = {},
    onCompleteUpdate: () -> Unit = {},
    onClearUpdateStatus: () -> Unit = {},
) {
    val nav = rememberNavController()
    val ctx = LocalContext.current
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    var showNotifPrompt by remember { mutableStateOf(false) }

    LaunchedEffect(currentRoute) {
        when {
            currentRoute == "splash" -> Analytics.logScreen("splash")
            currentRoute == "onboarding" -> Analytics.logScreen("onboarding")
            currentRoute == "settings" -> Analytics.logScreen("settings")
            currentRoute?.startsWith("game") == true -> Analytics.logScreen("game")
            currentRoute?.startsWith("legal") == true -> {
                val doc = backStack?.arguments?.getString("doc") ?: "terms"
                Analytics.logScreen("legal_$doc")
            }
            currentRoute?.startsWith("main") == true -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !NotificationHelper.hasPermission(ctx) &&
                    !GameRepo.isNotificationPromptShown() &&
                    GameRepo.settings.value.notificationsEnabled
                ) {
                    showNotifPrompt = true
                }
            }
        }
    }

    LaunchedEffect(deepLink, currentRoute) {
        val link = deepLink ?: return@LaunchedEffect
        if (currentRoute == "splash" || currentRoute == "onboarding" || currentRoute == null) return@LaunchedEffect
        val lvl = link.level
        if (lvl != null && GameRepo.isUnlocked(lvl)) {
            nav.navigate("game/$lvl")
        } else if (!link.tab.isNullOrBlank()) {
            nav.navigate("main/${link.tab}") {
                popUpTo("main/{tab}") { inclusive = true }
            }
        }
        onConsumeDeepLink()
    }

    NavHost(
        nav, startDestination = "splash",
        enterTransition = { fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.98f) },
        exitTransition = { fadeOut(tween(200)) },
        popEnterTransition = { fadeIn(tween(260)) },
        popExitTransition = { fadeOut(tween(200)) },
    ) {
        composable("splash") {
            SplashScreen {
                val next = if (GameRepo.profile.value.onboardingDone) "main/play" else "onboarding"
                nav.navigate(next) { popUpTo("splash") { inclusive = true } }
            }
        }
        composable("onboarding") {
            OnboardingScreen {
                GameRepo.update { it.copy(onboardingDone = true) }
                Analytics.logOnboardingComplete(GameRepo.settings.value.scheme.id)
                nav.navigate("main/play") { popUpTo("onboarding") { inclusive = true } }
            }
        }
        composable("main/{tab}", arguments = listOf(navArgument("tab") { type = NavType.StringType })) { e ->
            Audio.playMusic(Track.MENU)
            MainScreen(
                initialTab = e.arguments?.getString("tab") ?: "play",
                onPlay = { n -> nav.navigate("game/$n") },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("game/{level}", arguments = listOf(navArgument("level") { type = NavType.IntType })) { e ->
            val n = e.arguments?.getInt("level") ?: 1
            GameScreen(
                levelNumber = n,
                onExit = { nav.popBackStack("main/{tab}", inclusive = false) },
                onNext = { next -> nav.navigate("game/$next") { popUpTo("game/{level}") { inclusive = true } } },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("settings") {
            SettingsScreen(
                onBack = { onClearUpdateStatus(); nav.popBackStack() },
                onLegal = { doc -> nav.navigate("legal/$doc") },
                onRequestNotificationPermission = onRequestNotificationPermission,
                updateState = updateState,
                onCheckForUpdates = onCheckForUpdates,
                onCompleteUpdate = onCompleteUpdate,
            )
        }
        composable("legal/{doc}", arguments = listOf(navArgument("doc") { type = NavType.StringType })) { e ->
            LegalScreen(e.arguments?.getString("doc") ?: "terms") { nav.popBackStack() }
        }
    }

    if (showNotifPrompt) {
        GameDialog(onDismiss = {
            GameRepo.markNotificationPromptShown()
            showNotifPrompt = false
        }, glow = LocalAccent.current.primary) {
            Column(Modifier.width(400.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Ic.BELL, LocalAccent.current.primary, 38.dp)
                Spacer(Modifier.height(8.dp))
                Text("STAY IN THE LOOP?", style = Type.Title.copy(color = Palette.Text))
                Spacer(Modifier.height(6.dp))
                Text(
                    "Enable notifications for daily coin rewards, free Lucky Spin reminders, and special events.",
                    style = Type.Body.copy(color = Palette.TextDim),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChunkyButton("NOT NOW", Modifier.weight(1f), color = Color(0xFF4A5378), height = 46.dp) {
                        GameRepo.markNotificationPromptShown()
                        GameRepo.updateSettings { it.copy(notificationsEnabled = false) }
                        Analytics.logNotificationSettingChanged(false)
                        showNotifPrompt = false
                    }
                    ChunkyButton("ALLOW", Modifier.weight(1f), color = Palette.Lime, textColor = Palette.Midnight, height = 46.dp) {
                        showNotifPrompt = false
                        onRequestNotificationPermission(false)
                    }
                }
            }
        }
    }
}
