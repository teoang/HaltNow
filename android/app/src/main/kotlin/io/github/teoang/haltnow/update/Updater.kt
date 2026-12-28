package io.github.teoang.haltnow.update

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationCompat
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** A release on GitHub. [version] comes from the semantic tag `v<major>.<minor>.<patch>`. */
data class Release(val tag: String, val version: AppVersion, val notes: String, val apkUrl: String, val pageUrl: String)

/** Notes and metadata for a release shown in "What's new". */
data class ReleaseNotes(val body: String, val publishedAt: String? = null)

sealed interface UpdateState {
  data object Idle : UpdateState
  data object Checking : UpdateState
  data object UpToDate : UpdateState
  data class Available(val release: Release) : UpdateState
  data class Downloading(val release: Release, val progress: Float) : UpdateState
  data class Installing(val release: Release) : UpdateState
  data class Failed(val message: String) : UpdateState
}

/**
 * In-app updates from GitHub Releases. Checks the latest release, notifies
 * once per new version, and installs it with PackageInstaller. Debug builds ("HaltNow Dev")
 * never update themselves: they're installed from Android Studio.
 *
 * Two channels: stable follows GitHub's latest release, which never is a pre-release; beta
 * takes the newest release of any kind. Every build of both channels shares one version
 * sequence, so leaving beta just waits for a stable version above the installed one.
 */
class Updater(private val context: Context) {

  private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
  val state: StateFlow<UpdateState> = _state.asStateFlow()
  private val downloading = AtomicBoolean(false)

  private val prefs = context.createDeviceProtectedStorageContext()
    .getSharedPreferences("updater", Context.MODE_PRIVATE)

  private val json = Json { ignoreUnknownKeys = true }

  private val http = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()

  /** Same connections, more patience while the APK streams in. */
  private val downloadHttp = http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()

  val enabled: Boolean get() = !BuildConfig.DEBUG

  private val _beta = MutableStateFlow(prefs.getBoolean(KEY_BETA, false))
  /** Whether to get beta versions too. */
  val beta: StateFlow<Boolean> = _beta.asStateFlow()

  private val _notify = MutableStateFlow(prefs.getBoolean(KEY_NOTIFY, true))
  /** Whether a new version posts a notification. The app's notification permission is untouched. */
  val notify: StateFlow<Boolean> = _notify.asStateFlow()

  /**
   * True once after HaltNow was updated: the first time the UI asks. The version is recorded
   * right away, so the next start of the UI doesn't ask again. A fresh install is not an update.
   */
  fun takeWhatsNew(): Boolean {
    val current = BuildConfig.VERSION_CODE
    val seen = prefs.getInt(KEY_SEEN_VERSION, -1)
    if (seen == current) return false
    prefs.edit().putInt(KEY_SEEN_VERSION, current).apply()
    if (seen != -1) return current > seen
    // Versions before this one didn't record it: tell an update from a fresh install.
    val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return false
    return info.lastUpdateTime > info.firstInstallTime
  }

  fun setBeta(on: Boolean) {
    prefs.edit().putBoolean(KEY_BETA, on).apply()
    _beta.value = on
  }

  fun setNotify(on: Boolean) {
    prefs.edit().putBoolean(KEY_NOTIFY, on).apply()
    _notify.value = on
    if (!on) context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
  }

  @Serializable
  private data class GhAsset(val name: String, @SerialName("browser_download_url") val url: String)

  @Serializable
  private data class GhRelease(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    @SerialName("published_at") val publishedAt: String? = null,
    val draft: Boolean = false,
    val assets: List<GhAsset> = emptyList(),
  )

  /** Fetches the latest release. Rate-limited to one network call per [minIntervalMs]. */
  suspend fun check(force: Boolean = false, minIntervalMs: Long = 10 * 60_000L): UpdateState {
    if (!enabled) return UpdateState.UpToDate.also { _state.value = it }
    val last = prefs.getLong(KEY_LAST_CHECK, 0)
    val now = System.currentTimeMillis()
    if (!force && now - last < minIntervalMs && _state.value !is UpdateState.Failed) return _state.value
    _state.value = UpdateState.Checking
    val result = withContext(Dispatchers.IO) {
      try {
        val api = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases"
        val candidates = if (_beta.value) {
          json.decodeFromString(ListSerializer(GhRelease.serializer()), get("$api?per_page=20"))
        } else {
          listOf(json.decodeFromString(GhRelease.serializer(), get("$api/latest")))
        }
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
        val current = AppVersion.parse(BuildConfig.VERSION_NAME)
        val newest = candidates.mapNotNull(::toRelease).maxByOrNull { it.version }
        if (newest == null || current == null || newest.version <= current) UpdateState.UpToDate
        else UpdateState.Available(newest)
      } catch (e: Exception) {
        DiagnosticLog.log("update") { "check failed, ${e.javaClass.simpleName}" }
        UpdateState.Failed(e.message ?: e.javaClass.simpleName)
      }
    }
    _state.value = result
    DiagnosticLog.log("update") { if (result is UpdateState.Available) "found ${result.release.tag}" else null }
    if (result is UpdateState.Available) notifyOnce(result.release)
    return result
  }

  private fun toRelease(gh: GhRelease): Release? {
    if (gh.draft) return null
    val apk = gh.assets.firstOrNull { it.name == APK_NAME } ?: return null
    val version = AppVersion.parse(gh.tag) ?: return null
    return Release(gh.tag, version, gh.body.orEmpty(), apk.url, gh.htmlUrl)
  }

  /** Release notes of the installed version, for "What's new". */
  suspend fun installedNotes(): ReleaseNotes? = withContext(Dispatchers.IO) {
    try {
      val text = get("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/tags/v${BuildConfig.VERSION_NAME}")
      val r = json.decodeFromString(GhRelease.serializer(), text)
      val body = r.body?.takeIf { it.isNotBlank() } ?: return@withContext null
      ReleaseNotes(body = body, publishedAt = r.publishedAt)
    } catch (_: Exception) {
      null
    }
  }

  fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

  fun installPermissionIntent(): Intent =
    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  /** Downloads and installs [release]. Android asks the user to confirm the update. */
  suspend fun downloadAndInstall(release: Release) {
    if (!downloading.compareAndSet(false, true)) return
    val file = File(context.cacheDir, "update.apk")
    try {
      withContext(Dispatchers.IO) {
        download(release.apkUrl, file) { p -> _state.value = UpdateState.Downloading(release, p) }
      }
      _state.value = UpdateState.Installing(release)
      withContext(Dispatchers.IO) { install(file) }
    } catch (e: Exception) {
      DiagnosticLog.error("update to ${release.tag}", e)
      SelfUpdate.end(context)
      _state.value = UpdateState.Failed(e.message ?: e.javaClass.simpleName)
    } finally {
      file.delete()
      downloading.set(false)
    }
  }

  internal fun onInstallFailed(message: String) {
    _state.value = UpdateState.Failed(message)
  }

  private fun install(apk: File) {
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
      setAppPackageName(context.packageName)
      setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }
    val sessionId = installer.createSession(params)
    SelfUpdate.begin(context, sessionId)
    installer.openSession(sessionId).use { session ->
      session.openWrite("base.apk", 0, apk.length()).use { out ->
        apk.inputStream().use { it.copyTo(out) }
        session.fsync(out)
      }
      val intent = Intent(context, InstallResultReceiver::class.java)
      val pi = PendingIntent.getBroadcast(
        context, sessionId, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
      )
      session.commit(pi.intentSender)
    }
  }

  private fun notifyOnce(release: Release) {
    val notified = prefs.getString(KEY_NOTIFIED, null)?.let(AppVersion::parse)
    if (!_notify.value || (notified != null && notified >= release.version)) return
    if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    prefs.edit().putString(KEY_NOTIFIED, release.version.toString()).apply()
    val open = PendingIntent.getActivity(
      context, 0,
      Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_UPDATE),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val n = NotificationCompat.Builder(context, HaltNowApp.CHANNEL_UPDATES)
      .setSmallIcon(R.drawable.ic_stat_haltnow)
      .setContentTitle(context.getString(R.string.update_notification_title))
      .setContentText(context.getString(R.string.update_notification_text, release.tag))
      .setContentIntent(open)
      .setAutoCancel(true)
      .build()
    context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n)
  }

  private fun get(url: String): String {
    val request = Request.Builder()
      .url(url)
      .header("Accept", "application/vnd.github+json")
      .header("User-Agent", USER_AGENT)
      .build()
    http.newCall(request).execute().use { response ->
      if (response.code != 200) error("GitHub: HTTP ${response.code}")
      return response.body.string()
    }
  }

  /** GitHub serves release assets through a redirect: OkHttp follows it. */
  private fun download(url: String, to: File, progress: (Float) -> Unit) {
    val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
    downloadHttp.newCall(request).execute().use { response ->
      if (response.code != 200) error("Download: HTTP ${response.code}")
      val body = response.body
      val total = body.contentLength().takeIf { it > 0 }
      body.byteStream().use { input ->
        to.outputStream().use { out ->
          val buf = ByteArray(64 * 1024)
          var done = 0L
          while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            if (total != null) progress(done.toFloat() / total)
          }
        }
      }
    }
  }

  companion object {
    /** Must match the asset name the README download button points to. */
    const val APK_NAME = "HaltNow.apk"
    const val NOTIFICATION_ID = 100
    private const val USER_AGENT = "HaltNow-Updater"
    private const val KEY_LAST_CHECK = "last_check"
    private const val KEY_NOTIFIED = "notified_semver"
    private const val KEY_BETA = "beta"
    private const val KEY_NOTIFY = "notify"
    private const val KEY_SEEN_VERSION = "seen_version"
  }
}
