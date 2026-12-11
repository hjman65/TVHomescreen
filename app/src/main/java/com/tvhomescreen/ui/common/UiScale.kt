package com.tvhomescreen.ui.common

import android.content.Context
import android.content.res.Configuration
import kotlin.math.roundToInt

/** Everything is drawn a little smaller than Android TV's standard size. */
private const val UiScale = 0.9f

/**
 * A configuration with a slightly lower density. Setting it on the activity itself (rather than in
 * Compose) makes dialogs, menus and text boxes follow too, because they take theirs from it.
 */
fun scaledConfiguration(base: Context): Configuration {
    val tv = base.resources.configuration
    return Configuration().apply {
        fontScale = 0f // keep the TV's own text size setting
        densityDpi = (tv.densityDpi * UiScale).toInt()
        // The same screen measured in smaller units. Full-screen dialogs size themselves from these.
        val grow = tv.densityDpi.toFloat() / densityDpi
        screenWidthDp = (tv.screenWidthDp * grow).roundToInt()
        screenHeightDp = (tv.screenHeightDp * grow).roundToInt()
        smallestScreenWidthDp = (tv.smallestScreenWidthDp * grow).roundToInt()
    }
}
