package com.tvhomescreen

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tvhomescreen.data.AppInfo
import com.tvhomescreen.data.HomeAssistantConfig
import com.tvhomescreen.data.JellyfinConfig
import com.tvhomescreen.data.LauncherSettings
import com.tvhomescreen.homeassistant.HaEntity
import com.tvhomescreen.homeassistant.HomeAssistantClient
import com.tvhomescreen.jellyfin.AuthResult
import com.tvhomescreen.jellyfin.JellyfinClient
import com.tvhomescreen.jellyfin.MediaItem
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
        reloadApps()
        viewModelScope.launch {
            settings.filterNotNull().map { it.jellyfin }.distinctUntilChanged().collect { refreshJellyfin() }
        }
        viewModelScope.launch {
            settings.filterNotNull().map { it.homeAssistant.url to it.homeAssistant.token }
                .distinctUntilChanged().collect { refreshHomeAssistant() }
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
                delay(15_000)
            }
        }
        launch {
            while (true) {
                delay(60_000)
                if (SystemClock.elapsedRealtime() - lastJellyfinRefresh > 5 * 60_000) refreshJellyfin()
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

    /** Every entity this launcher knows how to show, for the device picker. */
    suspend fun loadAllEntities(): Result<List<HaEntity>> = runCatching {
        ha.states(currentSettings().homeAssistant)
            .filter { it.domain in HaEntity.SupportedDomains }
            .sortedWith(compareBy({ it.domain }, { it.name.lowercase() }))
    }

    fun refreshHomeAssistantNow() {
        viewModelScope.launch { refreshHomeAssistant() }
    }

    // ---------- Phone setup ----------

    fun phoneSetupPrefill(): Map<String, String> {
        val s = settings.value ?: LauncherSettings()
        return mapOf(
            "jf_server" to s.jellyfin.serverUrl,
            "jf_user" to s.jellyfin.userName,
            "ha_url" to s.homeAssistant.url,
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
        val haUrl = form["ha_url"].orEmpty().trim()
        val haToken = form["ha_token"].orEmpty().trim().ifEmpty { currentSettings().homeAssistant.token }
        if (haUrl.isNotEmpty() && haToken.isNotEmpty()) {
            messages += connectHomeAssistant(haUrl, haToken)?.let { "Home Assistant: $it" }
                ?: "Home Assistant: connected ✓ Choose which devices to show on the TV."
        } else if (haUrl.isNotEmpty()) {
            messages += "Home Assistant: add a long-lived access token to connect."
        }
        if (messages.isEmpty()) messages += "Nothing to save."
        return messages
    }
}
