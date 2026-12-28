package io.github.teoang.haltnow.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

data class AppEntry(val packageName: String, val label: String)

/** Launchable apps and the packages that must never be blocked. */
class InstalledApps(private val context: Context) {

  private val pm: PackageManager get() = context.packageManager
  private val cacheLock = Any()
  private var cachedAlwaysAllowed: Set<String>? = null
  private var cachedAlwaysAllowedAt = 0L
  private var cachedBrowsers: Set<String>? = null
  private var cachedBrowsersAt = 0L
  private var cachedLauncher: String? = null
  private var cachedLauncherAt = 0L
  private var cachedLaunchable: List<AppEntry>? = null
  private var cachedLaunchableAt = 0L
  private var cachedLabels: Set<String>? = null

  /** Clears cached package sets (e.g. when apps are installed, removed, or changed). */
  fun invalidate() = synchronized(cacheLock) {
    cachedAlwaysAllowed = null
    cachedAlwaysAllowedAt = 0L
    cachedBrowsers = null
    cachedBrowsersAt = 0L
    cachedLauncher = null
    cachedLauncherAt = 0L
    cachedLaunchable = null
    cachedLaunchableAt = 0L
    cachedLabels = null
  }

  /** Apps with a launcher icon, HaltNow excluded, sorted by name. */
  fun launchable(): List<AppEntry> {
    val now = SystemClock.elapsedRealtime()
    synchronized(cacheLock) {
      val cached = cachedLaunchable
      if (cached != null && now - cachedLaunchableAt < CACHE_TTL_MS) return cached
    }
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val computed = pm.queryIntentActivities(intent, 0)
      .map { it.activityInfo.packageName }
      .distinct()
      .filter { it != context.packageName }
      .map { AppEntry(it, label(it)) }
      .sortedBy { it.label.lowercase() }
    synchronized(cacheLock) {
      cachedLaunchable = computed
      cachedLaunchableAt = now
    }
    return computed
  }

  /** The names of all apps, also without a launcher icon. Slow the first time: there are hundreds. */
  fun labels(): Set<String> {
    synchronized(cacheLock) { cachedLabels }?.let { return it }
    val computed = pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
      .filter { it.enabled }
      .mapTo(HashSet()) { pm.getApplicationLabel(it).toString() }
    synchronized(cacheLock) { cachedLabels = computed }
    return computed
  }

  /** Packages with a launcher icon, HaltNow included (cheap: no labels). */
  /**
   * Both direct-boot flags: before the first unlock after a reboot, Android otherwise returns only
   * direct-boot-aware apps, and every other app would later look newly installed.
   */
  fun launchablePackages(): Set<String> =
    pm.queryIntentActivities(
      Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
      PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE,
    )
      .map { it.activityInfo.packageName }
      .toSet()

  fun label(packageName: String): String = try {
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
  } catch (_: PackageManager.NameNotFoundException) {
    packageName
  }

  fun icon(packageName: String): Drawable? = try {
    pm.getApplicationIcon(packageName)
  } catch (_: PackageManager.NameNotFoundException) {
    null
  }

  fun defaultLauncher(): String? {
    val now = SystemClock.elapsedRealtime()
    synchronized(cacheLock) {
      if (cachedLauncherAt != 0L && now - cachedLauncherAt < CACHE_TTL_MS) return cachedLauncher
    }
    val computed = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
    synchronized(cacheLock) {
      cachedLauncher = computed
      cachedLauncherAt = now
    }
    return computed
  }

  fun defaultDialer(): String? = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage

  fun defaultSms(): String? = Telephony.Sms.getDefaultSmsPackage(context)

  fun keyboards(): Set<String> =
    context.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.map { it.packageName }?.toSet()
      ?: emptySet()

  /**
   * Never blocked: HaltNow, System UI, the launcher, the dialer (emergency calls), keyboards,
   * the system's own permission and settings surfaces (anti-tampering handles those), and
   * [systemHelpers]. Cached for [CACHE_TTL_MS] and cleared via [invalidate].
   */
  fun alwaysAllowed(): Set<String> {
    val now = SystemClock.elapsedRealtime()
    synchronized(cacheLock) {
      val cached = cachedAlwaysAllowed
      if (cached != null && now - cachedAlwaysAllowedAt < CACHE_TTL_MS) return cached
    }
    val computed = buildSet {
      add(context.packageName)
      add("android")
      add("com.android.systemui")
      add("com.android.settings")
      add("com.google.android.permissioncontroller")
      add("com.android.permissioncontroller")
      add("com.android.emergency")
      add("com.google.android.apps.safetyhub")
      defaultLauncher()?.let(::add)
      defaultDialer()?.let(::add)
      addAll(keyboards())
      addAll(systemHelpers())
    }
    synchronized(cacheLock) {
      cachedAlwaysAllowed = computed
      cachedAlwaysAllowedAt = SystemClock.elapsedRealtime()
    }
    return computed
  }

  /**
   * System components without a launcher icon: the share sheet, the photo and file pickers,
   * Samsung's "Personal data intelligence". They only show up on top of another app, and
   * blocking them made the allowed app underneath unusable. Apps the user installed are left
   * out, also with a hidden icon.
   */
  fun systemHelpers(): Set<String> {
    val launchable = launchablePackages()
    val system = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
    return pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
      .filter { it.flags and system != 0 }
      .map { it.packageName }
      .filterNot { it in launchable }
      .toSet()
  }

  /** Default allowlist for Dumbphone mode: calls, messages and maps. */
  fun quickBlockAllowlist(): Set<String> = buildSet {
    defaultDialer()?.let(::add)
    defaultSms()?.let(::add)
    if (isInstalled(MAPS)) add(MAPS)
  }

  /** Installed apps that open any web link: browsers, supported or not. Cached for [CACHE_TTL_MS]. */
  fun browsers(): Set<String> {
    val now = SystemClock.elapsedRealtime()
    synchronized(cacheLock) {
      val cached = cachedBrowsers
      if (cached != null && now - cachedBrowsersAt < CACHE_TTL_MS) return cached
    }
    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com/"))
      .addCategory(Intent.CATEGORY_BROWSABLE)
    val computed = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
      .map { it.activityInfo.packageName }
      .filter { it != context.packageName }
      .toSet()
    synchronized(cacheLock) {
      cachedBrowsers = computed
      cachedBrowsersAt = SystemClock.elapsedRealtime()
    }
    return computed
  }

  fun isInstalled(packageName: String) = try {
    pm.getPackageInfo(packageName, 0); true
  } catch (_: PackageManager.NameNotFoundException) {
    false
  }

  companion object {
    const val MAPS = "com.google.android.apps.maps"
    private const val CACHE_TTL_MS = 5 * 60_000L
  }
}
