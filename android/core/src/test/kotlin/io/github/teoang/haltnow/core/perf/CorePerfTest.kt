package io.github.teoang.haltnow.core.perf

import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.Limit
import io.github.teoang.haltnow.core.LimitKind
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.SetApp
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.TamperDetector
import io.github.teoang.haltnow.core.TamperVocab
import io.github.teoang.haltnow.core.TimeDelay
import io.github.teoang.haltnow.core.UsageCounter
import io.github.teoang.haltnow.core.UsageLedger
import io.github.teoang.haltnow.core.WindowSnap
import io.github.teoang.haltnow.core.cond
import org.junit.Test

/**
 * Hot paths. `decideApp` runs on every window change in the accessibility service, so it
 * must stay far below a frame (16 ms); the budgets keep it in the microseconds.
 */
class CorePerfTest {

  /** A heavy but realistic setup: 20 profiles, 150 apps each, limits and sites. */
  private val heavy: AppState = AppState(
    settings = Settings(delaySeconds = 3600),
    profiles = (0 until 20).map { i ->
      Profile(
        id = "p$i",
        name = "Profile $i",
        enabled = true,
        otherApps = if (i % 2 == 0) AppAccess.ALLOWED else AppAccess.BLOCKED,
        appRules = (0 until 150).associate {
          "com.example.app$it" to if (it < 10) AppRule.limited(30, null) else if (i % 2 == 0) AppRule.BLOCKED else AppRule.ALLOWED
        },
        sites = (0 until 50).map { "site$it.com" }.toSet(),
        days = (1..7).toSet(),
        windows = listOf(io.github.teoang.haltnow.core.TimeWindow(0, 0)),
      )
    },
  )
  private val c = cond("2026-12-09T10:00", UsageLedger())
  private val allowed = setOf("io.github.teoang.haltnow", "com.android.systemui")

  @Test fun decideApp() = PerfBudget.measure("core.decideApp.heavy", budgetMicros = 300.0) {
    BlockEngine.decideApp(heavy, "com.example.notlisted", c, allowed)
  }

  @Test fun decideSite() = PerfBudget.measure("core.decideSite.heavy", budgetMicros = 300.0) {
    BlockEngine.decideSite(heavy, "https://www.notlisted.org/page", c)
  }

  @Test fun submitChange() = PerfBudget.measure("core.timeDelay.submit.heavy", budgetMicros = 500.0) {
    TimeDelay.submit(heavy, SetApp("p0", "com.example.app1", false), c.now) { "x" }
  }

  @Test fun usageTick() = PerfBudget.measure("core.usage.addTime.heavy", budgetMicros = 500.0) {
    UsageCounter.addTime(heavy, UsageLedger(), "com.example.app1", 1000, c)
  }

  /** A big Settings page (300 texts) that is not critical: the common case on every event. */
  @Test fun tamperDetect() {
    val windows = listOf(
      WindowSnap(TamperDetector.SETTINGS, (0 until 300).map { "Item $it" } + "HaltNow"),
      WindowSnap("com.example.app1", (0 until 300).map { "Text $it" }),
    )
    val v = TamperVocab(label = "HaltNow")
    PerfBudget.measure("core.tamper.detect.heavy", budgetMicros = 2_000.0) {
      TamperDetector.detect(windows, v)
    }
  }

  @Test fun decodeState() {
    val json = StateCodec.encode(heavy)
    PerfBudget.measure("core.stateCodec.decode.heavy", budgetMicros = 20_000.0, warmup = 50, runs = 300) {
      StateCodec.decode(json)
    }
  }
}
