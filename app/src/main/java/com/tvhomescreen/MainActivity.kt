package com.tvhomescreen

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.jellyfin.MediaLauncher
import com.tvhomescreen.ui.apps.AllAppsScreen
import com.tvhomescreen.ui.home.AppAction
import com.tvhomescreen.ui.home.AppMenuDialog
import com.tvhomescreen.ui.home.HomeActions
import com.tvhomescreen.ui.home.HomeScreen
import com.tvhomescreen.ui.home.MediaMenuDialog
import com.tvhomescreen.ui.settings.SettingsPanel
import com.tvhomescreen.ui.theme.Background
import com.tvhomescreen.ui.theme.LauncherTheme
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: LauncherViewModel by viewModels()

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
        if (intent.action == Intent.ACTION_MAIN) vm.onHomePressed()
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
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

    val actions = remember(settings) {
        object : HomeActions {
            override fun launchApp(app: AppInfo) = launch(app)
            override fun showAppMenu(app: AppInfo) { menuApp = app }
            override fun openMedia(item: MediaItem, play: Boolean) = MediaLauncher.open(context, settings.jellyfin, item, play)
            override fun showMediaMenu(item: MediaItem) { menuMedia = item }
            override fun activateEntity(entity: HaEntity) = vm.activateEntity(entity)
            override fun moveFavorite(pkg: String, delta: Int) = vm.moveFavorite(pkg, delta)
            override fun openSettings() { showSettings = true }
            override fun openAllApps(pickFavorites: Boolean) { screen = Screen.AllApps(pickFavorites) }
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
            onClose = { showSettings = false },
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
            onPlay = { menuMedia = null; MediaLauncher.open(context, settings.jellyfin, item, play = true) },
            onDetails = { menuMedia = null; MediaLauncher.open(context, settings.jellyfin, item, play = false) },
            onDismiss = { menuMedia = null },
        )
    }
}

private fun startSafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Not available on this TV", Toast.LENGTH_SHORT).show()
    }
}
