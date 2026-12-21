package io.github.teoang.haltnow.guard

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.UserManager
import io.github.teoang.haltnow.core.AppEvent
import io.github.teoang.haltnow.core.DeviceEvent

/**
 * Today's activity events from Android's usage statistics (#59). Read incrementally: each call
 * asks only for what happened since the last event read, and starts over when the day changes.
 */
class UsageSource(context: Context) {

  private val usm = context.getSystemService(UsageStatsManager::class.java)
  private val users = context.getSystemService(UserManager::class.java)
  private var from = 0L
  private var readUntil = 0L
  private val events = ArrayList<AppEvent>()
  private val unlockTimes = ArrayList<Long>()

  /** When the phone was unlocked since the day start of the last [events] call. */
  val unlocks: List<Long> get() = unlockTimes

  /**
   * Events since [dayStart], up to [now]. Also the last hours before [dayStart], so an app
   * already in front then is seen coming to it.
   */
  fun events(dayStart: Long, now: Long): List<AppEvent> {
    if (dayStart != from || now < readUntil) {
      from = dayStart
      readUntil = dayStart - LOOKBACK_MS
      events.clear()
      unlockTimes.clear()
    }
    // Before the first unlock after a reboot Android has no events to give.
    if (!users.isUserUnlocked) return events
    // Events can be written a little late: read again the last seconds and skip duplicates.
    val start = readUntil - OVERLAP_MS
    val q = usm.queryEvents(start, now)
    if (!q.hasNextEvent()) return events
    val seen = HashSet<AppEvent>()
    for (ev in events) if (ev.time >= start) seen += ev
    val seenUnlocks = HashSet<Long>()
    for (t in unlockTimes) if (t >= start) seenUnlocks += t
    val e = UsageEvents.Event()
    var latest = readUntil
    while (q.hasNextEvent()) {
      q.getNextEvent(e)
      latest = maxOf(latest, e.timeStamp)
      val ev = when (e.eventType) {
        UsageEvents.Event.ACTIVITY_RESUMED -> AppEvent(e.timeStamp, e.packageName, e.className.orEmpty(), true)
        UsageEvents.Event.ACTIVITY_PAUSED -> AppEvent(e.timeStamp, e.packageName, e.className.orEmpty(), false)
        UsageEvents.Event.ACTIVITY_STOPPED -> AppEvent(e.timeStamp, e.packageName, e.className.orEmpty(), false, stopped = true)
        UsageEvents.Event.SCREEN_INTERACTIVE -> AppEvent.device(e.timeStamp, DeviceEvent.SCREEN_ON)
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> AppEvent.device(e.timeStamp, DeviceEvent.SCREEN_OFF)
        UsageEvents.Event.KEYGUARD_SHOWN -> AppEvent.device(e.timeStamp, DeviceEvent.LOCKED)
        UsageEvents.Event.DEVICE_SHUTDOWN -> AppEvent.device(e.timeStamp, DeviceEvent.SHUTDOWN)
        UsageEvents.Event.DEVICE_STARTUP -> AppEvent.device(e.timeStamp, DeviceEvent.STARTUP)
        UsageEvents.Event.KEYGUARD_HIDDEN -> {
          if (e.timeStamp >= from && seenUnlocks.add(e.timeStamp)) unlockTimes += e.timeStamp
          AppEvent.device(e.timeStamp, DeviceEvent.UNLOCKED)
        }
        else -> continue
      }
      if (seen.add(ev)) events += ev
    }
    // Only up to the last event Android gave: what an empty or late answer missed is asked again
    // next time instead of being skipped for good.
    readUntil = minOf(latest, now)
    return events
  }

  private companion object {
    const val OVERLAP_MS = 5_000L
    const val LOOKBACK_MS = 3 * 3_600_000L
  }
}
