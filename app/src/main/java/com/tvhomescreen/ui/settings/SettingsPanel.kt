package com.tvhomescreen.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.WbSunny
import com.tvhomescreen.data.TempUnit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.tvhomescreen.BuildConfig
import com.tvhomescreen.data.AmbientConfig
import com.tvhomescreen.update.UpdateState
import com.tvhomescreen.update.Updater
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvhomescreen.HomeData
import com.tvhomescreen.LauncherViewModel
import com.tvhomescreen.QuickConnectUi
import com.tvhomescreen.data.Accent
import com.tvhomescreen.data.LabelMode
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.LayoutStyle
import com.tvhomescreen.data.MaxProfiles
import com.tvhomescreen.ui.home.PanelMargin
import com.tvhomescreen.ui.home.PanelShape
import com.tvhomescreen.ui.home.ProfileAvatar
import com.tvhomescreen.ui.home.ProfileColorPicker
import com.tvhomescreen.ui.home.ProfileIconPicker
import com.tvhomescreen.ui.home.avatarOf
import com.tvhomescreen.ui.home.panelRim
import com.tvhomescreen.data.MediaPlayer
import com.tvhomescreen.data.TileSize
import com.tvhomescreen.data.Wallpaper
import com.tvhomescreen.home.HomeButtonService
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.setup.PhoneSetupServer
import com.tvhomescreen.setup.qrCode
import com.tvhomescreen.ui.common.HintText
import com.tvhomescreen.ui.common.MenuRow
import com.tvhomescreen.ui.common.SectionLabel
import com.tvhomescreen.ui.common.Trailing
import com.tvhomescreen.ui.common.promptText
import com.tvhomescreen.ui.theme.Surface1
import com.tvhomescreen.ui.theme.TextSecondary
import com.tvhomescreen.ui.theme.color
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedContent
import com.tvhomescreen.ui.common.Motion
import com.tvhomescreen.ui.common.dialogMotion
import com.tvhomescreen.ui.common.rememberDialogMotion

private enum class Page(val title: String) {
    MAIN("Settings"),
    ADMIN("Profiles and admin"),
    EDIT_PROFILE("Profile"),
    APPEARANCE("Appearance"),
    ROWS("Home rows"),
    JELLYFIN("Jellyfin"),
    HOME_ASSISTANT("Home Assistant"),
    WEATHER("Weather"),
    SCREENSAVER("Screensaver"),
    HA_PLAY_SCENE("When a movie starts"),
    HA_HOME_SCENE("When you come back"),
    HA_ENTITIES("Choose devices"),
    PHONE_SETUP("Set up from your phone"),
    APPS("Apps"),
    ABOUT("About"),
}

private val PanelWidth = 348.dp

/**
 * Settings float over the right side of the screen, like the side menu on the left, so the home screen stays visible:
 * layout, wallpaper and accent changes preview live behind the panel.
 */
@Composable
fun SettingsPanel(
    vm: LauncherViewModel,
    settings: LauncherSettings,
    data: HomeData,
    onClose: () -> Unit,
    onPickFavorites: () -> Unit,
    openJellyfin: Boolean = false,
    onSwitchProfile: () -> Unit = {},
) {
    val motion = rememberDialogMotion(onClose)
    var stack by remember { mutableStateOf(if (openJellyfin) listOf(Page.MAIN, Page.JELLYFIN) else listOf(Page.MAIN)) }
    // The profile the EDIT_PROFILE page shows.
    var editingId by remember { mutableStateOf(settings.activeProfileId) }
    fun push(p: Page) { stack = stack + p }
    fun editProfile(id: String) { editingId = id; push(Page.EDIT_PROFILE) }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) else motion.dismiss() }

    Dialog(
        onDismissRequest = ::pop,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) { window?.setDimAmount(0f) }

        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = stack,
                contentKey = { it.size to it.last() },
                transitionSpec = {
                    with(Motion) { pushTransform(forward = targetState.size >= initialState.size) }
                },
                label = "settingsPage",
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(PanelMargin)
                    .width(PanelWidth)
                    .fillMaxHeight()
                    .dialogMotion(motion, fromScale = 1f, slideX = PanelWidth.value + PanelMargin.value * 2)
                    .clip(PanelShape)
                    .background(Surface1)
                    .panelRim(),
            ) { shown ->
                val page = shown.last()
                Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 14.dp)) {
                    Text(
                        page.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 8.dp),
                    )
                    val first = remember { FocusRequester() }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val ctx = PageContext(vm, settings, data, first, ::push, onPickFavorites, onClose, onSwitchProfile, ::editProfile)
                        when (page) {
                            Page.MAIN -> mainPage(ctx)
                            Page.ADMIN -> item { AdminPage(ctx) }
                            Page.EDIT_PROFILE -> item { EditProfilePage(ctx, editingId) }
                            Page.APPEARANCE -> appearancePage(ctx)
                            Page.ROWS -> rowsPage(ctx)
                            Page.JELLYFIN -> item { JellyfinPage(ctx) }
                            Page.HOME_ASSISTANT -> item { HomeAssistantPage(ctx) }
                            Page.WEATHER -> item { WeatherPage(ctx) }
                            Page.SCREENSAVER -> item { ScreensaverPage(ctx) }
                            Page.HA_PLAY_SCENE -> item { ScenePickerPage(ctx, play = true) }
                            Page.HA_HOME_SCENE -> item { ScenePickerPage(ctx, play = false) }
                            Page.HA_ENTITIES -> item { EntityPickerPage(ctx) }
                            Page.PHONE_SETUP -> item { PhoneSetupPage(ctx) }
                            Page.APPS -> appsPage(ctx)
                            Page.ABOUT -> item { AboutPage(ctx) }
                        }
                    }
                    LaunchedEffect(Unit) {
                        repeat(10) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(32) }
                    }
                }
            }
        }
    }
}

private class PageContext(
    val vm: LauncherViewModel,
    val settings: LauncherSettings,
    val data: HomeData,
    val first: FocusRequester,
    val push: (Page) -> Unit,
    val pickFavorites: () -> Unit,
    val close: () -> Unit,
    val switchProfile: () -> Unit,
    val editProfile: (String) -> Unit,
) {
    fun update(transform: (LauncherSettings) -> LauncherSettings) = vm.updateSettings(transform)
}

private fun Modifier.first(ctx: PageContext, isFirst: Boolean) = if (isFirst) this.focusRequester(ctx.first) else this

// ---------------- Main ----------------

private fun LazyListScope.mainPage(ctx: PageContext) {
    val s = ctx.settings
    val me = s.activeProfile
    val adminName = s.adminProfile?.name ?: "the admin"

    if (!s.canChangeSettings) {
        item { HintText("Settings are turned off for ${me?.name ?: "this profile"}. Ask $adminName to change something, or to turn them back on.") }
        if (s.profiles.size > 1) item {
            MenuRow("Switch profile", ctx.switchProfile, Modifier.first(ctx, true), icon = Icons.Default.People)
        }
        item {
            MenuRow("About", { ctx.push(Page.ABOUT) }, Modifier.first(ctx, s.profiles.size <= 1), icon = Icons.Default.Info, trailing = Trailing.Chevron)
        }
        return
    }

    if (s.profiles.size > 1) item { SectionLabel("${me?.name ?: "Your"}'s settings") }
    item {
        MenuRow(me?.name ?: "Your profile", { ctx.editProfile(s.activeProfileId) }, Modifier.first(ctx, true),
            subtitle = "Name, picture and color" + if (s.isAdmin && s.profiles.size > 1) " · admin" else "",
            icon = Icons.Default.AccountCircle, trailing = Trailing.Chevron)
    }
    if (s.profiles.size > 1) item {
        MenuRow("Switch profile", ctx.switchProfile, subtitle = "Also in the side menu", icon = Icons.Default.People)
    }
    item {
        MenuRow("Appearance", { ctx.push(Page.APPEARANCE) },
            subtitle = "${s.layout.title} · ${s.wallpaper.title} · ${s.accent.title}",
            icon = Icons.Default.Palette, trailing = Trailing.Chevron)
    }
    item {
        MenuRow("Home rows", { ctx.push(Page.ROWS) },
            subtitle = "Choose and order what appears on the home screen",
            icon = Icons.Default.ViewAgenda, trailing = Trailing.Chevron)
    }
    item {
        MenuRow("Apps", { ctx.push(Page.APPS) },
            subtitle = "Favorites and hidden apps",
            icon = Icons.Default.Apps, trailing = Trailing.Chevron)
    }
    item {
        MenuRow("Jellyfin", { ctx.push(Page.JELLYFIN) },
            subtitle = if (s.jellyfin.isSignedIn) "${s.jellyfin.userName} on ${s.jellyfin.serverName.ifBlank { s.jellyfin.serverUrl }}"
            else "Not connected",
            icon = Icons.Default.Movie, trailing = Trailing.Chevron)
    }
    item {
        val w = ctx.data.weather
        MenuRow("Weather", { ctx.push(Page.WEATHER) },
            subtitle = when {
                !s.weather.show && !s.weather.background -> "Off"
                w != null -> listOfNotNull(w.temperature?.let { "$it°" }, w.description, s.weather.placeName.takeIf { it.isNotBlank() }).joinToString(" · ")
                s.weather.hasPlace -> s.weather.placeName
                else -> "Set your town"
            },
            icon = Icons.Default.WbSunny, trailing = Trailing.Chevron)
    }
    item {
        MenuRow("Screensaver", { ctx.push(Page.SCREENSAVER) },
            subtitle = if (s.ambient.idleMinutes == 0) "Off" else "After ${s.ambient.idleMinutes} minutes idle",
            icon = Icons.Default.Bedtime, trailing = Trailing.Chevron)
    }

    item { SectionLabel("Shared by everyone") }
    if (s.isAdmin) {
        item {
            MenuRow("Profiles and admin", { ctx.push(Page.ADMIN) },
                subtitle = "${s.profiles.size} ${if (s.profiles.size == 1) "profile" else "profiles"} · add, change or remove people" +
                    if (s.adminPin.isNotEmpty()) " · PIN on" else "",
                icon = Icons.Default.AdminPanelSettings, trailing = Trailing.Chevron)
        }
        item {
            MenuRow("Home Assistant", { ctx.push(Page.HOME_ASSISTANT) },
                subtitle = if (s.homeAssistant.isConfigured) "${s.homeAssistant.entities.size} devices on the home screen" else "Not connected",
                icon = Icons.Default.Home, trailing = Trailing.Chevron)
        }
        item {
            MenuRow("Set up from your phone", { ctx.push(Page.PHONE_SETUP) },
                subtitle = "Type server addresses, passwords and tokens on your phone",
                icon = Icons.Default.QrCode, trailing = Trailing.Chevron)
        }
    } else {
        item {
            MenuRow("Managed by $adminName", {}, enabled = false,
                subtitle = "Profiles, Home Assistant, the weather location and updates. Switch to $adminName's profile to change them.",
                icon = Icons.Default.Lock)
        }
    }
    item {
        val context = LocalContext.current
        MenuRow("Android TV settings", {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, subtitle = "Network, display, remotes and accounts", icon = Icons.Default.Settings)
    }
    item {
        val update by ctx.vm.update.collectAsStateWithLifecycle()
        MenuRow("About", { ctx.push(Page.ABOUT) }, icon = Icons.Default.Info, trailing = Trailing.Chevron,
            subtitle = (update as? UpdateState.Available)?.let { "Update available: ${it.release.versionName}" })
    }
}

// ---------------- Appearance ----------------

private fun LazyListScope.appearancePage(ctx: PageContext) {
    val s = ctx.settings
    item { SectionLabel("Layout") }
    LayoutStyle.entries.forEachIndexed { i, style ->
        item {
            MenuRow(style.title, { ctx.update { it.copy(layout = style) } }, Modifier.first(ctx, i == 0),
                subtitle = style.description, trailing = Trailing.Radio(s.layout == style))
        }
    }
    item { SectionLabel("Background") }
    item {
        MenuRow("Artwork from Jellyfin", { ctx.update { it.copy(mediaBackdrops = !it.mediaBackdrops) } },
            subtitle = "Show the highlighted movie or show behind the home screen",
            trailing = Trailing.Toggle(s.mediaBackdrops))
    }
    Wallpaper.entries.forEach { w ->
        item { MenuRow(w.title, { ctx.update { it.copy(wallpaper = w) } }, trailing = Trailing.Radio(s.wallpaper == w)) }
    }
    item { SectionLabel("Accent color") }
    item { AccentPicker(s.accent) { a -> ctx.update { it.copy(accent = a) } } }
    item { SectionLabel("App tiles") }
    TileSize.entries.forEach { t ->
        item { MenuRow("${t.title} tiles", { ctx.update { it.copy(tileSize = t) } }, trailing = Trailing.Radio(s.tileSize == t)) }
    }
    item { SectionLabel("App names") }
    LabelMode.entries.forEach { m ->
        item { MenuRow(m.title, { ctx.update { it.copy(labels = m) } }, trailing = Trailing.Radio(s.labels == m)) }
    }
    item { SectionLabel("Clock") }
    item {
        MenuRow("Show clock", { ctx.update { it.copy(showClock = !it.showClock) } }, trailing = Trailing.Toggle(s.showClock))
    }
}

@Composable
internal fun AccentPicker(selected: Accent, onSelect: (Accent) -> Unit) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Accent.entries.forEach { a ->
            Surface(
                onClick = { onSelect(a) },
                modifier = Modifier.size(44.dp),
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.2f),
                colors = ClickableSurfaceDefaults.colors(containerColor = a.color(), focusedContainerColor = a.color()),
                border = ClickableSurfaceDefaults.border(
                    border = androidx.tv.material3.Border(
                        androidx.compose.foundation.BorderStroke(if (a == selected) 3.dp else 0.dp, Color.White.copy(alpha = 0.9f)),
                        inset = 3.dp, shape = CircleShape,
                    ),
                    focusedBorder = androidx.tv.material3.Border(
                        androidx.compose.foundation.BorderStroke(3.dp, Color.White), inset = (-4).dp, shape = CircleShape,
                    ),
                ),
            ) {}
        }
    }
}

// ---------------- Rows ----------------

private fun LazyListScope.rowsPage(ctx: PageContext) {
    val sections = ctx.settings.orderedSections
    item { HintText("Turn rows on or off, and use the arrows to reorder them.") }
    sections.forEachIndexed { i, section ->
        item(key = section.type.name) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    MenuRow(section.type.title, {
                        ctx.update { s -> s.copy(sections = s.orderedSections.map { if (it.type == section.type) it.copy(enabled = !it.enabled) else it }) }
                    }, Modifier.first(ctx, i == 0), trailing = Trailing.Toggle(section.enabled))
                }
                SmallIconButton(Icons.Default.KeyboardArrowUp, enabled = i > 0) {
                    ctx.update { s -> s.copy(sections = s.orderedSections.toMutableList().apply { add(i - 1, removeAt(i)) }) }
                }
                SmallIconButton(Icons.Default.KeyboardArrowDown, enabled = i < sections.lastIndex) {
                    ctx.update { s -> s.copy(sections = s.orderedSections.toMutableList().apply { add(i + 1, removeAt(i)) }) }
                }
            }
        }
    }
}

@Composable
private fun SmallIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.padding(start = 4.dp).size(36.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color.White.copy(alpha = 0.25f),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(20.dp)) }
    }
}

// ---------------- Jellyfin ----------------

@Composable
private fun JellyfinPage(ctx: PageContext) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val jf = ctx.settings.jellyfin
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val qc by ctx.vm.quickConnect.collectAsState()

    DisposableEffect(Unit) { onDispose { if (qc !is QuickConnectUi.Done) ctx.vm.cancelQuickConnect() } }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (ctx.settings.profiles.size > 1) ctx.settings.activeProfile?.let { HintText("Jellyfin account for ${it.name}'s profile. Each profile signs in on its own.") }
        MenuRow(
            "Server address",
            {
                promptText(context, "Jellyfin server address", jf.serverUrl, "http://192.168.1.10:8096") { url ->
                    if (url.isBlank()) return@promptText
                    busy = true
                    status = "Checking…"
                    scope.launch {
                        status = ctx.vm.checkJellyfinServer(url).fold(
                            onSuccess = { "Found server: $it" },
                            onFailure = { "Couldn't reach that address (${it.message})" },
                        )
                        busy = false
                    }
                }
            },
            Modifier.focusRequester(ctx.first),
            subtitle = jf.serverName.takeIf { it.isNotBlank() },
            trailing = Trailing.Value(jf.serverUrl.ifBlank { "Not set" }),
        )

        if (jf.isSignedIn) {
            SectionLabel("Account")
            MenuRow("Signed in as ${jf.userName}", {}, subtitle = jf.serverName.ifBlank { jf.serverUrl })
            MenuRow("Refresh rows now", { ctx.vm.refreshJellyfinNow(); status = "Refreshing…" })
            MenuRow("Sign out", { ctx.vm.signOutJellyfin(); status = "Signed out" })

            SectionLabel("Open media with")
            MediaPlayer.entries.forEach { p ->
                MenuRow(
                    p.title,
                    { ctx.update { it.copy(jellyfin = it.jellyfin.copy(player = p)) } },
                    subtitle = if (p == MediaPlayer.WHOLPHIN) "Selecting a show plays it directly; hold OK for details"
                    else "Opens the app (it can't jump to a specific item)",
                    trailing = Trailing.Radio(jf.player == p),
                )
            }
        } else {
            SectionLabel("Sign in")
            MenuRow(
                "Use Quick Connect",
                { ctx.vm.startQuickConnect() },
                enabled = jf.serverUrl.isNotBlank(),
                subtitle = "Approve this TV from the Jellyfin app on your phone. No typing needed.",
            )
            when (val q = qc) {
                is QuickConnectUi.Waiting -> QuickConnectCode(q.code)
                is QuickConnectUi.Starting -> HintText("Requesting a code…")
                is QuickConnectUi.Failed -> HintText(q.message)
                else -> Unit
            }
            MenuRow(
                "Use username and password",
                {
                    promptText(context, "Jellyfin username", jf.userName) { user ->
                        if (user.isBlank()) return@promptText
                        promptText(context, "Password for $user", password = true) { pass ->
                            busy = true
                            status = "Signing in…"
                            scope.launch {
                                status = ctx.vm.signInJellyfin(jf.serverUrl, user, pass) ?: "Signed in"
                                busy = false
                            }
                        }
                    }
                },
                enabled = jf.serverUrl.isNotBlank() && !busy,
            )
            MenuRow("Set up from your phone instead", { ctx.push(Page.PHONE_SETUP) }, trailing = Trailing.Chevron)
        }
        status?.let { HintText(it) }
        if (ctx.data.jellyfinError != null && jf.isSignedIn) HintText("Last refresh: ${ctx.data.jellyfinError}")
    }
}

@Composable
private fun QuickConnectCode(code: String) {
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(18.dp),
    ) {
        Text(code, style = MaterialTheme.typography.displaySmall.copy(letterSpacing = 6.sp))
        Text(
            "In Jellyfin on your phone or computer, go to your profile → Quick Connect and enter this code.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// ---------------- Home Assistant ----------------

@Composable
private fun HomeAssistantPage(ctx: PageContext) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ha = ctx.settings.homeAssistant
    var status by remember { mutableStateOf<String?>(null) }

    fun connect(url: String, token: String) {
        status = "Connecting…"
        scope.launch { status = ctx.vm.connectHomeAssistant(url, token) ?: "Connected" }
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HintText("Show lights, switches and scenes on your home screen. Select a tile to toggle it; hold OK on a light to dim it. Select a thermostat to set it.")
        MenuRow(
            "Address",
            {
                promptText(context, "Home Assistant address", ha.url, "http://homeassistant.local:8123") { url ->
                    if (url.isNotBlank()) {
                        if (ha.token.isNotBlank()) connect(url, ha.token)
                        else ctx.update { it.copy(homeAssistant = it.homeAssistant.copy(url = com.tvhomescreen.homeassistant.HomeAssistantClient.normalizeUrl(url))) }
                    }
                }
            },
            Modifier.focusRequester(ctx.first),
            trailing = Trailing.Value(ha.url.ifBlank { "Not set" }),
        )
        MenuRow(
            "Access token",
            {
                promptText(context, "Long-lived access token", password = true) { token ->
                    if (token.isNotBlank() && ha.url.isNotBlank()) connect(ha.url, token)
                }
            },
            enabled = ha.url.isNotBlank(),
            subtitle = "Create one in Home Assistant: Profile → Security → Long-lived access tokens. Easier from your phone.",
            trailing = Trailing.Value(if (ha.token.isBlank()) "Not set" else "Saved"),
        )
        MenuRow("Set up from your phone", { ctx.push(Page.PHONE_SETUP) }, trailing = Trailing.Chevron)
        if (ha.isConfigured) {
            MenuRow(
                "Choose devices",
                { ctx.push(Page.HA_ENTITIES) },
                subtitle = "${ha.entities.size} selected",
                trailing = Trailing.Chevron,
            )
            SectionLabel("Movie mode")
            HintText("Run a scene when you play something from the home screen, and another when you come back.")
            MenuRow("When a movie starts", { ctx.push(Page.HA_PLAY_SCENE) },
                trailing = Trailing.Value(sceneName(ctx, ha.playScene)))
            MenuRow("When you come back", { ctx.push(Page.HA_HOME_SCENE) },
                trailing = Trailing.Value(sceneName(ctx, ha.homeScene)))
            MenuRow("Disconnect", {
                ctx.update { it.copy(homeAssistant = it.homeAssistant.copy(token = "")) }
                status = "Disconnected"
            })
        }
        (status ?: ctx.data.haError)?.let { HintText(it) }
    }
}

@Composable
private fun EntityPickerPage(ctx: PageContext) {
    var entities by remember { mutableStateOf<List<HaEntity>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        ctx.vm.loadAllEntities().fold(onSuccess = { entities = it }, onFailure = { error = it.message })
    }
    val selected = ctx.settings.homeAssistant.entities
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when {
            error != null -> HintText("Couldn't load devices: $error")
            entities == null -> HintText("Loading devices…")
            entities!!.isEmpty() -> HintText("No supported devices found.")
        }
        // Selected first (in home-screen order), then everything else grouped by type.
        val list = entities.orEmpty()
        val chosen = selected.mapNotNull { id -> list.firstOrNull { it.entityId == id } }
        val others = list.filter { it.entityId !in selected }
        if (chosen.isNotEmpty()) SectionLabel("On the home screen")
        chosen.forEachIndexed { i, e -> EntityRow(ctx, e, true, i == 0) }
        var lastDomain: String? = null
        others.forEachIndexed { i, e ->
            if (e.domain != lastDomain) {
                SectionLabel(e.domain.replace('_', ' '))
                lastDomain = e.domain
            }
            EntityRow(ctx, e, false, chosen.isEmpty() && i == 0)
        }
    }
    LaunchedEffect(entities) { if (entities != null) runCatching { ctx.first.requestFocus() } }
}

@Composable
private fun EntityRow(ctx: PageContext, e: HaEntity, checked: Boolean, isFirst: Boolean) {
    MenuRow(
        e.name,
        { ctx.vm.toggleEntity(e.entityId) },
        Modifier.first(ctx, isFirst),
        subtitle = "${e.entityId} · ${e.displayState}",
        trailing = Trailing.Check(checked),
    )
}

// ---------------- Weather ----------------

@Composable
private fun WeatherPage(ctx: PageContext) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg = ctx.settings.weather
    val haWeather = ctx.data.haStates.keys.any { it.startsWith("weather.") }
    var status by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MenuRow("Show weather", { ctx.update { it.copy(weather = it.weather.copy(show = !it.weather.show)) } },
            Modifier.focusRequester(ctx.first),
            subtitle = "Temperature and conditions next to the clock",
            trailing = Trailing.Toggle(cfg.show))
        MenuRow("Weather background", { ctx.update { it.copy(weather = it.weather.copy(background = !it.weather.background)) } },
            subtitle = "The sky follows the weather outside: rain, snow, clouds, fog, storms, sun and stars",
            trailing = Trailing.Toggle(cfg.background))

        SectionLabel("Location, shared by everyone")
        MenuRow(
            "Town or city",
            {
                promptText(context, "Town or city for the weather", cfg.placeName, "Portland") { query ->
                    status = "Looking up…"
                    scope.launch { status = ctx.vm.setWeatherPlace(query) }
                }
            },
            enabled = ctx.settings.isAdmin,
            subtitle = when {
                !ctx.settings.isAdmin -> "Shared by everyone. Only ${ctx.settings.adminProfile?.name ?: "the admin"} can change it."
                cfg.hasPlace -> "Leave it empty to use Home Assistant's weather instead"
                haWeather -> "Not set, so the weather comes from Home Assistant"
                else -> "Needed unless Home Assistant has a weather entity"
            },
            trailing = Trailing.Value(cfg.placeName.ifBlank { if (haWeather) "Home Assistant" else "Not set" }),
        )
        if (ctx.settings.isAdmin) MenuRow("Set up from your phone", { ctx.push(Page.PHONE_SETUP) }, trailing = Trailing.Chevron)

        SectionLabel("Units")
        TempUnit.entries.forEach { u ->
            MenuRow(u.title, { ctx.update { it.copy(weather = it.weather.copy(unit = u)) } },
                subtitle = if (u == TempUnit.AUTO) "From the TV's region" else null,
                trailing = Trailing.Radio(cfg.unit == u))
        }
        if (!cfg.hasPlace && haWeather) HintText("Home Assistant's weather uses the units set in Home Assistant.")
        (status ?: ctx.data.weatherError)?.let { HintText(it) }
        HintText("Weather by Open-Meteo.com when a town is set.")
    }
}

// ---------------- Phone setup ----------------

@Composable
private fun PhoneSetupPage(ctx: PageContext) {
    val server = remember { PhoneSetupServer(ctx.vm::phoneSetupPrefill, ctx.vm::applyPhoneSetup) }
    var url by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(server) {
        url = runCatching { server.start() }.getOrNull()
        failed = url == null
        onDispose { server.stop() }
    }
    val qr = remember(url) { url?.let { qrCode(it) } }

    Column {
        HintText("Scan this with your phone's camera. Your phone must be on the same Wi-Fi as the TV.")
        if (qr != null) {
            Box(
                Modifier.padding(16.dp).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Image(qr, contentDescription = "Setup QR code", modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)))
            }
            HintText("Or open this address:")
            Text(url.orEmpty(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (failed) HintText("Couldn't find this TV's network address. Is it connected to Wi-Fi or Ethernet?")
        MenuRow("Done", { /* Back closes the page */ }, Modifier.focusRequester(ctx.first),
            subtitle = "The page stops working when you leave this screen.")
        ctx.data.jellyfinError?.let { HintText("Jellyfin: $it") }
    }
}

// ---------------- Apps ----------------

private fun LazyListScope.appsPage(ctx: PageContext) {
    item {
        MenuRow("Choose favorites", ctx.pickFavorites, Modifier.first(ctx, true),
            subtitle = "Pick which apps appear in your top row", trailing = Trailing.Chevron)
    }
    item {
        MenuRow("Reset favorites", {
            ctx.update { it.copy(favorites = emptyList(), favoritesInitialized = false) }
            ctx.vm.reloadApps()
        }, subtitle = "Go back to the automatic selection")
    }
    item { SectionLabel("Hidden apps") }
    val hidden = ctx.data.apps.filter { it.packageName in ctx.settings.hidden }
    if (hidden.isEmpty()) {
        item { HintText("No hidden apps. Hold OK on any app to hide it.") }
    }
    items(hidden, key = { it.packageName }) { app ->
        MenuRow(app.label, { ctx.vm.setHidden(app.packageName, false) }, subtitle = "Select to unhide")
    }
}

// ---------------- Profiles and admin ----------------

@Composable
private fun AdminPage(ctx: PageContext) {
    val context = LocalContext.current
    val s = ctx.settings
    if (!s.isAdmin) {
        HintText("Only ${s.adminProfile?.name ?: "the admin"} can change profiles.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HintText("Each person has their own look, favorite apps, Jellyfin account, weather display and screensaver. Home Assistant and the weather location are shared.")
        val full = s.profiles.size >= MaxProfiles
        MenuRow(
            "Add a profile",
            {
                promptText(context, "Name for the new profile", name = true) { name ->
                    if (name.isNotBlank()) {
                        val p = ctx.vm.newProfile(s, name)
                        ctx.vm.addProfile(p)
                        ctx.editProfile(p.id)
                    }
                }
            },
            Modifier.focusRequester(ctx.first),
            enabled = !full,
            subtitle = if (full) "$MaxProfiles is the most this TV can have" else "Then pick a color and picture",
            icon = Icons.Default.PersonAdd,
        )
        SectionLabel("Profiles")
        s.profiles.forEach { p ->
            val jf = s.dataOf(p).jellyfin
            MenuRow(
                p.name,
                { ctx.editProfile(p.id) },
                subtitle = listOfNotNull(
                    "Admin".takeIf { p.id == s.adminProfileId },
                    "Using now".takeIf { p.id == s.activeProfileId },
                    "Settings off".takeIf { !p.canChangeSettings && p.id != s.adminProfileId },
                    if (jf.isSignedIn) "Jellyfin: ${jf.userName}" else "Not signed in to Jellyfin",
                ).joinToString(" · "),
                icon = if (p.id == s.adminProfileId) Icons.Default.AdminPanelSettings else Icons.Default.AccountCircle,
                trailing = Trailing.Chevron,
            )
        }
        SectionLabel("Admin")
        MenuRow(
            if (s.adminPin.isEmpty()) "Set an admin PIN" else "Change the admin PIN",
            { com.tvhomescreen.ui.setup.askPin(context) { ctx.vm.setAdminPin(it) } },
            subtitle = "Asked before switching to ${s.adminProfile?.name ?: "the admin"}'s profile",
            trailing = Trailing.Value(if (s.adminPin.isEmpty()) "Off" else "On"),
        )
        if (s.adminPin.isNotEmpty()) MenuRow("Turn off the PIN", { ctx.vm.setAdminPin("") })
        MenuRow(
            "Ask who's watching when the TV turns on",
            { ctx.vm.setAskProfileOnWake(!s.askProfileOnWake) },
            subtitle = "Only when there is more than one profile",
            trailing = Trailing.Toggle(s.askProfileOnWake),
        )
        MenuRow("Run setup again", { ctx.close(); ctx.vm.runSetupAgain() },
            subtitle = "Go through the first-launch steps again. Everyone keeps their favorites and sign-ins.")
    }
}

@Composable
private fun EditProfilePage(ctx: PageContext, id: String) {
    val context = LocalContext.current
    val s = ctx.settings
    val p = s.profiles.firstOrNull { it.id == id }
    if (p == null || (!s.isAdmin && id != s.activeProfileId)) {
        HintText("This profile isn't on the TV any more.")
        return
    }
    val isSelf = id == s.activeProfileId
    var confirm by remember(id) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(s.avatarOf(p), 72.dp)
            Column(Modifier.padding(start = 18.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOfNotNull("Admin".takeIf { id == s.adminProfileId }, "Using now".takeIf { isSelf }).joinToString(" · ").ifEmpty { "Profile" },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        MenuRow("Name", { promptText(context, "Name", p.name, name = true) { n -> ctx.vm.editProfile(id) { it.copy(name = n) } } },
            Modifier.focusRequester(ctx.first), trailing = Trailing.Value(p.name))
        SectionLabel("Color")
        ProfileColorPicker(p.color, { c -> ctx.vm.editProfile(id) { it.copy(color = c) } })
        SectionLabel("Picture")
        ProfileIconPicker(p.name, p.color, p.icon, { i -> ctx.vm.editProfile(id) { it.copy(icon = i) } })
        HintText("\"Initial\" shows the first letter, or the Jellyfin picture when this profile is signed in.")

        if (s.isAdmin && id != s.adminProfileId) {
            SectionLabel("Admin")
            MenuRow(
                "Can change settings",
                { ctx.vm.setCanChangeSettings(id, !p.canChangeSettings) },
                subtitle = "Off keeps ${p.name} out of Settings, for example for kids. You can still set up their look by switching to them first.",
                trailing = Trailing.Toggle(p.canChangeSettings),
            )
            MenuRow(
                if (confirm == "admin") "Select again to make ${p.name} the admin" else "Make ${p.name} the admin",
                { if (confirm == "admin") { confirm = null; ctx.vm.makeAdmin(id) } else confirm = "admin" },
                subtitle = "You won't be able to manage profiles any more. The admin PIN is turned off.",
            )
            MenuRow(
                if (confirm == "remove") "Select again to remove ${p.name}" else "Remove profile",
                { if (confirm == "remove") { confirm = null; ctx.vm.removeProfile(id) } else confirm = "remove" },
                enabled = !isSelf,
                subtitle = if (isSelf) "Switch to another profile first" else "Their favorites, look and Jellyfin sign-in are removed from this TV",
            )
        } else if (s.isAdmin && s.profiles.size > 1) {
            HintText("You're the admin. To hand that over, open another profile under Profiles and admin.")
        }
    }
}

// ---------------- Screensaver ----------------

@Composable
private fun ScreensaverPage(ctx: PageContext) {
    val context = LocalContext.current
    val cfg = ctx.settings.ambient
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HintText("A large clock over the weather and slowly drifting movie artwork. It appears on the home screen when the remote has been idle; any button brings you back.")
        SectionLabel("Start after")
        AmbientConfig.IdleChoices.forEachIndexed { i, m ->
            MenuRow(
                if (m == 0) "Never" else "$m minutes",
                { ctx.update { it.copy(ambient = it.ambient.copy(idleMinutes = m)) } },
                Modifier.first(ctx, i == 0),
                trailing = Trailing.Radio(cfg.idleMinutes == m),
            )
        }
        SectionLabel("Show")
        MenuRow(
            "Movie artwork",
            { ctx.update { it.copy(ambient = it.ambient.copy(artwork = !it.ambient.artwork)) } },
            subtitle = "Backdrops from Jellyfin. Off shows just the sky.",
            trailing = Trailing.Toggle(cfg.artwork),
        )
        MenuRow("Start it now", {
            ctx.close()
            ctx.vm.startAmbient()
        })
        MenuRow(
            "Use as the TV's screensaver",
            {
                try {
                    context.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "This TV doesn't let you pick a screensaver here.", Toast.LENGTH_LONG).show()
                }
            },
            subtitle = "Choose \"TV Homescreen\" as the screensaver to see it inside other apps too. Google TV may hide this option.",
        )
    }
}

// ---------------- Movie mode ----------------

private fun sceneName(ctx: PageContext, entityId: String): String =
    if (entityId.isBlank()) "None" else ctx.data.haStates[entityId]?.name ?: entityId.substringAfter('.').replace('_', ' ')

@Composable
private fun ScenePickerPage(ctx: PageContext, play: Boolean) {
    var scenes by remember { mutableStateOf<List<HaEntity>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { ctx.vm.loadScenes().fold(onSuccess = { scenes = it }, onFailure = { error = it.message }) }
    val ha = ctx.settings.homeAssistant
    val current = if (play) ha.playScene else ha.homeScene
    fun choose(id: String) = ctx.update {
        it.copy(homeAssistant = if (play) it.homeAssistant.copy(playScene = id) else it.homeAssistant.copy(homeScene = id))
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HintText(
            if (play) "Runs when you play a movie or episode from the home screen, for example to dim the lights."
            else "Runs when you come back to the home screen after watching, for example to bring the lights back up.",
        )
        MenuRow("None", { choose("") }, Modifier.focusRequester(ctx.first), trailing = Trailing.Radio(current.isBlank()))
        when {
            error != null -> HintText("Couldn't load scenes: $error")
            scenes == null -> HintText("Loading scenes…")
            scenes!!.isEmpty() -> HintText("No scenes or scripts found in Home Assistant.")
        }
        var lastDomain: String? = null
        scenes.orEmpty().forEach { e ->
            if (e.domain != lastDomain) {
                SectionLabel(if (e.domain == "scene") "Scenes" else "Scripts")
                lastDomain = e.domain
            }
            MenuRow(e.name, { choose(e.entityId) }, subtitle = e.entityId, trailing = Trailing.Radio(current == e.entityId))
        }
    }
}

// ---------------- About ----------------

@Composable
private fun AboutPage(ctx: PageContext) {
    val context = LocalContext.current
    val update by ctx.vm.update.collectAsStateWithLifecycle()
    Column {
        MenuRow("TV Homescreen", {}, Modifier.focusRequester(ctx.first), subtitle = "Version ${BuildConfig.VERSION_NAME} · no ads, no tracking")
        when (val u = update) {
            is UpdateState.Available -> MenuRow(
                "Install ${u.release.versionName}",
                { ctx.vm.installUpdate(context) },
                subtitle = u.release.notes.lineSequence().firstOrNull { it.isNotBlank() }?.take(120) ?: "A new version is ready",
                icon = Icons.Default.SystemUpdate,
            )
            is UpdateState.Downloading -> MenuRow("Downloading ${u.release.versionName}…", {}, trailing = Trailing.Value("${u.percent}%"))
            is UpdateState.Installing -> MenuRow("Installing ${u.release.versionName}…", {}, subtitle = "Confirm on screen if the TV asks")
            is UpdateState.Failed -> MenuRow(
                if (u.release != null) "Try the update again" else "Check for updates",
                { if (u.release != null) ctx.vm.installUpdate(context) else ctx.vm.checkForUpdate(manual = true) },
                subtitle = u.message,
            )
            UpdateState.Checking -> MenuRow("Checking for updates…", {})
            is UpdateState.UpToDate -> MenuRow("Check for updates", { ctx.vm.checkForUpdate(manual = true) }, subtitle = "You have the latest version")
            UpdateState.Idle -> MenuRow("Check for updates", { ctx.vm.checkForUpdate(manual = true) }, subtitle = "New versions come from GitHub")
        }
        if (!Updater.canInstall(context)) {
            MenuRow(
                "Allow installing updates",
                {
                    startOrToast(context, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${context.packageName}")))
                },
                subtitle = "The TV asks once before this app can install its own updates",
            )
        }
        HomeButtonRow()
        MenuRow(
            "Make this the default home screen",
            {
                try {
                    context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "This TV doesn't offer a home-app setting. See the README for other options.", Toast.LENGTH_LONG).show()
                }
            },
            subtitle = "Many TVs hide or ignore this. If Home still opens something else, use the Home button option above.",
        )
    }
}

/** Shows whether the Home button service is on; only the TV's own accessibility settings can switch it. */
@Composable
private fun HomeButtonRow() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(HomeButtonService.isEnabled(context)) }
    // Coming back from the accessibility settings.
    LifecycleResumeEffect(Unit) {
        on = HomeButtonService.isEnabled(context)
        onPauseOrDispose { }
    }
    MenuRow(
        "Open with the Home button",
        { openAccessibilitySettings(context) },
        subtitle = if (on) "On. Turn it off in the TV's accessibility settings."
        else "Turn on \"Homescreen: Home button\" in the TV's accessibility settings. It only uses the Home button and can't read your screen.",
        trailing = Trailing.Toggle(on),
    )
}

/** Some TVs (like the Nvidia Shield) only have an empty stand-in for this page, so show the way there instead. */
private fun openAccessibilitySettings(context: android.content.Context) {
    val page = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    val owner = context.packageManager.resolveActivity(page, 0)?.activityInfo?.packageName
    if (owner != null && !owner.endsWith("frameworkpackagestubs")) return startOrToast(context, page)
    startOrToast(context, Intent(Settings.ACTION_SETTINGS))
    Toast.makeText(context, "Go to Device Preferences (or System) → Accessibility → Homescreen: Home button", Toast.LENGTH_LONG).show()
}

private fun startOrToast(context: android.content.Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Not available on this TV", Toast.LENGTH_SHORT).show()
    }
}
