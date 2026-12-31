package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.WindowInsets
import android.view.WindowManager
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.guard.Guard.Companion.safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Which times the apps on screen show, and in which of their windows: the time left of a limit, or
 * today's time. [AppPills] writes them. Main thread only.
 */
internal class TimePills(
  private val service: AccessibilityService,
  private val app: HaltNowApp,
  /** The times changed by themselves: [show] them again. */
  private val onChanged: () -> Unit,
) {
  private val repo = app.repository
  private val handler = Handler(Looper.getMainLooper())
  private val surfaces = PillSurfaces(service)
  private val pills = AppPills(service, repo::now, surfaces::show)

  /** The windows of the apps that can have a pill. */
  private var places: List<PillPlace> = emptyList()
  /** When the time limit of each app in use runs out, if its time left is to be shown. */
  private var limitEndsAt: Map<String, Long> = emptyMap()
  /** The apps whose time today is shown, and when it would have started if used without a break. */
  private var usedApps: Set<String> = emptySet()
  private var usedSince: Map<String, Long> = emptyMap()

  val shown: List<AppPills.Shown> get() = pills.shown

  /** Finds the windows for the pills on [screen]. Returns whether they are others than before. */
  fun onScreen(screen: AppsOnScreen): Boolean {
    // While nothing better is known, the pills stay with the apps they were for.
    if (screen.windows.isEmpty() || (screen.unread && places.all { it.pkg in screen.packages })) return false
    val before = places
    val alwaysAllowed = app.installedApps.alwaysAllowed()
    places = PillPlace.of(screen.windows, before).filter { it.pkg !in alwaysAllowed }
    return places != before
  }

  /** When the limits to show run out, by app. */
  fun setLimits(endsAt: Map<String, Long>) { limitEndsAt = endsAt }

  fun clearLimits() = setLimits(emptyMap())

  /**
   * Today's time in [apps], for the time used pill. The number is the one of Statistics, not
   * of the limits: those count only while a profile is active. The pill then goes on by itself, and
   * is brought up to date every minute.
   */
  fun countUsedToday(apps: Set<String>) {
    if (apps != usedApps) {
      usedApps = apps
      val kept = usedSince.filterKeys { it in apps }
      if (kept != usedSince) {
        usedSince = kept
        onChanged()
      }
    }
    if (apps.isEmpty()) return
    app.scope.launch(Dispatchers.IO) {
      safe {
        val used = app.stats.usedToday(apps)
        val now = repo.now()
        handler.post {
          safe {
            // Read for the apps on screen then: others may be there now.
            if (apps == usedApps) {
              usedSince = used.mapValues { now - it.value }
              onChanged()
            }
          }
        }
      }
    }
  }

  /** Brings the pills up to date, or takes them away if [isHidden]. */
  fun show(state: AppState, isHidden: Boolean) =
    pills.sync(state.settings.theme, spots().map { if (isHidden) AppTimes(it) else AppTimes(it, limitEndsAt[it.pkg], usedSince[it.pkg]) })

  private fun spots(): List<PillSpot> {
    if (places.isEmpty()) return emptyList()
    val screen = service.getSystemService(WindowManager::class.java).maximumWindowMetrics
    val statusBar = screen.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
    return places.map { p ->
      val b = p.bounds
      // In the part on screen: a small half of split screen goes on past the edge.
      val centerX = (maxOf(0, b.left) + minOf(screen.bounds.width(), b.right)) / 2 - b.left
      PillSpot(p.pkg, p.window, b.width(), centerX, if (p.pip) 0 else maxOf(0, statusBar - b.top), p.pip)
    }
  }

  fun stop() {
    handler.removeCallbacksAndMessages(null)
    // A time still being read is for no app any more.
    usedApps = emptySet()
    usedSince = emptyMap()
    clearLimits()
    pills.sync(ThemeMode.SYSTEM, emptyList())
    surfaces.destroy()
  }
}
