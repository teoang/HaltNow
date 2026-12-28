package io.github.teoang.haltnow.diagnostics

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.ApplicationExitInfo
import android.app.ApplicationStartInfo
import android.app.KeyguardManager
import android.app.UiModeManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.guard.PermissionCheck

/** What the phone is like, for the top of a log. Nothing that tells whose it is: no serial number, account or phone number. */
internal object PhoneInfo {

  fun lines(app: HaltNowApp): List<String> = listOf<() -> String>(
    { "HaltNow ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) from ${app.packageManager.getInstallSourceInfo(app.packageName).installingPackageName ?: "a file"}" },
    { "phone ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}${skin()}, ${Build.DISPLAY}, patch ${Build.VERSION.SECURITY_PATCH}" },
    { own(app) },
    { "screen ${screen(app)}, now ${mainDisplay(app).refreshRate.toInt()} Hz" },
    { memory(app) },
    { "power ${power(app)}" },
    { "settings ${settings(app)}" },
    { "lock ${lock(app)}" },
    { "default apps ${defaults(app)}" },
    { "other apps ${otherApps(app)}" },
    { "versions ${system(app)}" },
    { supported(app) },
  ).map { line -> runCatching(line).getOrElse { "(not known: ${it.javaClass.simpleName})" } }

  /** What can change while a log goes on, see [PhoneEvents]. Nothing that changes by itself all the time. */
  fun state(app: HaltNowApp): Map<String, String> = mapOf<String, () -> String>(
    "screen" to { screen(app) },
    "power" to { power(app) },
    "settings" to { settings(app) },
    "lock" to { lock(app) },
    "default apps" to { defaults(app) },
    "other apps" to { otherApps(app) },
    "versions" to { system(app) },
    "permissions" to { permissions(app) },
  ).mapValues { (_, read) -> runCatching(read).getOrDefault("not known") }

  fun permissions(app: Context): String = runCatching { PermissionCheck.granted(app).toString() }.getOrDefault("not known")

  /** HaltNow itself: a new installation, an update, and what Android lets it do. */
  private fun own(app: HaltNowApp): String {
    val info = app.packageManager.getPackageInfo(app.packageName, 0)
    val alarms = app.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    return "HaltNow installed ${DiagnosticText.time(info.firstInstallTime)}, updated ${DiagnosticText.time(info.lastUpdateTime)}, exact alarms $alarms, " +
      "beta updates ${app.updater.beta.value}, tells about updates ${app.updater.notify.value}"
  }

  /** The maker's own version of Android, which is what often changes how things work. */
  private fun skin(): String {
    // 170500 is One UI 8.5.
    val oneUi = runCatching { Build.VERSION::class.java.getField("SEM_PLATFORM_INT").getInt(null) - 90_000 }.getOrNull() ?: return ""
    return ", One UI ${oneUi / 10_000}.${oneUi % 10_000 / 100}"
  }

  private fun mainDisplay(app: Context) = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

  private fun screen(app: Context): String {
    val display = mainDisplay(app)
    val c = app.resources.configuration
    val dark = c.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val navigation = Resources.getSystem().getIdentifier("config_navBarInteractionMode", "integer", "android")
      .takeIf { it != 0 }?.let { listOf("3 buttons", "2 buttons", "gestures").getOrNull(Resources.getSystem().getInteger(it)) }
    return "${display.mode.physicalWidth}x${display.mode.physicalHeight}, ${c.screenWidthDp}x${c.screenHeightDp} dp, turned ${display.rotation * 90}°, " +
      "displays ${app.getSystemService(DisplayManager::class.java).displays.size}, density ${c.densityDpi}, text x${c.fontScale}, dark theme $dark, navigation ${navigation ?: "not known"}, language ${c.locales[0].toLanguageTag()}, " +
      "animations x${Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)}"
  }

  private fun memory(app: Context): String {
    val m = ActivityManager.MemoryInfo().also(app.getSystemService(ActivityManager::class.java)::getMemoryInfo)
    return "memory ${m.availMem / MB} of ${m.totalMem / MB} MB free${if (m.lowMemory) " (LOW)" else ""}, storage ${app.filesDir.usableSpace / MB} MB free, " +
      "phone on for ${SystemClock.elapsedRealtime() / 60_000} min, users and profiles ${app.getSystemService(UserManager::class.java).userProfiles.size}"
  }

  private fun power(app: Context): String {
    val pm = app.getSystemService(PowerManager::class.java)
    return "power save ${pm.isPowerSaveMode}, battery not optimised ${pm.isIgnoringBatteryOptimizations(app.packageName)}, " +
      "background restricted ${app.getSystemService(ActivityManager::class.java).isBackgroundRestricted}, " +
      "standby bucket ${app.getSystemService(UsageStatsManager::class.java).appStandbyBucket}"
  }

  /** Android's own settings that change what HaltNow can do, or that look like something it did. */
  private fun settings(app: Context): String {
    val location = app.getSystemService(LocationManager::class.java)
    val cr = app.contentResolver
    fun on(name: String, read: () -> Int): String {
      // Not there at all while nobody has ever changed it.
      val value = try { if (read() != 0) "on" else "off" } catch (_: Settings.SettingNotFoundException) { "off, never changed" } catch (_: SecurityException) { "not known" }
      return "$name $value"
    }
    return listOf(
      "location ${if (location.isLocationEnabled) "on" else "off"} with ${location.getProviders(true).sorted().joinToString("+")}",
      on("airplane mode") { Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON) },
      on("Wi-Fi") { Settings.Global.getInt(cr, Settings.Global.WIFI_ON) },
      on("automatic time") { Settings.Global.getInt(cr, Settings.Global.AUTO_TIME) },
      on("automatic time zone") { Settings.Global.getInt(cr, Settings.Global.AUTO_TIME_ZONE) },
      on("auto-rotate") { Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION) },
      on("developer options") { Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) },
      on("USB debugging") { Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED) },
      // Grayscale from here isn't a Mode's.
      on("color correction") { Settings.Secure.getInt(cr, "accessibility_display_daltonizer_enabled") },
      on("extra dim") { Settings.Secure.getInt(cr, "reduce_bright_colors_activated") },
      "night mode ${app.getSystemService(UiModeManager::class.java).nightMode}",
      "ringer ${ringer(app.getSystemService(AudioManager::class.java).ringerMode)}",
    ).joinToString(", ")
  }

  fun ringer(mode: Int) = when (mode) {
    AudioManager.RINGER_MODE_NORMAL -> "normal"
    AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
    AudioManager.RINGER_MODE_SILENT -> "silent"
    else -> "$mode"
  }

  private fun lock(app: Context): String {
    val keyguard = app.getSystemService(KeyguardManager::class.java)
    return "locked ${keyguard.isKeyguardLocked}, has a PIN or similar ${keyguard.isDeviceSecure}, " +
      "unlocked since the restart ${app.getSystemService(UserManager::class.java).isUserUnlocked}"
  }

  /** The launcher, the phone app and the keyboards are never blocked: another one can suddenly be. */
  private fun defaults(app: HaltNowApp): String {
    val apps = app.installedApps
    val assistant = Settings.Secure.getString(app.contentResolver, "assistant")?.substringBefore('/')
    val keyboard = Settings.Secure.getString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
    val browser = app.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    return "launcher ${withVersion(app, apps.defaultLauncher())}, browser ${withVersion(app, browser)}, phone ${apps.defaultDialer()}, " +
      "messages ${apps.defaultSms()}, assistant $assistant, keyboard $keyboard, keyboards on ${apps.keyboards().sorted()}"
  }

  /** The parts of Android HaltNow relies on. They are updated by themselves. */
  private fun system(app: Context): String =
    SYSTEM.mapNotNull { pkg -> withVersion(app, pkg).takeIf { it != pkg } }.joinToString(", ")

  /** Other apps that can get in HaltNow's way. */
  private fun otherApps(app: HaltNowApp): String {
    val services = app.getSystemService(AccessibilityManager::class.java)
      .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
      .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }.filter { it != app.packageName }.distinct()
    val listeners = NotificationManagerCompat.getEnabledListenerPackages(app) - app.packageName
    return "accessibility services ${services.sorted()}, apps that read notifications ${listeners.sorted()}"
  }

  /** The browsers and the apps with sections: what stops working when one of them is updated. */
  private fun supported(app: HaltNowApp): String {
    val sections = SectionCatalog.all.flatMap { it.app.packages }.distinct().filter { runCatching { app.packageManager.getPackageInfo(it, 0) }.isSuccess }
    return "browsers ${app.installedApps.browsers().sorted().map { about(app, it) }}, apps with sections ${sections.map { about(app, it) }}"
  }

  /** Its version, where it comes from, and for a browser whether HaltNow can read its address bar. */
  fun about(app: HaltNowApp, pkg: String): String {
    val from = runCatching { app.packageManager.getInstallSourceInfo(pkg).installingPackageName }.getOrNull() ?: "a file"
    val browser = when (pkg) {
      !in app.installedApps.browsers() -> ""
      in Browsers.supported -> ", a browser, address bar known"
      else -> ", a browser, address bar NOT known"
    }
    val category = Categories.byPackage[pkg]?.let { ", category $it" }.orEmpty()
    val state = runCatching { app.packageManager.getPackageInfo(pkg, 0) }.getOrNull()?.let { ", updated ${DiagnosticText.time(it.lastUpdateTime)}" }.orEmpty()
    return "${withVersion(app, pkg)} from $from$state$browser$category"
  }

  /** Once a minute: how the phone and HaltNow are doing. Not on the main thread. */
  fun alive(app: HaltNowApp): String {
    val pm = app.getSystemService(PowerManager::class.java)
    val battery = app.getSystemService(BatteryManager::class.java)
    val m = ActivityManager.MemoryInfo().also(app.getSystemService(ActivityManager::class.java)::getMemoryInfo)
    val own = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } + Debug.getNativeHeapAllocatedSize()
    return "battery ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (battery.isCharging) " charging" else ""}, " +
      "power save ${pm.isPowerSaveMode}, asleep ${pm.isDeviceIdleMode}, heat ${pm.currentThermalStatus} of 6, " +
      "memory ${m.availMem / MB} MB free, HaltNow uses ${own / MB} MB and used the processor for ${Process.getElapsedCpuTime() / 1_000} s since it started"
  }

  fun withVersion(context: Context, pkg: String?): String {
    val version = pkg?.let { runCatching { context.packageManager.getPackageInfo(it, 0).versionName }.getOrNull() }
    return if (version == null) "$pkg" else "$pkg $version"
  }

  /** Why Android or a crash ended HaltNow lately, newest first. Not on the main thread. */
  fun exits(app: Context): List<String> = runCatching {
    app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 8).map { e ->
      "HaltNow ended ${DiagnosticText.time(e.timestamp)}: ${why(e)}" + if (e.reason == ApplicationExitInfo.REASON_ANR) stuckAt(e) else ""
    }
  }.getOrDefault(emptyList())

  /** What made Android start HaltNow the last times, newest first: the phone, the user, an alarm. */
  fun starts(app: Context): List<String> = runCatching {
    app.getSystemService(ActivityManager::class.java).getHistoricalProcessStartReasons(3).map { s ->
      "HaltNow was started by ${START_REASONS[s.reason] ?: "reason ${s.reason}"}${if (s.wasForceStopped()) ", after a force stop" else ""}"
    }
  }.getOrDefault(emptyList())

  /** In the middle of a recording. */
  fun whyStartedAgain(app: Context): String {
    val phoneStarted = System.currentTimeMillis() - SystemClock.elapsedRealtime()
    val last = runCatching { app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() }.getOrNull()
    return when {
      last != null && last.timestamp > phoneStarted -> "HaltNow ended ${DiagnosticText.time(last.timestamp)} and started again: ${why(last)}"
      SystemClock.elapsedRealtime() < JUST_STARTED_MS -> "the phone was restarted"
      else -> "HaltNow ended and started again: the phone doesn't say why"
    }
  }

  private fun why(e: ApplicationExitInfo): String = when (e.reason) {
    ApplicationExitInfo.REASON_ANR -> "not responding"
    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "stopped by the user"
    ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "updated"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too much"
    ApplicationExitInfo.REASON_FREEZER -> "frozen by Android"
    ApplicationExitInfo.REASON_SIGNALED -> "killed, signal ${e.status}"
    ApplicationExitInfo.REASON_EXIT_SELF -> "by itself"
    ApplicationExitInfo.REASON_OTHER -> "by the system"
    else -> "reason ${e.reason}"
  }

  /** What the main thread was doing: only names of HaltNow's and Android's own code. */
  private fun stuckAt(e: ApplicationExitInfo): String = runCatching {
    e.traceInputStream?.bufferedReader()?.useLines { lines ->
      lines.dropWhile { !it.startsWith("\"main\"") }.drop(1).takeWhile { it.isNotBlank() }
        .filter { it.trimStart().startsWith("at ") }.take(25).joinToString("") { "\n    ${it.trim()}" }
    }
  }.getOrNull().orEmpty()

  private val START_REASONS = mapOf(
    ApplicationStartInfo.START_REASON_ALARM to "an alarm",
    ApplicationStartInfo.START_REASON_BACKUP to "a backup",
    ApplicationStartInfo.START_REASON_BOOT_COMPLETE to "the phone starting",
    ApplicationStartInfo.START_REASON_BROADCAST to "a broadcast",
    ApplicationStartInfo.START_REASON_CONTENT_PROVIDER to "a provider",
    ApplicationStartInfo.START_REASON_JOB to "a job",
    ApplicationStartInfo.START_REASON_LAUNCHER to "its icon",
    ApplicationStartInfo.START_REASON_LAUNCHER_RECENTS to "Recents",
    ApplicationStartInfo.START_REASON_OTHER to "something else",
    ApplicationStartInfo.START_REASON_PUSH to "a push message",
    ApplicationStartInfo.START_REASON_SERVICE to "a service",
    ApplicationStartInfo.START_REASON_START_ACTIVITY to "an activity",
  )

  private val SYSTEM = listOf(
    "com.google.android.gms", "com.google.android.webview", "com.android.settings", "com.android.systemui",
    "com.google.android.permissioncontroller", "com.google.android.packageinstaller",
  )
  private const val MB = 1_000_000L
  private const val JUST_STARTED_MS = 10 * 60_000L
}
