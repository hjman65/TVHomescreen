package com.tvhomescreen

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.HomeAssistantConfig
import com.tvhomescreen.data.JellyfinConfig
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.data.Profile
import com.tvhomescreen.data.ProfileColors
import com.tvhomescreen.data.ProfileData
import com.tvhomescreen.data.ProfileIcon
import com.tvhomescreen.data.MaxProfiles
import com.tvhomescreen.data.SetupLook
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.homeassistant.HomeAssistantClient
import com.tvhomescreen.jellyfin.AuthResult
import com.tvhomescreen.jellyfin.JellyfinClient
import com.tvhomescreen.jellyfin.MediaItem
import com.tvhomescreen.weather.Weather
import com.tvhomescreen.weather.WeatherClient
import com.tvhomescreen.weather.Forecast
import com.tvhomescreen.update.UpdateState
import com.tvhomescreen.update.Updater
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class HomeData(
    val apps: List<AppInfo> = emptyList(),
    val appsLoaded: Boolean = false,
    val continueWatching: List<MediaItem> = emptyList(),
    val nextUp: List<MediaItem> = emptyList(),
    val recentlyAdded: List<MediaItem> = emptyList(),
    val featured: List<MediaItem> = emptyList(),
    val jellyfinError: String? = null,
    val haStates: Map<String, HaEntity> = emptyMap(),
    val haError: String? = null,
    val weather: Weather? = null,
    val weatherError: String? = null,
)

sealed interface QuickConnectUi {
    data object Idle : QuickConnectUi
    data object Starting : QuickConnectUi
    data class Waiting(val code: String) : QuickConnectUi
    data class Failed(val message: String) : QuickConnectUi
    data object Done : QuickConnectUi
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LauncherApp
    private val store = app.settingsStore
    private val appRepo = app.appRepository
    private val jellyfin = app.jellyfin
    private val ha = app.homeAssistant
    private val weatherClient = app.weather

    val settings: StateFlow<LauncherSettings?> = store.settings

    private val _data = MutableStateFlow(HomeData())
    val data: StateFlow<HomeData> = _data.asStateFlow()

    private val _quickConnect = MutableStateFlow<QuickConnectUi>(QuickConnectUi.Idle)
    val quickConnect: StateFlow<QuickConnectUi> = _quickConnect.asStateFlow()
    private var quickConnectJob: Job? = null

    /** Fires when the Home button is pressed while the launcher is already showing. */
    private val _homePressed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val homePressed: SharedFlow<Unit> = _homePressed

    private var lastJellyfinRefresh = 0L

    val appRepository get() = appRepo

    init {
        viewModelScope.launch {
            // Settings from before profiles become the first profile.
            // A new install gets no profile here: the first-launch setup creates them.
            store.update { if (it.setupDone) it.withDefaultProfile(UUID.randomUUID().toString()) else it }
            val s = currentSettings()
            if (s.setupDone && s.askProfileOnWake && s.profiles.size > 1) _profilePicker.value = true
        }
        reloadApps()
        viewModelScope.launch {
            settings.filterNotNull().map { it.jellyfin }.distinctUntilChanged().collect { refreshJellyfin() }
        }
        viewModelScope.launch {
            settings.filterNotNull().map { it.homeAssistant.url to it.homeAssistant.token }
                .distinctUntilChanged().collect { refreshHomeAssistant() }
        }
        viewModelScope.launch {
            settings.filterNotNull().map { it.weather }.distinctUntilChanged().collect { refreshWeather(force = true) }
        }
    }

    private suspend fun currentSettings(): LauncherSettings = settings.filterNotNull().first()

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        viewModelScope.launch { store.update(transform) }
    }

    fun onHomePressed() {
        _homePressed.tryEmit(Unit)
    }

    // ---------- Apps ----------

    fun reloadApps(changedPackage: String? = null) {
        appRepo.invalidateArt(changedPackage)
        viewModelScope.launch {
            val apps = appRepo.loadApps()
            _data.update { it.copy(apps = apps, appsLoaded = true) }
            val s = currentSettings()
            if (!s.favoritesInitialized) {
                val defaults = appRepo.defaultFavorites(apps)
                store.update { it.copy(favorites = defaults, favoritesInitialized = true) }
            }
        }
    }

    fun toggleFavorite(pkg: String) = updateSettings { s ->
        if (pkg in s.favorites) s.copy(favorites = s.favorites - pkg)
        else s.copy(favorites = s.favorites + pkg, hidden = s.hidden - pkg)
    }

    fun moveFavorite(pkg: String, delta: Int) = updateSettings { s ->
        val list = s.favorites.toMutableList()
        val from = list.indexOf(pkg)
        val to = from + delta
        if (from < 0 || to !in list.indices) return@updateSettings s
        list.removeAt(from)
        list.add(to, pkg)
        s.copy(favorites = list)
    }

    fun setHidden(pkg: String, hidden: Boolean) = updateSettings { s ->
        if (hidden) s.copy(hidden = s.hidden + pkg, favorites = s.favorites - pkg)
        else s.copy(hidden = s.hidden - pkg)
    }

    // ---------- Polling ----------

    /** Runs while the launcher is visible: keeps Home Assistant states and Jellyfin rows fresh. */
    suspend fun pollWhileVisible() = coroutineScope {
        if (SystemClock.elapsedRealtime() - lastJellyfinRefresh > 30_000) launch { refreshJellyfin() }
        launch {
            while (true) {
                refreshHomeAssistant()
                refreshWeather()
                delay(15_000)
            }
        }
        launch {
            while (true) {
                delay(60_000)
                if (SystemClock.elapsedRealtime() - lastJellyfinRefresh > 5 * 60_000) refreshJellyfin()
            }
        }
        launch {
            // Look for a new version shortly after start, then twice a day.
            delay(20_000)
            while (true) {
                if (lastUpdateCheck == 0L || SystemClock.elapsedRealtime() - lastUpdateCheck > 12 * 60 * 60_000L) checkForUpdate()
                delay(30 * 60_000L)
            }
        }
    }

    // ---------- Jellyfin ----------

    fun refreshJellyfinNow() {
        viewModelScope.launch { refreshJellyfin() }
    }

    private suspend fun refreshJellyfin() {
        val cfg = currentSettings().jellyfin
        lastJellyfinRefresh = SystemClock.elapsedRealtime()
        if (!cfg.isSignedIn) {
            _data.update {
                it.copy(continueWatching = emptyList(), nextUp = emptyList(), recentlyAdded = emptyList(),
                    featured = emptyList(), jellyfinError = null)
            }
            return
        }
        coroutineScope {
            val resume = async { runCatching { jellyfin.continueWatching(cfg) } }
            val next = async { runCatching { jellyfin.nextUp(cfg) } }
            val latest = async { runCatching { jellyfin.recentlyAdded(cfg) } }
            val featured = async { runCatching { jellyfin.featured(cfg) } }
            val results = listOf(resume.await(), next.await(), latest.await())
            val error = results.firstNotNullOfOrNull { it.exceptionOrNull() }
            val r = resume.await().getOrNull()
            val n = next.await().getOrNull()
            val l = latest.await().getOrNull()
            val f = featured.await().getOrNull().orEmpty().ifEmpty {
                (r.orEmpty() + l.orEmpty()).filter { it.backdrop != null }.distinctBy { it.id }
            }
            // The profile changed while this was loading: these rows belong to someone else.
            if (currentSettings().jellyfin.userId != cfg.userId) return@coroutineScope
            _data.update { d ->
                d.copy(
                    continueWatching = r ?: d.continueWatching,
                    nextUp = n ?: d.nextUp,
                    recentlyAdded = l ?: d.recentlyAdded,
                    featured = f.ifEmpty { d.featured },
                    jellyfinError = if (results.all { it.isFailure }) error?.message ?: "Couldn't reach Jellyfin" else null,
                )
            }
        }
    }

    private fun ensureDeviceId(cfg: JellyfinConfig) = cfg.deviceId.ifBlank { UUID.randomUUID().toString() }

    private suspend fun saveJellyfinAuth(server: String, deviceId: String, auth: AuthResult) {
        val info = runCatching { jellyfin.publicInfo(server) }.getOrNull()
        store.update { s ->
            s.copy(
                jellyfin = s.jellyfin.copy(
                    serverUrl = server,
                    serverName = info?.serverName.orEmpty(),
                    serverId = auth.serverId ?: info?.id.orEmpty(),
                    userId = auth.user.id,
                    userName = auth.user.name.orEmpty(),
                    accessToken = auth.accessToken,
                    deviceId = deviceId,
                )
            )
        }
    }

    /** Checks the address points at a Jellyfin server and saves it; returns the server's name. */
    suspend fun checkJellyfinServer(rawUrl: String): Result<String> = runCatching {
        val server = JellyfinClient.normalizeUrl(rawUrl)
        val info = jellyfin.publicInfo(server)
        store.update { s -> s.copy(jellyfin = s.jellyfin.copy(serverUrl = server, serverName = info.serverName.orEmpty())) }
        info.serverName ?: server
    }

    suspend fun signInJellyfin(rawUrl: String, username: String, password: String): String? = runCatching {
        val server = JellyfinClient.normalizeUrl(rawUrl)
        val deviceId = ensureDeviceId(currentSettings().jellyfin)
        jellyfin.publicInfo(server) // fail fast with a clear error if the address is wrong
        val auth = jellyfin.authenticate(server, deviceId, username, password)
        saveJellyfinAuth(server, deviceId, auth)
    }.exceptionOrNull()?.let { it.message ?: "Sign-in failed" }

    fun startQuickConnect() {
        quickConnectJob?.cancel()
        quickConnectJob = viewModelScope.launch {
            _quickConnect.value = QuickConnectUi.Starting
            val result = runCatching {
                val cfg = currentSettings().jellyfin
                val server = cfg.serverUrl
                require(server.isNotBlank()) { "Set the server address first" }
                val deviceId = ensureDeviceId(cfg)
                if (!jellyfin.quickConnectEnabled(server, deviceId)) error("Quick Connect is turned off on this server")
                val start = jellyfin.quickConnectInitiate(server, deviceId)
                _quickConnect.value = QuickConnectUi.Waiting(start.code.orEmpty())
                val deadline = SystemClock.elapsedRealtime() + 5 * 60_000
                while (SystemClock.elapsedRealtime() < deadline) {
                    delay(2_500)
                    val state = jellyfin.quickConnectState(server, deviceId, start.secret)
                    if (state.authenticated) {
                        val auth = jellyfin.authenticateQuickConnect(server, deviceId, start.secret)
                        saveJellyfinAuth(server, deviceId, auth)
                        return@runCatching
                    }
                }
                error("Code expired. Try again.")
            }
            _quickConnect.value = result.fold(
                onSuccess = { QuickConnectUi.Done },
                onFailure = { QuickConnectUi.Failed(it.message ?: "Quick Connect failed") },
            )
        }
    }

    fun cancelQuickConnect() {
        quickConnectJob?.cancel()
        _quickConnect.value = QuickConnectUi.Idle
    }

    fun signOutJellyfin() = updateSettings { s ->
        s.copy(jellyfin = JellyfinConfig(serverUrl = s.jellyfin.serverUrl, serverName = s.jellyfin.serverName,
            deviceId = s.jellyfin.deviceId, player = s.jellyfin.player))
    }

    // ---------- Home Assistant ----------

    private suspend fun refreshHomeAssistant() {
        val cfg = currentSettings().homeAssistant
        if (!cfg.isConfigured) {
            _data.update { it.copy(haStates = emptyMap(), haError = null) }
            return
        }
        val result = runCatching { ha.states(cfg) }
        _data.update { d ->
            result.fold(
                onSuccess = { list -> d.copy(haStates = list.associateBy { it.entityId }, haError = null) },
                onFailure = { d.copy(haError = it.message ?: "Couldn't reach Home Assistant") },
            )
        }
    }

    fun activateEntity(entity: HaEntity) {
        viewModelScope.launch {
            val cfg = currentSettings().homeAssistant
            runCatching { ha.activate(cfg, entity) }
                .onFailure { e -> _data.update { it.copy(haError = e.message) } }
            delay(700)
            refreshHomeAssistant()
        }
    }

    /** Saves the connection and returns null on success or an error message. */
    suspend fun connectHomeAssistant(rawUrl: String, token: String): String? {
        val url = HomeAssistantClient.normalizeUrl(rawUrl)
        val cfg = HomeAssistantConfig(url = url, token = token.trim())
        val result = runCatching { ha.states(cfg) }
        store.update { s -> s.copy(homeAssistant = s.homeAssistant.copy(url = cfg.url, token = cfg.token)) }
        return result.exceptionOrNull()?.let { it.message ?: "Couldn't connect" }
    }

    fun toggleEntity(entityId: String) = updateSettings { s ->
        val list = s.homeAssistant.entities
        s.copy(homeAssistant = s.homeAssistant.copy(entities = if (entityId in list) list - entityId else list + entityId))
    }

    /** Moves a tile one place left or right. Only the admin arranges what everyone shares. */
    fun moveEntity(entityId: String, delta: Int) {
        val shown = _data.value.haStates.keys
        updateSettings { s ->
            if (!s.isAdmin) s
            else s.copy(homeAssistant = s.homeAssistant.copy(entities = movedAmong(s.homeAssistant.entities, entityId, delta, shown)))
        }
    }

    /** Every entity this launcher knows how to show, for the device picker. */
    suspend fun loadAllEntities(): Result<List<HaEntity>> = runCatching {
        ha.states(currentSettings().homeAssistant)
            .filter { it.domain in HaEntity.SupportedDomains }
            .sortedWith(compareBy({ it.domain }, { it.name.lowercase() }))
    }

    fun refreshHomeAssistantNow() {
        viewModelScope.launch { refreshHomeAssistant() }
    }

    // ---------- Weather ----------

    private var lastWeatherFetch = 0L

    /**
     * A place set in Settings uses Open-Meteo (at most every 10 minutes unless forced).
     * Otherwise the weather comes from Home Assistant's weather entity, if it has one.
     */
    private suspend fun refreshWeather(force: Boolean = false) {
        val cfg = currentSettings().weather
        if (!cfg.show && !cfg.background) {
            _data.update { it.copy(weather = null, weatherError = null) }
            return
        }
        val lat = cfg.latitude
        val lon = cfg.longitude
        if (lat != null && lon != null) {
            val now = SystemClock.elapsedRealtime()
            if (!force && lastWeatherFetch != 0L && now - lastWeatherFetch < 10 * 60_000) return
            lastWeatherFetch = now
            runCatching { weatherClient.current(lat, lon, cfg.unit) }.fold(
                onSuccess = { w -> _data.update { it.copy(weather = w.copy(place = cfg.placeName), weatherError = null) } },
                onFailure = { e -> _data.update { it.copy(weatherError = e.message ?: "Couldn't get the weather") } },
            )
        } else {
            _data.update { it.copy(weather = WeatherClient.fromHomeAssistant(it.haStates), weatherError = null) }
        }
    }

    /** Finds a town by name and saves it as the weather location; returns a message to show. */
    suspend fun setWeatherPlace(query: String): String {
        if (query.isBlank()) {
            store.update { s -> s.copy(weather = s.weather.copy(placeName = "", latitude = null, longitude = null)) }
            return "Using Home Assistant's weather"
        }
        return runCatching { weatherClient.findPlace(query) }.fold(
            onSuccess = { place ->
                if (place == null) "Couldn't find “${query.trim()}”. Try a nearby city."
                else {
                    store.update { s ->
                        s.copy(weather = s.weather.copy(placeName = place.name, latitude = place.latitude, longitude = place.longitude))
                    }
                    "Weather set to ${place.name}"
                }
            },
            onFailure = { "Couldn't look that up (${it.message})" },
        )
    }

    /** Next hours and days, from the same source as the current weather. */
    suspend fun loadForecast(): Result<Forecast> = runCatching {
        val s = currentSettings()
        val lat = s.weather.latitude
        val lon = s.weather.longitude
        if (lat != null && lon != null) {
            weatherClient.forecast(lat, lon, s.weather.unit)
        } else {
            val entity = WeatherClient.haWeatherEntity(_data.value.haStates)
                ?: error("Set your town in Settings → Weather to see a forecast.")
            coroutineScope {
                val hourly = async { runCatching { ha.forecast(s.homeAssistant, entity.entityId, "hourly") }.getOrDefault(emptyList()) }
                val daily = async { ha.forecast(s.homeAssistant, entity.entityId, "daily") }
                WeatherClient.forecastFromHomeAssistant(hourly.await(), daily.await())
            }
        }
    }

    // ---------- Profiles ----------

    private val _profilePicker = MutableStateFlow(false)
    /** True while "Who's watching?" is showing. */
    val profilePicker: StateFlow<Boolean> = _profilePicker.asStateFlow()
    private var screenWasOff = false

    fun showProfilePicker() { _profilePicker.value = true; stopAmbient() }
    fun dismissProfilePicker() { _profilePicker.value = false; noteActivity() }

    /** The TV went to sleep: ask who's watching when the launcher is next shown. */
    fun onScreenOff() { screenWasOff = true }

    private fun askIfWoken() {
        if (!screenWasOff) return
        screenWasOff = false
        viewModelScope.launch {
            val s = currentSettings()
            if (s.setupDone && s.askProfileOnWake && s.profiles.size > 1) showProfilePicker()
        }
    }

    fun switchProfile(id: String) {
        _profilePicker.value = false
        noteActivity()
        viewModelScope.launch {
            if (currentSettings().activeProfileId == id) return@launch
            // Never show one person's rows under another's name, even for a moment.
            _data.update {
                it.copy(continueWatching = emptyList(), nextUp = emptyList(), recentlyAdded = emptyList(),
                    featured = emptyList(), jellyfinError = null)
            }
            cancelQuickConnect()
            store.update { it.switchTo(id) }
            reloadApps() // picks starting favorites for a new profile
        }
    }

    /** A new profile shares the Jellyfin server (but not the sign-in) and starts with the admin's look. */
    fun newProfile(s: LauncherSettings, name: String, color: Int? = null, icon: ProfileIcon = ProfileIcon.INITIAL): Profile {
        val jf = s.jellyfin
        val used = s.profiles.map { it.color }.toSet()
        val look = s.adminProfile?.let { s.dataOf(it) } ?: s.snapshot()
        return Profile(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Profile ${s.profiles.size + 1}" },
            color = color ?: ProfileColors.indices.firstOrNull { it !in used } ?: (s.profiles.size % ProfileColors.size),
            icon = icon,
            data = ProfileData(
                layout = look.layout, wallpaper = look.wallpaper, accent = look.accent, tempUnit = look.tempUnit,
                jellyfin = JellyfinConfig(serverUrl = jf.serverUrl, serverName = jf.serverName, serverId = jf.serverId, player = jf.player),
            ),
        )
    }

    /** Adds a profile from the admin settings. It isn't switched to. */
    fun addProfile(profile: Profile) = updateSettings { s ->
        if (!s.isAdmin || s.profiles.size >= MaxProfiles) s else s.copy(profiles = s.profiles + profile)
    }

    /** Name, picture and color: anyone may change their own, the admin anyone's. */
    fun editProfile(id: String, transform: (Profile) -> Profile) = updateSettings { s ->
        if (!s.isAdmin && id != s.activeProfileId) s
        else s.updateProfile(id) { old -> transform(old).let { if (it.name.isBlank()) it.copy(name = old.name) else it.copy(name = it.name.trim()) } }
    }

    /** Admin only: whether another profile may open the settings. */
    fun setCanChangeSettings(id: String, allowed: Boolean) = updateSettings { s ->
        if (!s.isAdmin) s else s.updateProfile(id) { it.copy(canChangeSettings = allowed) }
    }

    /** Admin only: removes a profile other than the admin's and the one in use. */
    fun removeProfile(id: String) = updateSettings { s ->
        if (!s.isAdmin || id == s.activeProfileId || id == s.adminProfileId) s
        else s.copy(profiles = s.profiles.filterNot { it.id == id })
    }

    /** Admin only: hands the admin role to another profile. */
    fun makeAdmin(id: String) = updateSettings { s ->
        if (!s.isAdmin || s.profiles.none { it.id == id }) s else s.copy(adminProfileId = id, adminPin = "")
    }

    fun setAdminPin(pin: String) = updateSettings { s -> if (!s.isAdmin) s else s.copy(adminPin = pin) }

    fun setAskProfileOnWake(ask: Boolean) = updateSettings { it.copy(askProfileOnWake = ask) }

    /** Admin only: shows the first-launch setup again, starting from the current profiles. */
    fun runSetupAgain() = updateSettings { s -> if (!s.isAdmin) s else s.copy(setupDone = false) }

    /**
     * Finishes the first-launch setup: [people] become the profiles (keeping the settings of any
     * that already existed), everyone starts with the chosen look, and the admin profile is used.
     */
    fun finishSetup(people: List<Profile>, adminId: String, pin: String, look: SetupLook, askOnWake: Boolean) {
        if (people.isEmpty()) return
        viewModelScope.launch {
            _data.update { it.copy(continueWatching = emptyList(), nextUp = emptyList(), recentlyAdded = emptyList(), featured = emptyList()) }
            store.update { s ->
                val profiles = people.map { p ->
                    val old = s.profiles.firstOrNull { it.id == p.id }
                    val base = old?.let { s.dataOf(it) } ?: p.data
                    p.copy(data = base.copy(layout = look.layout, wallpaper = look.wallpaper, accent = look.accent,
                        tempUnit = look.unit, showClock = look.clock, ambient = base.ambient.copy(idleMinutes = look.idleMinutes)))
                }
                val admin = profiles.firstOrNull { it.id == adminId } ?: profiles.first()
                s.copy(profiles = profiles, adminProfileId = admin.id, adminPin = pin, askProfileOnWake = askOnWake,
                    setupDone = true, activeProfileId = "").switchTo(admin.id)
            }
            reloadApps()
        }
    }

    // ---------- Screensaver ----------

    private var lastActivity = SystemClock.elapsedRealtime()
    private val _ambient = MutableStateFlow(false)
    /** True while the screensaver covers the home screen. */
    val ambient: StateFlow<Boolean> = _ambient.asStateFlow()

    fun noteActivity() { lastActivity = SystemClock.elapsedRealtime() }
    fun idleMillis(): Long = SystemClock.elapsedRealtime() - lastActivity
    fun startAmbient() { _ambient.value = true }
    fun stopAmbient() { _ambient.value = false; noteActivity() }

    // ---------- Home Assistant controls ----------

    private fun controlThenRefresh(block: suspend (HomeAssistantConfig) -> Unit) {
        viewModelScope.launch {
            val cfg = currentSettings().homeAssistant
            runCatching { block(cfg) }.onFailure { e -> _data.update { it.copy(haError = e.message) } }
            delay(500)
            refreshHomeAssistant()
        }
    }

    fun setBrightness(entityId: String, percent: Int) = controlThenRefresh { ha.setBrightness(it, entityId, percent) }
    fun setTemperature(entityId: String, temperature: Double) = controlThenRefresh { ha.setTemperature(it, entityId, temperature) }
    fun setHvacMode(entityId: String, mode: String) = controlThenRefresh { ha.setHvacMode(it, entityId, mode) }

    // Movie mode: a scene when playback starts from the home screen, another when you come back.
    private var playRequested = false
    private var playbackActive = false

    fun onPlaybackRequested() {
        playRequested = true
        viewModelScope.launch {
            val cfg = currentSettings().homeAssistant
            if (cfg.isConfigured && cfg.playScene.isNotBlank()) {
                runCatching { ha.runScene(cfg, cfg.playScene) }.onFailure { e -> _data.update { it.copy(haError = e.message) } }
            }
        }
    }

    /** The player app took over the screen. */
    fun onLauncherPaused() {
        if (playRequested) playbackActive = true
        playRequested = false
    }

    fun onLauncherResumed() {
        noteActivity()
        askIfWoken()
        if (!playbackActive) return
        playbackActive = false
        viewModelScope.launch {
            val cfg = currentSettings().homeAssistant
            if (cfg.isConfigured && cfg.homeScene.isNotBlank()) {
                runCatching { ha.runScene(cfg, cfg.homeScene) }.onFailure { e -> _data.update { it.copy(haError = e.message) } }
            }
        }
    }

    /** Scenes and scripts, for the movie-mode pickers. */
    suspend fun loadScenes(): Result<List<HaEntity>> = runCatching {
        ha.states(currentSettings().homeAssistant)
            .filter { it.domain in HaEntity.SceneDomains }
            .sortedWith(compareBy({ it.domain }, { it.name.lowercase() }))
    }

    // ---------- Updates ----------

    private val updater = Updater(app.http, BuildConfig.UPDATE_REPO)
    private val _update = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val update: StateFlow<UpdateState> = _update.asStateFlow()
    private var lastUpdateCheck = 0L

    fun checkForUpdate(manual: Boolean = false) {
        val busy = _update.value is UpdateState.Downloading || _update.value is UpdateState.Installing
        if (busy) return
        lastUpdateCheck = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            if (manual) _update.value = UpdateState.Checking
            _update.value = runCatching { updater.latest() }.fold(
                onSuccess = { r ->
                    if (r != null && r.versionCode > BuildConfig.VERSION_CODE) UpdateState.Available(r)
                    else UpdateState.UpToDate(System.currentTimeMillis())
                },
                onFailure = { if (manual) UpdateState.Failed("Couldn't check for updates (${it.message})") else UpdateState.Idle },
            )
        }
    }

    fun installUpdate(context: Context) {
        val release = (_update.value as? UpdateState.Available)?.release
            ?: (_update.value as? UpdateState.Failed)?.release ?: return
        viewModelScope.launch {
            _update.value = UpdateState.Downloading(release, 0)
            runCatching {
                val apk = updater.download(app, release) { pct -> _update.value = UpdateState.Downloading(release, pct) }
                _update.value = UpdateState.Installing(release)
                Updater.install(context, apk)
            }.onFailure { e -> _update.value = UpdateState.Failed(e.message ?: "Update failed", release) }
        }
    }

    // ---------- Phone setup ----------

    fun phoneSetupPrefill(): Map<String, String> {
        val s = settings.value ?: LauncherSettings()
        return mapOf(
            "jf_server" to s.jellyfin.serverUrl,
            "jf_user" to s.jellyfin.userName,
            "ha_url" to s.homeAssistant.url,
            "weather_place" to s.weather.placeName,
        )
    }

    suspend fun applyPhoneSetup(form: Map<String, String>): List<String> {
        val messages = mutableListOf<String>()
        val jfServer = form["jf_server"].orEmpty().trim()
        val jfUser = form["jf_user"].orEmpty().trim()
        val jfPass = form["jf_pass"].orEmpty()
        if (jfServer.isNotEmpty()) {
            messages += if (jfUser.isNotEmpty() && jfPass.isNotEmpty()) {
                signInJellyfin(jfServer, jfUser, jfPass)?.let { "Jellyfin: $it" } ?: "Jellyfin: signed in as $jfUser ✓"
            } else {
                checkJellyfinServer(jfServer).fold(
                    onSuccess = { "Jellyfin: server saved ($it). Add a username and password to sign in." },
                    onFailure = { "Jellyfin: ${it.message}" },
                )
            }
        }
        // Home Assistant and the weather location are shared: only the admin changes them.
        val admin = currentSettings().isAdmin
        val haUrl = form["ha_url"].orEmpty().trim().takeIf { admin }.orEmpty()
        val haToken = form["ha_token"].orEmpty().trim().ifEmpty { currentSettings().homeAssistant.token }
        if (haUrl.isNotEmpty() && haToken.isNotEmpty()) {
            messages += connectHomeAssistant(haUrl, haToken)?.let { "Home Assistant: $it" }
                ?: "Home Assistant: connected ✓ Choose which devices to show on the TV."
        } else if (haUrl.isNotEmpty()) {
            messages += "Home Assistant: add a long-lived access token to connect."
        }
        val place = form["weather_place"]?.trim()?.takeIf { admin }
        if (place != null && place != currentSettings().weather.placeName) {
            messages += "Weather: " + setWeatherPlace(place)
        }
        if (messages.isEmpty()) messages += "Nothing to save."
        return messages
    }
}

/** [list] with [id] moved past its next ([delta] 1) or previous (-1) neighbour that is on screen; the others are skipped over. */
internal fun movedAmong(list: List<String>, id: String, delta: Int, shown: Set<String>): List<String> {
    val visible = list.filter { it in shown }
    val from = visible.indexOf(id)
    val neighbour = if (from < 0) null else visible.getOrNull(from + delta)
    if (neighbour == null) return list
    val rest = list - id
    return rest.toMutableList().apply { add(rest.indexOf(neighbour) + if (delta > 0) 1 else 0, id) }
}
