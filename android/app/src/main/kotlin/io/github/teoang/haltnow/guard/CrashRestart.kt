package io.github.teoang.haltnow.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import kotlin.concurrent.thread

/**
 * Brings HaltNow back right after a crash. Android restarts a crashed service later each time: half
 * an hour after the second crash close together, and until then nothing is blocked. An alarm starts
 * the process again, and Android then reconnects the accessibility service at once.
 */
object CrashRestart {

  /** Call it before any other crash handler is set: those run first, then this one. */
  fun install(context: Context) {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, e ->
      // Nothing here may keep the crash from being reported and ending the process.
      runCatching {
        if (GuardService.isEnabled(context)) {
          schedule(context, SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
          endSoon()
        }
      }
      runCatching {
        DiagnosticLog.error("CRASH on ${thread.name}", e)
        DiagnosticLog.flushNow()
      }
      previous?.uncaughtException(thread, e)
    }
  }

  private fun schedule(context: Context, uptimeMs: Long) {
    val am = context.getSystemService(AlarmManager::class.java)
    // A service and not a broadcast: after a few crashes close together Android drops broadcasts.
    val intent = PendingIntent.getForegroundService(
      context, 0, Intent(context, ProtectionService::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    // A crash soon after starting would likely repeat: it waits longer, not to crash in a loop.
    val at = SystemClock.elapsedRealtime() + if (uptimeMs < 10_000L) 30_000L else 2_000L
    if (am.canScheduleExactAlarms()) {
      am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent)
    } else {
      am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent)
    }
  }

  /**
   * With its "keeps stopping" dialog open Android leaves the crashed process there, stuck, and the
   * alarm would go to it. Ending it first leaves time to report the crash.
   */
  private fun endSoon() {
    thread(isDaemon = true) {
      Thread.sleep(1_000L)
      Process.killProcess(Process.myPid())
    }
  }
}
