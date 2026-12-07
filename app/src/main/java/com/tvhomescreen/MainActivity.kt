package com.tvhomescreen

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvhomescreen.ambient.AmbientScreen
import com.tvhomescreen.ambient.ambientBackdrops
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.jellyfin.MediaLauncher
import com.tvhomescreen.ui.apps.AllAppsScreen
import com.tvhomescreen.ui.home.AppAction
import com.tvhomescreen.ui.home.AppMenuDialog
import com.tvhomescreen.ui.home.Avatar
import com.tvhomescreen.ui.home.ProfileMenuDialog
import com.tvhomescreen.ui.home.ProfilePicker
import com.tvhomescreen.ui.home.avatarOf
import com.tvhomescreen.ui.common.promptText
import com.tvhomescreen.ui.home.EntityControlDialog
import com.tvhomescreen.ui.home.ForecastDialog
import com.tvhomescreen.ui.home.HomeActions
import com.tvhomescreen.ui.home.HomeScreen
import com.tvhomescreen.ui.home.MediaMenuDialog
import com.tvhomescreen.ui.settings.SettingsPanel
import com.tvhomescreen.ui.theme.Background
import com.tvhomescreen.ui.theme.LauncherTheme
import com.tvhomescreen.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: LauncherViewModel by viewModels()

    // The TV going to sleep; "Who's watching?" shows when it wakes.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = vm.onScreenOff()
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            vm.reloadApps(intent.data?.schemeSpecificPart)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ContextCompat.registerReceiver(this, packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(this, screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { vm.pollWhileVisible() }
        }

        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val current = settings
            if (current == null) {
                Box(Modifier.fillMaxSize().background(Background))
            } else {
                LauncherTheme(current.accent) { LauncherRoot(vm, current) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home while we're already in front: jump back to the top.
        if (intent.action == Intent.ACTION_MAIN) { vm.stopAmbient(); vm.onHomePressed() }
    }

    override fun onResume() {
        super.onResume()
        vm.onLauncherResumed()
    }

    override fun onPause() {
        vm.onLauncherPaused()
        vm.stopAmbient()
        super.onPause()
    }

    // The key that woke the screensaver; its release is swallowed too.
    private var wakeKey = -1

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        if (volume) return super.dispatchKeyEvent(event)
        vm.noteActivity()
        if (vm.ambient.value) {
            // Any button only wakes the home screen; it does not also act on it.
            if (event.action == KeyEvent.ACTION_DOWN) { wakeKey = event.keyCode; vm.stopAmbient() }
            return true
        }
        if (event.keyCode == wakeKey) {
            if (event.action == KeyEvent.ACTION_UP) wakeKey = -1
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        unregisterReceiver(screenReceiver)
        super.onDestroy()
    }
}

private sealed interface Screen {
    data object Home : Screen
    data class AllApps(val pickFavorites: Boolean) : Screen
}

@Composable
private fun LauncherRoot(vm: LauncherViewModel, settings: LauncherSettings) {
    val context = LocalContext.current
    val data by vm.data.collectAsStateWithLifecycle()

    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var showSettings by remember { mutableStateOf(false) }
    var menuApp by remember { mutableStateOf<AppInfo?>(null) }
    var menuMedia by remember { mutableStateOf<MediaItem?>(null) }
    var movingPackage by remember { mutableStateOf<String?>(null) }
    var showForecast by remember { mutableStateOf(false) }
    var controlling by remember { mutableStateOf<String?>(null) }
    var settingsAtJellyfin by remember { mutableStateOf(false) }
    var managedProfile by remember { mutableStateOf<String?>(null) }
    val picking by vm.profilePicker.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val avatar = settings.activeProfile?.takeIf { settings.profiles.size > 1 }?.let { settings.avatarOf(it) }

    fun addProfile() {
        promptText(context, "Name for the new profile", name = true) { name ->
            if (name.isNotBlank()) scope.launch {
                vm.addProfile(name)
                // Next step for a new profile: its own Jellyfin sign-in.
                settingsAtJellyfin = true
                showSettings = true
            }
        }
    }
    val ambient by vm.ambient.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val hasUpdate = update is UpdateState.Available

    // Back on the home screen scrolls to the top instead of leaving the launcher.
    val backToTop = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val resetEvents = remember { merge(vm.homePressed, backToTop) }

    fun launch(app: AppInfo) {
        try {
            context.startActivity(app.launchIntent())
        } catch (e: Exception) {
            Toast.makeText(context, "Couldn't open ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    val actions = remember(settings, hasUpdate, avatar) {
        object : HomeActions {
            override fun launchApp(app: AppInfo) = launch(app)
            override fun showAppMenu(app: AppInfo) { menuApp = app }
            override fun openMedia(item: MediaItem, play: Boolean) {
                if (play) vm.onPlaybackRequested()
                MediaLauncher.open(context, settings.jellyfin, item, play)
            }
            override fun showMediaMenu(item: MediaItem) { menuMedia = item }
            override fun activateEntity(entity: HaEntity) = vm.activateEntity(entity)
            override fun moveFavorite(pkg: String, delta: Int) = vm.moveFavorite(pkg, delta)
            override fun openSettings() { showSettings = true }
            override fun openAllApps(pickFavorites: Boolean) { screen = Screen.AllApps(pickFavorites) }
            override fun controlEntity(entity: HaEntity) { controlling = entity.entityId }
            override fun openForecast() { showForecast = true }
            override val updateAvailable: Boolean get() = hasUpdate
            override val profileAvatar: Avatar? get() = avatar
            override fun openProfiles() = vm.showProfilePicker()
        }
    }

    when (val s = screen) {
        Screen.Home -> HomeScreen(
            settings = settings,
            data = data,
            repo = vm.appRepository,
            movingPackage = movingPackage,
            onMovingDone = { movingPackage = null },
            resetEvents = resetEvents,
            actions = actions,
        )
        is Screen.AllApps -> AllAppsScreen(
            settings = settings,
            apps = data.apps,
            repo = vm.appRepository,
            pickFavorites = s.pickFavorites,
            onLaunch = ::launch,
            onToggleFavorite = { vm.toggleFavorite(it.packageName) },
            onLongClick = { menuApp = it },
        )
    }

    BackHandler {
        when {
            movingPackage != null -> movingPackage = null
            screen != Screen.Home -> screen = Screen.Home
            else -> backToTop.tryEmit(Unit)
        }
    }

    if (showSettings) {
        SettingsPanel(
            vm = vm,
            settings = settings,
            data = data,
            onClose = { showSettings = false; settingsAtJellyfin = false },
            openJellyfin = settingsAtJellyfin,
            onSwitchProfile = { showSettings = false; vm.showProfilePicker() },
            onAddProfile = { showSettings = false; addProfile() },
            onManageProfile = { managedProfile = it },
            onPickFavorites = {
                showSettings = false
                screen = Screen.AllApps(pickFavorites = true)
            },
        )
    }

    menuApp?.let { app ->
        AppMenuDialog(
            app = app,
            isFavorite = app.packageName in settings.favorites,
            isHidden = app.packageName in settings.hidden,
            onDismiss = { menuApp = null },
            onAction = { action ->
                menuApp = null
                when (action) {
                    AppAction.OPEN -> launch(app)
                    AppAction.TOGGLE_FAVORITE -> vm.toggleFavorite(app.packageName)
                    AppAction.MOVE -> {
                        screen = Screen.Home
                        movingPackage = app.packageName
                    }
                    AppAction.TOGGLE_HIDDEN -> vm.setHidden(app.packageName, app.packageName !in settings.hidden)
                    AppAction.INFO -> startSafely(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)))
                    AppAction.UNINSTALL -> startSafely(context, Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)))
                }
            },
        )
    }

    menuMedia?.let { item ->
        MediaMenuDialog(
            item = item,
            playerName = settings.jellyfin.player.title,
            onPlay = { menuMedia = null; vm.onPlaybackRequested(); MediaLauncher.open(context, settings.jellyfin, item, play = true) },
            onDetails = { menuMedia = null; MediaLauncher.open(context, settings.jellyfin, item, play = false) },
            onDismiss = { menuMedia = null },
        )
    }

    if (showForecast) {
        ForecastDialog(
            weather = data.weather,
            place = data.weather?.place ?: settings.weather.placeName,
            load = vm::loadForecast,
            onDismiss = { showForecast = false },
        )
    }

    controlling?.let { id ->
        val entity = data.haStates[id]
        if (entity == null) controlling = null
        else EntityControlDialog(
            entity = entity,
            onBrightness = { vm.setBrightness(id, it) },
            onTemperature = { vm.setTemperature(id, it) },
            onMode = { vm.setHvacMode(id, it) },
            onDismiss = { controlling = null },
        )
    }

    if (picking) {
        ProfilePicker(
            settings = settings,
            onPick = { vm.switchProfile(it); screen = Screen.Home; backToTop.tryEmit(Unit) },
            onAdd = { vm.dismissProfilePicker(); addProfile() },
            onManage = { managedProfile = it.id },
            onDismiss = { vm.dismissProfilePicker() },
        )
    }

    managedProfile?.let { id ->
        val p = settings.profiles.firstOrNull { it.id == id }
        if (p == null) managedProfile = null
        else ProfileMenuDialog(
            profile = p,
            isActive = id == settings.activeProfileId,
            onRename = { promptText(context, "Rename profile", p.name, name = true) { vm.renameProfile(id, it) } },
            onColor = { vm.setProfileColor(id, it) },
            onRemove = { managedProfile = null; vm.removeProfile(id) },
            onDismiss = { managedProfile = null },
        )
    }

    // Screensaver: after a while with no button presses on the plain home screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val canIdle by rememberUpdatedState(
        screen == Screen.Home && !showSettings && !showForecast && menuApp == null && menuMedia == null &&
            movingPackage == null && controlling == null && !picking && managedProfile == null,
    )
    LaunchedEffect(settings.ambient.idleMinutes) {
        val limit = settings.ambient.idleMinutes * 60_000L
        if (limit <= 0) return@LaunchedEffect
        while (true) {
            delay(5_000)
            val front = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (front && canIdle && !vm.ambient.value && vm.idleMillis() >= limit) vm.startAmbient()
        }
    }
    AnimatedVisibility(ambient, enter = fadeIn(tween(900)), exit = fadeOut(tween(350))) {
        val backdrops = remember(data.featured, data.continueWatching, data.recentlyAdded) { data.ambientBackdrops() }
        AmbientScreen(settings, data.weather, backdrops, Modifier.fillMaxSize())
    }
}

private fun startSafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Not available on this TV", Toast.LENGTH_SHORT).show()
    }
}
