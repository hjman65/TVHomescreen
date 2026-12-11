package com.tvhomescreen.ambient

import android.content.Context
import android.service.dreams.DreamService
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.tvhomescreen.LauncherApp
import com.tvhomescreen.ui.common.scaledConfiguration
import com.tvhomescreen.ui.theme.LauncherTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The launcher's screensaver offered to Android as a screen saver ("daydream").
 * Pick it under the TV's Settings → System → Screen saver (where the TV allows third-party ones).
 */
class AmbientDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private val content = mutableStateOf<AmbientContent?>(null)
    private var refresh: Job? = null

    override fun attachBaseContext(base: Context) =
        super.attachBaseContext(base.createConfigurationContext(scaledConfiguration(base)))

    override fun onCreate() {
        super.onCreate()
        savedState.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false // any button wakes the TV
        isFullscreen = true
        isScreenBright = true
        window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        setContentView(
            ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@AmbientDream)
                setViewTreeSavedStateRegistryOwner(this@AmbientDream)
                setContent {
                    val c = content.value
                    if (c == null) {
                        Box(Modifier.fillMaxSize().background(Color.Black))
                    } else {
                        LauncherTheme(c.settings.accent) { AmbientScreen(c.settings, c.weather, c.backdrops) }
                    }
                }
            }
        )
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        refresh = lifecycleScope.launch {
            val app = application as LauncherApp
            while (true) {
                content.value = AmbientLoader.load(app)
                delay(15 * 60_000L)
            }
        }
    }

    override fun onDreamingStopped() {
        refresh?.cancel()
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        super.onDetachedFromWindow()
    }
}
