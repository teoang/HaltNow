package io.github.teoang.haltnow.telemetry

import android.content.Context
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.core.SetStrictMode
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetUninstallUnlocked
import io.github.teoang.haltnow.core.SetVacation

/**
 * "Help improve HaltNow" (SPEC §6): crash reports and which features are used, through
 * Firebase. Opt-in and off by default.
 *
 * While off, Firebase isn't even initialized (its auto-start provider is removed from the
 * manifest), so nothing is collected or sent, not even anonymously. Events carry only feature
 * names and numbers: never names of apps, websites, places or rules.
 */
object Telemetry {

  @Volatile private var analytics: FirebaseAnalytics? = null

  /** Applies the user's choice. Called at startup and whenever the setting changes. */
  fun apply(context: Context, enabled: Boolean) {
    val app = context.applicationContext
    if (enabled) {
      // Dev builds have no Firebase config: initializeApp returns null and nothing starts.
      if (FirebaseApp.getApps(app).isEmpty() && FirebaseApp.initializeApp(app) == null) return
      FirebaseCrashlytics.getInstance().apply {
        isCrashlyticsCollectionEnabled = true
        setCustomKey("version", BuildConfig.VERSION_NAME)
      }
      analytics = FirebaseAnalytics.getInstance(app).apply { setAnalyticsCollectionEnabled(true) }
    } else {
      analytics = null
      // Only touch Firebase if the user had turned it on earlier in this process.
      if (FirebaseApp.getApps(app).isEmpty()) return
      FirebaseCrashlytics.getInstance().apply {
        isCrashlyticsCollectionEnabled = false
        deleteUnsentReports()
      }
      FirebaseAnalytics.getInstance(app).apply {
        setAnalyticsCollectionEnabled(false)
        resetAnalyticsData()
      }
    }
  }

  fun event(name: String, vararg params: Pair<String, Long>) {
    val a = analytics ?: return
    a.logEvent(name, Bundle().apply { params.forEach { (k, v) -> putLong(k, v) } })
  }

  /** Screen names are fixed app screens ("Home", "Settings"…), never user content. */
  fun screen(name: String) {
    val a = analytics ?: return
    a.logEvent(
      FirebaseAnalytics.Event.SCREEN_VIEW,
      Bundle().apply {
        putString(FirebaseAnalytics.Param.SCREEN_NAME, name)
        putString(FirebaseAnalytics.Param.SCREEN_CLASS, name)
      },
    )
  }

  /** Feature usage derived from submitted changes. Only the kind of change is sent. */
  fun changes(changes: List<Change>, queued: Int) {
    if (analytics == null) return
    for (c in changes) when (c) {
      is CreateProfile -> event("profile_created")
      is DeleteProfile -> event("profile_deleted")
      is SetDelay -> event("delay_changed", "seconds" to c.seconds)
      is SetStrictMode -> event("strict_mode_changed", "on" to if (c.on) 1L else 0L)
      is FinishOnboarding -> event("onboarding_finished")
      is SetPreventBypasses -> event("prevent_bypasses_changed", "on" to if (c.on) 1L else 0L)
      is SetQuickBlockEnd -> event("quick_block_changed")
      is SetVacation -> event("vacation_changed", "on" to if (c.vacation != null) 1L else 0L)
      is SetUninstallUnlocked -> event("uninstall_requested", "on" to if (c.unlocked) 1L else 0L)
      else -> {}
    }
    if (queued > 0) event("changes_queued", "count" to queued.toLong())
  }
}
