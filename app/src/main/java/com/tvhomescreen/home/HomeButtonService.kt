package com.tvhomescreen.home

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import com.tvhomescreen.MainActivity

/**
 * Opens this launcher with the Home button on TVs whose own launcher always wins (it declares a
 * higher priority, so choosing another home app has no effect). The user turns it on in the TV's
 * accessibility settings.
 *
 * It only looks at the Home key, and at window changes of the TV's own launcher. It can't read
 * what is on the screen (canRetrieveWindowContent is off).
 *
 * It runs in a process of its own (see the manifest), so nothing here can share state with the
 * launcher itself.
 */
class HomeButtonService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var stockHome: ComponentName? = null
    private var holding = false
    private var handlingPress = false

    // Holding Home still shows the recent apps, since the system no longer sees the key.
    private val onHold = Runnable {
        holding = true
        performGlobalAction(GLOBAL_ACTION_RECENTS)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        watchStockHome()
        // Right after a restart the TV's launcher is already up, so there is no window change to catch.
        if (stockHome != null && SystemClock.elapsedRealtime() < JUST_BOOTED_MS) openLauncher()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                watchStockHome()
                // Already the real home app: the system does the right thing by itself.
                handlingPress = stockHome != null
                holding = false
                handler.removeCallbacks(onHold)
                if (handlingPress) handler.postDelayed(onHold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(onHold)
                val ours = handlingPress
                handlingPress = false
                if (ours && !holding && !event.isCanceled) openLauncher()
                return ours
            }
        }
        return handlingPress
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (isStockHome(stockHome?.packageName, stockHome?.className, event.packageName, event.className)) openLauncher()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(onHold)
        super.onDestroy()
    }

    /** Finds the home app Android would open instead of this one, and listens to that app only. */
    private fun watchStockHome() {
        val info = packageManager.resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        val found = info?.takeIf { it.packageName != packageName }
            ?.let { ComponentName(it.packageName, it.targetActivity ?: it.name) }
        if (found == stockHome) return
        stockHome = found
        serviceInfo = serviceInfo?.apply {
            packageNames = arrayOf(found?.packageName ?: packageName)
        }
    }

    private fun openLauncher() {
        // ACTION_MAIN also tells a launcher that is already in front to jump back to the top.
        runCatching {
            startActivity(
                Intent(Intent.ACTION_MAIN).setClass(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        }
    }

    companion object {
        private const val JUST_BOOTED_MS = 2 * 60_000L

        private fun homeIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

        /**
         * Is this window the home screen of the TV's launcher? Other screens of the same app don't
         * count (Google TV's launcher also draws the quick settings panel), and neither does the
         * "which home app?" question, which belongs to the package "android".
         */
        internal fun isStockHome(homePkg: String?, homeClass: String?, pkg: CharSequence?, cls: CharSequence?): Boolean =
            homePkg != null && homeClass != null && homePkg != "android" &&
                homePkg == pkg?.toString() && homeClass == cls?.toString()

        internal fun listsService(enabled: String?, pkg: String, cls: String): Boolean =
            enabled.orEmpty().split(':').any {
                val name = it.substringAfter('/', "")
                it.substringBefore('/') == pkg && (name == cls || pkg + name == cls)
            }

        /** Has the user turned the service on in the TV's accessibility settings? */
        fun isEnabled(context: Context): Boolean = listsService(
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            context.packageName,
            HomeButtonService::class.java.name,
        )
    }
}
