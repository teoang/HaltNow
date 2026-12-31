package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.Leave
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.diagnostics.DiagnosticPanel
import io.github.teoang.haltnow.diagnostics.PanelRow
import io.github.teoang.haltnow.diagnostics.PhoneInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What [Guard] writes in the Diagnostic log, and what it has to remember for it. It never changes what is blocked. */
internal class GuardLog(private val service: AccessibilityService, private val app: HaltNowApp) {

  // ---- Events ----

  /** Events that come by the dozen are written a few times a second, with how many there were. */
  private val busyEvents = HashMap<String, Int>()
  private var busyWritten = 0L

  /** [e] came [at] this time, and was handled in [tookMs]. */
  fun onHandled(e: AccessibilityEvent, at: Long, tookMs: Long) {
    logEvent(e, at)
    if (tookMs >= SLOW_MS) DiagnosticLog.log("slow") { "$tookMs ms for ${AccessibilityEvent.eventTypeToString(e.eventType)} of ${e.packageName ?: "Android"}" }
    if (tookMs >= VERY_SLOW_MS) DiagnosticLog.warn { "HaltNow was busy for $tookMs ms with ${AccessibilityEvent.eventTypeToString(e.eventType)} of ${e.packageName ?: "Android"}" }
  }

  private fun logEvent(e: AccessibilityEvent, at: Long) {
    if (!DiagnosticLog.isRecording) return
    val type = AccessibilityEvent.eventTypeToString(e.eventType).removePrefix("TYPE_")
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> DiagnosticLog.detail("event", at) { "$type ${e.packageName} ${e.className} window ${e.windowId} changes ${e.contentChangeTypes}" }
      AccessibilityEvent.TYPE_WINDOWS_CHANGED -> DiagnosticLog.detail("event", at) { "$type window ${e.windowId} changes ${e.windowChanges}" }
      else -> {
        busyEvents.merge("$type ${e.packageName}", 1, Int::plus)
        app.diagnostics.onContentChanged()
        val now = SystemClock.uptimeMillis()
        if (now - busyWritten < BUSY_EVENTS_MS) return
        busyWritten = now
        DiagnosticLog.detail("event") { busyEvents.entries.joinToString { "${it.key} x${it.value}" } }
        busyEvents.clear()
        return
      }
    }
    app.diagnostics.onWindowsChanged()
  }

  // ---- Decisions ----

  /** The last decision written for each app: the light log has only the ones that change. */
  private val decided = HashMap<String, String>()

  /** Apps whose version is in the log already. */
  private val versionsLogged = HashSet<String>()

  /** The app of [top] came to the front. */
  fun onFront(top: AppWindow) {
    DiagnosticLog.log("app") { "in front: ${top.pkg}" }
    if (DiagnosticLog.isOn && versionsLogged.add(top.pkg)) {
      app.scope.launch(Dispatchers.IO) { DiagnosticLog.log("app") { "about ${PhoneInfo.about(app, top.pkg)}" } }
    }
    DiagnosticLog.panel(PanelRow.APP) { "${app.installedApps.label(top.pkg)}, ${top.pkg}" + if (top.pip) " (picture in picture)" else "" }
  }

  /** [pkg] is blocked for [reason], or allowed without one. */
  fun onDecision(state: AppState, pkg: String, reason: BlockReason?, c: Conditions, at: Long, isFront: Boolean) {
    if (!DiagnosticLog.isOn) return
    val text = if (reason == null) DiagnosticText.allowed(state, pkg, c) else "BLOCKED, ${DiagnosticText.reason(state, reason)}"
    // The time used goes on by itself: not another decision.
    val kind = text.replace(USED, "")
    if (decided.put(pkg, kind) != kind) DiagnosticLog.log("decide", at) { "$pkg: $text" } else DiagnosticLog.detail("decide", at) { "$pkg: $text (again)" }
    if (isFront || reason != null) DiagnosticLog.panel(PanelRow.RULE) { "${app.installedApps.label(pkg)}: $text" }
  }

  // ---- Leaving ----

  private var isLeaveLogged = false

  private class HomeAsked(val pkg: String, val at: Long)

  /** The last Home, until its app is gone. */
  private var homeAsked: HomeAsked? = null
  private var afterHome: Job? = null

  /** [asked] is about to be done, to leave [pkg]. */
  fun onLeave(pkg: String, asked: Leave) {
    DiagnosticLog.log("block") { "ask $asked" }
    isLeaveLogged = false
    DiagnosticLog.panel(PanelRow.DID) { if (asked == Leave.NONE) "open another page" else asked.name.lowercase() }
    if (asked == Leave.HOME && DiagnosticLog.isOn) checkAfterHome(pkg)
  }

  /** [leave] was asked [agoMs] ago already. Every event asks again: the light log has only the first. */
  fun onAlreadyAsked(leave: Leave, agoMs: Long) {
    val text = "$leave not asked, $agoMs ms after the last one"
    if (isLeaveLogged) DiagnosticLog.detail("block") { text } else DiagnosticLog.log("block") { text }
    isLeaveLogged = true
  }

  /** Only the apps in [packages] are on screen. */
  fun onScreen(packages: Set<String>) {
    homeAsked?.takeIf { it.pkg !in packages }?.let(::logHomeWorked)
  }

  /** Whether Home worked, behind the banner. Not on this thread: an app that is starting answers late. */
  private fun checkAfterHome(pkg: String) {
    afterHome?.cancel()
    val asked = HomeAsked(pkg, SystemClock.uptimeMillis())
    homeAsked = asked
    afterHome = app.scope.launch(Dispatchers.Main) {
      delay(AFTER_HOME_MS)
      val apps = withContext(Dispatchers.IO) {
        service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
          .mapNotNull { it.root?.packageName?.toString() }
      }
      if (homeAsked !== asked) return@launch
      if (pkg !in apps) return@launch logHomeWorked(asked)
      homeAsked = null
      val took = SystemClock.uptimeMillis() - asked.at
      DiagnosticLog.warn { "Home did not work: $took ms later $pkg is still on the screen" }
      DiagnosticLog.panel(PanelRow.DID) { "home ${DiagnosticPanel.ALERT} did not work" }
    }
  }

  private fun logHomeWorked(asked: HomeAsked) {
    homeAsked = null
    val took = SystemClock.uptimeMillis() - asked.at
    DiagnosticLog.log("block") { "$took ms after Home, ${asked.pkg} is gone" }
    DiagnosticLog.panel(PanelRow.DID) { "home, worked in $took ms" }
  }

  private companion object {
    const val SLOW_MS = 100L
    const val VERY_SLOW_MS = 500L
    const val BUSY_EVENTS_MS = 250L
    const val AFTER_HOME_MS = 700L
    val USED = Regex("""used \d+ min and \d+ opens, \d+ min in all""")
  }
}
