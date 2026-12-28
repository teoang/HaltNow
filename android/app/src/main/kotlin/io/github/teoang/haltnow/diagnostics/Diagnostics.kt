package io.github.teoang.haltnow.diagnostics

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.FileProvider
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Aliases
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockingNow
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.ZenRules
import io.github.teoang.haltnow.ui.startActivitySafely
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Diagnostic log as the user sees it: a light one that can stay on, and Diagnostic mode, which
 * records a problem with much more in it. It has no time limit: it goes on until the user stops or
 * pauses it, also after a restart of the phone. Meanwhile the user's own names are hidden in HaltNow ([Shown]).
 *
 * Everything is kept in device-protected storage, so it works before the first unlock too, and isn't
 * part of backups. Main thread only.
 */
class Diagnostics(private val app: HaltNowApp) {

  /** [lightBytes]: how much there is to share of the light log, in the part chosen with [setLightPart]. */
  data class Saved(val recordings: List<Recording> = emptyList(), val hasLight: Boolean = false, val lightBytes: Long = 0)

  /** The log Diagnostic mode is writing, until Stop. [resumedAt]: null while paused. [writtenMs]: how long it was on before. */
  data class Session(val startedAt: Long, val resumedAt: Long?, val writtenMs: Long = 0) {
    val isPaused get() = resumedAt == null
    fun length(now: Long): Long = writtenMs + (resumedAt?.let { (now - it).coerceAtLeast(0) } ?: 0)
  }

  private val storage = app.createDeviceProtectedStorageContext()
  private val prefs = storage.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
  private val handler = Handler(Looper.getMainLooper())

  private val _light = MutableStateFlow(prefs.getBoolean(KEY_LIGHT, false))
  val light: StateFlow<Boolean> = _light.asStateFlow()

  /** Null while Diagnostic mode is off. */
  private val _session = MutableStateFlow(
    prefs.getLong(KEY_RECORDING, 0).takeIf { it > 0 }?.let { at ->
      Session(at, prefs.getLong(KEY_RESUMED, at).takeIf { it > 0 }, prefs.getLong(KEY_WRITTEN, 0))
    },
  )
  val session: StateFlow<Session?> = _session.asStateFlow()

  /** On and not paused. */
  private val isWriting get() = _session.value?.isPaused == false

  /** The details on the screen, below the banner that is always there. */
  private val _details = MutableStateFlow(prefs.getBoolean(KEY_DETAILS, true))
  val details: StateFlow<Boolean> = _details.asStateFlow()

  private val _saved = MutableStateFlow(Saved())
  val saved: StateFlow<Saved> = _saved.asStateFlow()

  private var following: Job? = null
  private var watching: Job? = null
  private var blocking: BlockingNow? = null
  private var cleanedAt = 0L
  private var panel: DiagnosticPanel? = null
  private var shape: ScreenShape? = null
  private var passed: PassedLocations? = null
  private var phone: PhoneEvents? = null

  /** The first check of what is blocked is done, see [onBlocking]. */
  private val blocks = CompletableDeferred<Unit>()

  /**
   * After a restart HaltNow blocks first: here only a few saved values are read, and the rest waits
   * for the first check of the guard. Diagnostic mode must never give an app time to open, so also
   * no kotlinx.serialization here: getting it ready takes longer than everything else.
   */
  fun start() {
    val session = _session.value
    val wasWriting = isWriting
    if (session != null || _light.value) {
      prefs.getString(KEY_ALIASES, null)?.let { saved -> runCatching { Aliases.restore(aliasesOf(JSONObject(saved))) } }
    }
    val names = prefs.getString(KEY_NAMES, null)?.let { runCatching { namesOf(JSONObject(it)) }.getOrNull() }
    Shown.start(app.resources, wasWriting, names.orEmpty(), ::onNames)
    DiagnosticLog.open(_light.value, session?.startedAt, isPaused = !wasWriting) { File(storage.filesDir, "diagnostics") }
    app.scope.launch(Dispatchers.Main) {
      // Without the accessibility service there's nothing to wait for.
      withTimeoutOrNull(BLOCKS_WAIT_MS) { blocks.await() }
      // Also the block screen and Home, if an app was already open.
      delay(BLOCKS_AFTER_MS)
      refresh()
      if (DiagnosticLog.isOn) {
        learn(app.repository.state.value)
        val now = withContext(Dispatchers.Default) { setup() }
        DiagnosticLog.onFiles {
          DiagnosticLog.log("start") { (listOf("HaltNow started") + PhoneInfo.lines(app) + now + ends()).joinToString("\n") }
          if (wasWriting) DiagnosticLog.warn { PhoneInfo.whyStartedAgain(app) }
        }
      }
      follow()
      if (isWriting) watch()
      notifyNow()
      GuardService.isRunning.collect { onGuard(it) }
    }
  }

  /** The guard knows what is blocked, and blocks it. */
  fun onBlocking() {
    if (!blocks.complete(Unit)) return
    // On the main thread, so its own time is all the work done until now.
    DiagnosticLog.log("start") { "ready to block ${SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()} ms after HaltNow started, ${SystemClock.currentThreadTimeMillis()} ms of them working" }
  }

  fun setLight(on: Boolean) {
    if (on == _light.value) return
    prefs.edit().putBoolean(KEY_LIGHT, on).apply()
    _light.value = on
    if (on) learn(app.repository.state.value)
    DiagnosticLog.setLight(on)
    if (on) {
      val now = setup()
      DiagnosticLog.onFiles { DiagnosticLog.log("start") { (PhoneInfo.lines(app) + now + ends()).joinToString("\n") } }
    }
    follow()
    forgetNames()
    refresh()
  }

  /** Starts a new log, or goes on with the paused one. */
  fun play() {
    val before = _session.value
    if (before?.isPaused == false) return
    val at = System.currentTimeMillis()
    save(before?.copy(resumedAt = at) ?: Session(at, at))
    learn(app.repository.state.value)
    Shown.turn(true, keepNames = before != null)
    Shown.learn(app.repository.state.value)
    val now = setup()
    if (before == null) {
      DiagnosticLog.startRecording(at) { (PhoneInfo.lines(app) + now + ends()).joinToString("\n") + "\n" }
    } else {
      DiagnosticLog.resumeRecording(before.startedAt)
      DiagnosticLog.log("play") { (listOf("goes on after a pause") + now).joinToString("\n") }
    }
    follow()
    watch()
    onGuard(GuardService.running != null)
    notifyNow()
  }

  /** Nothing is written until [play], which goes on with the same log. */
  fun pause() {
    val s = _session.value?.takeIf { !it.isPaused } ?: return
    DiagnosticLog.log("pause") { "paused by the user" }
    save(s.copy(resumedAt = null, writtenMs = s.length(System.currentTimeMillis())))
    endWatching()
    DiagnosticLog.pauseRecording()
    Shown.turn(false, keepNames = true)
    follow()
    notifyNow()
  }

  fun stop() {
    val s = _session.value ?: return
    // What it was at the end too: a Mode that stayed on, a permission that went away.
    if (!s.isPaused) DiagnosticLog.log("end") { setup().joinToString("\n") }
    val at = System.currentTimeMillis()
    save(null)
    endWatching()
    DiagnosticLog.stopRecording(at, s.length(at)) { refresh() }
    // After it: the recording keeps the ones shown now.
    Shown.turn(false)
    follow()
    forgetNames()
    notifyNow()
  }

  /** At once: the phone may restart a moment later, which may be the problem. */
  private fun save(s: Session?) {
    prefs.edit().apply {
      if (s == null) remove(KEY_RECORDING).remove(KEY_RESUMED).remove(KEY_WRITTEN)
      else putLong(KEY_RECORDING, s.startedAt).putLong(KEY_RESUMED, s.resumedAt ?: 0).putLong(KEY_WRITTEN, s.writtenMs)
    }.commit()
    _session.value = s
  }

  private fun endWatching() {
    watching?.cancel()
    watching = null
    passed?.stop()
    passed = null
    showPanel()
  }

  fun setDetails(on: Boolean) {
    prefs.edit().putBoolean(KEY_DETAILS, on).apply()
    _details.value = on
    if (panel != null) showPanel()
  }

  fun delete(r: Recording) {
    DiagnosticLog.onFiles { it.delete(r) }
    refresh()
  }

  fun deleteLight() {
    DiagnosticLog.onFiles { it.deleteLight() }
    refresh()
  }

  /** All but the one being written. */
  fun deleteAll() {
    DiagnosticLog.onFiles { it.deleteAll() }
    refresh()
  }

  private var lightMinutes = LIGHT_STEP_MINUTES

  /** How much of the light log to share: a problem of today doesn't need two days. */
  fun setLightPart(minutes: Int) {
    lightMinutes = minutes
    refresh()
  }

  fun refresh() {
    val part = lightMinutes * MINUTE_MS
    DiagnosticLog.onFiles { files ->
      val now = System.currentTimeMillis()
      _saved.value = Saved(files.recordings(), files.lightBytes(now, now - LogFiles.HOURS * HOUR_MS) > 0, files.lightBytes(now, now - part))
    }
  }

  // ---- Names ----

  /** Numbers what is new in the rules, and keeps the numbers for when HaltNow starts again. */
  private fun learn(state: AppState) {
    Aliases.learn(state)
    val now = json(Aliases.saved())
    if (now != prefs.getString(KEY_ALIASES, null)) prefs.edit().putString(KEY_ALIASES, now).apply()
    Shown.learn(state)
  }

  /** [names]: the ones the user chose to show, which the recording has too. */
  private fun onNames(names: Map<String, String>) {
    prefs.edit().putString(KEY_NAMES, JSONObject(names).toString()).apply()
    DiagnosticLog.log("names") { "shown by the user: ${names.keys.ifEmpty { "none" }}" }
    DiagnosticLog.onFiles { it.setNames(names) }
  }

  private fun json(a: Aliases.Saved) = JSONObject()
    .put(PROFILES, JSONArray(a.profiles)).put(PLACES, JSONArray(a.places)).put(SITES, JSONArray(a.sites)).toString()

  private fun aliasesOf(o: JSONObject): Aliases.Saved {
    fun list(key: String) = o.optJSONArray(key)?.let { a -> List(a.length(), a::getString) }.orEmpty()
    return Aliases.Saved(list(PROFILES), list(PLACES), list(SITES))
  }

  private fun namesOf(o: JSONObject): Map<String, String> = o.keys().asSequence().associateWith(o::getString)

  /** Nobody can tell who "profile 1" was once nothing is being written. */
  private fun forgetNames() {
    if (_light.value || _session.value != null) return
    Aliases.clear()
    prefs.edit().remove(KEY_ALIASES).apply()
  }

  // ---- On the screen ----

  /** The panel and the shape of the screen need the accessibility service. */
  private fun onGuard(running: Boolean) {
    DiagnosticLog.log("service") { if (running) "accessibility service on" else "accessibility service off" }
    showPanel()
  }

  /** Again when the screen turns: the panel is as wide as it. Paused it stays, to go on from any app. */
  private fun showPanel() {
    val old = panel
    panel = null
    shape?.stop()
    shape = null
    val service = GuardService.running
    val s = _session.value
    if (service != null && s != null) {
      panel = DiagnosticPanel(service, s.isPaused, _details.value, onTurned = ::showPanel, onPause = ::pause, onPlay = ::play, onStop = ::stopAndOpen).also { it.show() }
      if (!s.isPaused) shape = ScreenShape(service).also { it.changed() }
    }
    // After the new one is there.
    old?.hide()
  }

  /** From the banner, in any app: the log is then ready to be shared. */
  private fun stopAndOpen() {
    stop()
    app.startActivitySafely(pageIntent(stop = false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  fun onWindowsChanged() {
    shape?.changed()
  }

  /** Something moved inside a window: another page of an app, or only a video. */
  fun onContentChanged() {
    shape?.contentChanged()
  }

  // ---- Notification ----

  private val notifications get() = app.getSystemService(NotificationManager::class.java)

  /** While there is a log to go on with, also paused: Pause and Play from any app, so HaltNow needn't be opened in the middle of a bug. */
  private fun notifyNow() {
    val s = _session.value ?: return notifications.cancel(NOTIFICATION)
    notifications.createNotificationChannel(
      NotificationChannel(CHANNEL, app.getString(R.string.diagnostic_mode), NotificationManager.IMPORTANCE_LOW),
    )
    val n = Notification.Builder(app, CHANNEL)
      .setSmallIcon(R.drawable.ic_ui_bug_report)
      .setContentTitle(app.getString(if (s.isPaused) R.string.diagnostic_mode_paused else R.string.diagnostic_mode_on))
      .setContentText(app.getString(if (s.isPaused) R.string.diagnostic_mode_paused_text else R.string.diagnostic_mode_on_text))
      .setContentIntent(page(stop = false))
      .setOngoing(!s.isPaused)
      .setWhen(System.currentTimeMillis().let { it - s.length(it) })
      .setShowWhen(!s.isPaused)
      .setUsesChronometer(!s.isPaused)
      .addAction(Notification.Action.Builder(null, app.getString(if (s.isPaused) R.string.recording_play else R.string.recording_pause), DiagnosticReceiver.intent(app, play = s.isPaused)).build())
      .addAction(Notification.Action.Builder(null, app.getString(R.string.recording_stop), page(stop = true)).build())
      .build()
    runCatching { notifications.notify(NOTIFICATION, n) }
  }

  /** Opens the page where the log can be shared, after turning Diagnostic mode off with [stop]. */
  private fun page(stop: Boolean) = PendingIntent.getActivity(
    app, if (stop) NOTIFICATION + 1 else NOTIFICATION, pageIntent(stop), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
  )

  private fun pageIntent(stop: Boolean) = Intent(app, MainActivity::class.java)
    .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_DIAGNOSTICS)
    .putExtra(MainActivity.EXTRA_STOP_RECORDING, stop)

  // ---- What is blocked ----

  /** Follows the rules and what is blocked while something is being written. */
  private fun follow() {
    val on = _light.value || isWriting
    if (on == (following != null)) return
    following?.cancel()
    following = null
    blocking = null
    phone?.stop()
    phone = if (on) PhoneEvents(app).also { it.start() } else null
    if (on) following = app.scope.launch(Dispatchers.Main) {
      // Not every time the usage is counted.
      launch { app.repository.state.map { it.profiles to it.unblocked }.distinctUntilChanged().collect { learn(app.repository.state.value) } }
      app.blocking.now.collect { now ->
        DiagnosticLog.log("rules") { DiagnosticText.blocking(blocking, now).joinToString("; ").ifEmpty { null } }
        blocking = now
      }
    }
  }

  /** What is older than two days goes also with the light log off, and the page never opened. */
  fun onScreenOn() {
    val now = System.currentTimeMillis()
    if (now - cleanedAt <= CLEAN_MS) return
    cleanedAt = now
    refresh()
  }

  // ---- Modes ----

  /** Android says nothing when a Mode doesn't do what it was asked, so they are read again and again. */
  private fun watch() {
    endWatching()
    val locations = PassedLocations(app).also { passed = it }
    watching = app.scope.launch(Dispatchers.Default) {
      var before = ""
      var aliveAt = -ALIVE_MS
      while (isActive) {
        if (SystemClock.uptimeMillis() - aliveAt >= ALIVE_MS) {
          aliveAt = SystemClock.uptimeMillis()
          DiagnosticLog.detail("alive") { PhoneInfo.alive(app) }
          locations.sync()
          phone?.soon()
        }
        val now = runCatching(::modes).getOrElse { "not known" }
        if (now != before) DiagnosticLog.detail("modes") { now }
        before = now
        DiagnosticLog.panel(PanelRow.MODES) { ZenRules.short(app, app.repository.state.value) }
        // This clock stops while the phone sleeps, and that's fine. Awake, HaltNow must always run.
        val start = SystemClock.uptimeMillis()
        delay(MODES_MS)
        val late = SystemClock.uptimeMillis() - start - MODES_MS
        if (late > STOPPED_MS) DiagnosticLog.warn { "HaltNow stood still for ${late / 1_000} s with the phone awake" }
      }
    }
  }

  /** What Do Not Disturb does now, by all the Modes together, and then each of HaltNow's. */
  private fun modes(): String {
    val nm = notifications
    val filter = when (nm.currentInterruptionFilter) {
      NotificationManager.INTERRUPTION_FILTER_ALL -> "everything gets through"
      NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "only priority gets through"
      NotificationManager.INTERRUPTION_FILTER_NONE -> "nothing gets through"
      NotificationManager.INTERRUPTION_FILTER_ALARMS -> "only alarms get through"
      else -> "not known"
    }
    val policy = if (nm.isNotificationPolicyAccessGranted) nm.consolidatedNotificationPolicy.toString().replace(POLICY_WORDS, "") else ""
    return "$filter $policy; HaltNow's: ${ZenRules.states(app, app.repository.state.value).ifEmpty { "none" }}"
  }

  /** A moment after asking Android to change Modes, whether it did. */
  fun checkModesSoon() {
    if (!DiagnosticLog.isOn) return
    handler.removeCallbacks(modesAfter)
    handler.postDelayed(modesAfter, 1_000)
  }

  private val modesAfter = Runnable {
    app.scope.launch(Dispatchers.Default) {
      val wrong = ZenRules.notObeying(app, app.repository.state.value)
      if (wrong.isEmpty()) DiagnosticLog.log("modes") { "a second later: ${modes()}" }
      else DiagnosticLog.warn { "a Mode did not obey: ${wrong.joinToString("; ")}. ${modes()}" }
    }
  }

  // ---- The setup ----

  private fun setup(): List<String> {
    val now = System.currentTimeMillis()
    val state = app.repository.state.value
    return listOf(
      // Never the name of the time zone, which is a place.
      "time ${DiagnosticText.time(now)}, UTC${ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(now))}",
      "accessibility service ${if (GuardService.running != null) "on" else "OFF"}, permissions ${PhoneInfo.permissions(app)}",
      "now ${DiagnosticText.blocking(null, app.blocking.now.value).ifEmpty { listOf("nothing blocks") }.joinToString("; ")}",
      "places ${runCatching { app.places.status() }.getOrDefault(emptyMap()).map { "${DiagnosticText.profile(state, it.key)} ${it.value}" }}",
      "tracking ${runCatching { app.places.inLog() }.getOrElse { "not known" }}",
      "Do Not Disturb: ${runCatching(::modes).getOrElse { "not known" }}",
    ) + DiagnosticText.rules(state, now) + DiagnosticText.usage(state, app.blocking.conditions())
  }

  /** Not on the main thread. */
  private fun ends() = PhoneInfo.starts(app) + PhoneInfo.exits(app)

  // ---- Sharing ----

  /** [share] with another app, or open it on this phone. */
  fun export(context: Context, scope: CoroutineScope, r: Recording, share: Boolean) =
    export(context, scope, share, { files -> fileName("diagnostic", r.startedAt, files.version(r)) }) { files, out -> files.writeRecording(r, out) }

  fun exportLight(context: Context, scope: CoroutineScope, minutes: Int, share: Boolean) {
    // The numbers are gone with the log off: they would start again, and not match.
    val now = if (_light.value) setup() else emptyList()
    export(context, scope, share, { fileName("light-${word(minutes)}", System.currentTimeMillis(), BuildConfig.VERSION_NAME) }) { files, out ->
      val at = System.currentTimeMillis()
      files.writeLight(at, at - minutes * MINUTE_MS, (PhoneInfo.lines(app) + now + ends()).joinToString("\n"), out)
    }
  }

  /** A copy, in the only folder other apps can be given a file from. To share it's compressed, as an email takes only 25 MB. */
  private fun export(
    context: Context,
    scope: CoroutineScope,
    share: Boolean,
    name: (LogFiles) -> String,
    write: (LogFiles, OutputStream) -> Unit,
  ) = DiagnosticLog.onFiles { files ->
    val dir = File(app.cacheDir, SHARED).apply { deleteRecursively(); mkdirs() }
    val text = name(files)
    val file = File(dir, if (share) text.removeSuffix(".txt") + ".zip" else text)
    file.outputStream().buffered().use { out ->
      if (share) ZipOutputStream(out).use { zip -> zip.putNextEntry(ZipEntry(text)); write(files, zip); zip.closeEntry() } else write(files, out)
    }
    val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
    val intent =
      if (share) Intent(Intent.ACTION_SEND).setType(ZIP).putExtra(Intent.EXTRA_STREAM, uri)
      else Intent(Intent.ACTION_VIEW).setDataAndType(uri, TEXT)
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(file.name, uri)
    scope.launch(Dispatchers.Main) {
      if (!context.startActivitySafely(if (share) Intent.createChooser(intent, null) else intent)) {
        Toast.makeText(context, R.string.log_no_app, Toast.LENGTH_LONG).show()
      }
    }
  }

  /** What helps to find the right one among many: "haltnow-0.2.24-diagnostic-2026-03-10-1715-Pixel-9.txt". */
  private fun fileName(kind: String, at: Long, version: String?) =
    listOfNotNull("haltnow", version, kind, stamp(at), Build.MODEL.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')).joinToString("-") + ".txt"

  /** "45m", "4h", "4h5m". */
  private fun word(minutes: Int) = "${minutes / 60}h".takeIf { minutes >= 60 }.orEmpty() + "${minutes % 60}m".takeIf { minutes % 60 > 0 }.orEmpty()

  private fun stamp(at: Long) = STAMP.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

  companion object {
    const val LIGHT_STEP_MINUTES = 5
    const val LIGHT_MAX_MINUTES = LogFiles.HOURS.toInt() * 60
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val MODES_MS = 1_000L
    private const val ALIVE_MS = 60_000L
    private const val STOPPED_MS = 5_000L
    private const val CLEAN_MS = HOUR_MS
    /** They only make its text long. */
    private val POLICY_WORDS = Regex("^NotificationManager\\.Policy|PRIORITY_CATEGORY_|PRIORITY_SENDERS_|SUPPRESSED_EFFECT_")
    private const val TEXT = "text/plain"
    private const val ZIP = "application/zip"
    private const val KEY_LIGHT = "light"
    private const val KEY_RECORDING = "recording"
    private const val KEY_RESUMED = "resumed"
    private const val KEY_WRITTEN = "written"
    private const val KEY_DETAILS = "details"
    private const val KEY_ALIASES = "aliases"
    private const val KEY_NAMES = "names"
    private const val PROFILES = "profiles"
    private const val PLACES = "places"
    private const val SITES = "sites"
    private const val BLOCKS_WAIT_MS = 15_000L
    private const val BLOCKS_AFTER_MS = 2_000L
    private const val SHARED = "diagnostics"
    private const val CHANNEL = "diagnostics"
    private const val NOTIFICATION = 310
    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
  }
}
