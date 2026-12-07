package com.tvhomescreen.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import androidx.core.content.IntentCompat
import com.tvhomescreen.data.AppJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** A published build on GitHub Releases. */
data class Release(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/**
 * Checks the repository's latest GitHub release and installs it. Releases are tagged like
 * v0.2.57, where the last number is the build's versionCode (see .github/workflows/build.yml).
 */
class Updater(private val http: OkHttpClient, private val repo: String) {

    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "TVHomescreen-updater")
            .build()
        http.newCall(request).execute().use { r ->
            when {
                r.code == 404 -> return@withContext null // no releases yet (or a private repository)
                !r.isSuccessful -> throw IOException("GitHub returned ${r.code}")
            }
            val gh = AppJson.decodeFromString<GhRelease>(r.body?.string().orEmpty())
            val apk = gh.assets.firstOrNull { it.name.endsWith(".apk") } ?: return@withContext null
            val code = versionCodeOf(gh.tagName) ?: return@withContext null
            Release(code, gh.tagName.removePrefix("v"), apk.url, gh.body.orEmpty().trim())
        }
    }

    /** Downloads the APK into the cache, reporting whole percents. */
    suspend fun download(context: Context, release: Release, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "tv-homescreen-${release.versionCode}.apk")
        val request = Request.Builder().url(release.apkUrl).header("User-Agent", "TVHomescreen-updater").build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Download failed (${r.code})")
            val body = r.body ?: throw IOException("Empty download")
            val total = body.contentLength()
            var done = 0L
            var last = -1
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != last) { last = pct; onProgress(pct) }
                        }
                    }
                }
            }
        }
        file
    }

    companion object {
        /** "v0.2.57" → 57. */
        fun versionCodeOf(tag: String): Int? = tag.substringAfterLast('.').filter { it.isDigit() }.toIntOrNull()

        /** Can this app ask Android to install packages? (Settings → Apps → Special access → Install unknown apps.) */
        fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

        /** Hands the APK to Android's package installer. The launcher restarts when it finishes. */
        fun install(context: Context, apk: File) {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val callback = PendingIntent.getBroadcast(context, id, Intent(context, InstallResultReceiver::class.java), flags)
                session.commit(callback.intentSender)
            }
        }
    }
}

/** Receives the installer's answer: asks for confirmation when Android wants it, or reports a failure. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // Android restarts the launcher with the new version.
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "error $status"
                val hint = if (status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
                    " The installed copy was signed with a different key: uninstall it once, then install the release APK." else ""
                Toast.makeText(context, "Update failed: $message.$hint", Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Serializable
private data class GhRelease(
    @SerialName("tag_name") val tagName: String,
    val body: String? = null,
    val assets: List<GhAsset> = emptyList(),
)

@Serializable
private data class GhAsset(val name: String, @SerialName("browser_download_url") val url: String)
