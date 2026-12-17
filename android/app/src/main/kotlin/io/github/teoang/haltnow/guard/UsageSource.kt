package io.github.teoang.haltnow.guard

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import io.github.teoang.haltnow.core.AppEvent

/**
 * Today's activity events from Android's usage statistics (#59). Read incrementally: each call
 * asks only for what happened since the last one, and starts over when the day changes.
 */
class UsageSource(context: Context) {

  private val usm = context.getSystemService(UsageStatsManager::class.java)
  private var from = 0L
  private var readUntil = 0L
  private val events = ArrayList<AppEvent>()
  private val unlockTimes = ArrayList<Long>()

  /** When the phone was unlocked since the day start of the last [events] call. */
  val unlocks: List<Long> get() = unlockTimes

  /** Events since [dayStart], up to [now]. */
  fun events(dayStart: Long, now: Long): List<AppEvent> {
    if (dayStart != from || now < readUntil) {
      from = dayStart
      readUntil = dayStart
      events.clear()
      unlockTimes.clear()
    }
    // Events can be written a little late: read again the last seconds and skip duplicates.
    val start = maxOf(from, readUntil - OVERLAP_MS)
    val seen = events.filter { it.time >= start }.toHashSet()
    val seenUnlocks = unlockTimes.filter { it >= start }.toHashSet()
    val q = usm.queryEvents(start, now)
    val e = UsageEvents.Event()
    while (q.hasNextEvent()) {
      q.getNextEvent(e)
      val resumed = when (e.eventType) {
        UsageEvents.Event.ACTIVITY_RESUMED -> true
        UsageEvents.Event.ACTIVITY_PAUSED -> false
        UsageEvents.Event.KEYGUARD_HIDDEN -> {
          if (seenUnlocks.add(e.timeStamp)) unlockTimes += e.timeStamp
          continue
        }
        else -> continue
      }
      val ev = AppEvent(e.timeStamp, e.packageName, e.className.orEmpty(), resumed)
      if (ev !in seen) events += ev
    }
    readUntil = now
    return events
  }

  private companion object {
    const val OVERLAP_MS = 5_000L
  }
}
