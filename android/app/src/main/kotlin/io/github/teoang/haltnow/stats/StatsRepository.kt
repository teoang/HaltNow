package io.github.teoang.haltnow.stats

import android.content.Context
import android.os.UserManager
import android.util.AtomicFile
import io.github.teoang.haltnow.core.BlockGroup
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.DayStats
import io.github.teoang.haltnow.core.Schedule
import io.github.teoang.haltnow.core.Session
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.Stats
import io.github.teoang.haltnow.core.Stats.without
import io.github.teoang.haltnow.core.StatsLog
import io.github.teoang.haltnow.core.UsageFromEvents
import io.github.teoang.haltnow.data.InstalledApps
import io.github.teoang.haltnow.data.StateRepository
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.guard.UsageSource
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Statistics: screen time and unlocks read from Android's usage events, and blocked attempts
 * recorded by the guard. Kept in stats.json on the phone (and included in backups, never sent
 * to analytics).
 *
 * Android keeps detailed usage events for a few days only, so each day is saved here once it is
 * over ([backfill]); today is read again incrementally ([refreshToday]).
 */
class StatsRepository(
  private val context: Context,
  private val repo: StateRepository,
  private val installed: InstalledApps,
) {

  private val file = AtomicFile(File(context.createDeviceProtectedStorageContext().filesDir, "stats.json"))
  private val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences("stats_prefs", Context.MODE_PRIVATE)
  private val lock = Any()

  private val _log = MutableStateFlow(load())
  val log: StateFlow<StatsLog> = _log.asStateFlow()

  private val todaySource = UsageSource(context)
  private var lastTarget: String? = null
  private var lastBlockAt = 0L
  private var dirty = false
  private var savedAt = 0L
  private var excluded: Set<String> = emptySet()
  private var excludedAt = 0L
  private var lastTodayDay: LocalDate? = null
  private var lastTodaySessions: List<Session> = emptyList()
  private var lastTodayUnlocks: List<Long> = emptyList()
  private var lastTodayStart = 0L
  private var lastTodayNow = 0L

  private val zone: ZoneId get() = ZoneId.systemDefault()
  private val dayStartMinute: Int get() = repo.state.value.settings.dayStartMinute

  fun today(now: Long = repo.now()): LocalDate =
    Schedule.dayKey(ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone), dayStartMinute)

  /** Last period selected on Statistics, defaulting to Week. */
  fun savedPeriod(): Stats.Period =
    prefs.getString(KEY_PERIOD, null)?.let { name -> Stats.Period.entries.firstOrNull { it.name == name } }
      ?: Stats.Period.WEEK

  fun savePeriod(period: Stats.Period) {
    prefs.edit().putString(KEY_PERIOD, period.name).apply()
  }

  /** Replaces saved statistics from a restored backup and flushes stats.json. */
  fun restore(log: StatsLog) = synchronized(lock) {
    _log.value = Stats.prune(log, today())
    lastTodayDay = null
    lastTodaySessions = emptyList()
    dirty = true
    flush()
  }

  private fun startOf(day: LocalDate): Long = Schedule.dayStart(day, dayStartMinute, zone)

  fun hasUsageAccess(): Boolean = PermissionCheck.usageAccess(context)

  /**
   * Screen time skips the launcher, System UI, and non-launchable system helpers (photo picker,
   * share sheet, permission dialogs, Play Services, etc.), matching Digital Wellbeing's launchable
   * app set verified empirically on Android 17.
   */
  private fun excluded(): Set<String> {
    val now = System.currentTimeMillis()
    if (excludedAt == 0L || now - excludedAt > 5 * 60_000) {
      excludedAt = now
      excluded = buildSet {
        installed.defaultLauncher()?.let(::add)
        add("com.android.systemui")
        addAll(installed.systemHelpers())
      }
    }
    return excluded
  }

  /** How long ago today started, at the start of the day chosen in Settings. */
  fun elapsedToday(): Long = repo.now().let { it - startOf(today(it)) }

  /**
   * Reads today's screen time and unlocks (only what happened since the last call) and returns
   * today's stats without the user's excluded apps, or null without usage access. Raw per-app
   * totals are kept in [log] / stats.json so adding or removing exclusions stays retroactive and
   * reversible. Saves at most every few minutes, or with [save].
   */
  fun refreshToday(save: Boolean = false): DayStats? = synchronized(lock) {
    if (!hasUsageAccess()) return null
    val now = repo.now()
    val day = today(now)
    val start = startOf(day)
    val events = todaySource.events(start, now)
    val sessions = UsageFromEvents.visible(events, start, now)
    val unlocks = todaySource.unlocks.toList()
    lastTodayDay = day
    lastTodaySessions = sessions
    lastTodayUnlocks = unlocks
    lastTodayStart = start
    lastTodayNow = now
    val key = day.toString()
    val old = _log.value.days[key] ?: DayStats()
    val next = Stats.usage(old, sessions, unlocks, excluded(), start, now)
    if (next != old) {
      _log.value = _log.value.copy(days = _log.value.days + (key to next))
      dirty = true
    }
    if (save || now - savedAt > SAVE_EVERY_MS) flush()
    todayForLocked(repo.state.value.settings.excludedFromScreenTime)
  }

  /**
   * Today's time in each of [packages], the same number Statistics shows. Without those Statistics
   * doesn't count, and empty without usage access.
   */
  fun usedToday(packages: Set<String>): Map<String, Long> = synchronized(lock) {
    if (!hasUsageAccess()) return emptyMap()
    // Null for the first app of the day, just opened.
    val used = refreshToday()?.msByApp.orEmpty()
    (packages - excluded() - repo.state.value.settings.excludedFromScreenTime).associateWith { used[it] ?: 0L }
  }

  /**
   * Today's stats with [userExcluded] omitted, computed with exact hourly bars from today's
   * cached sessions when available (so changing exclusions updates Today's chart immediately).
   */
  fun todayFor(userExcluded: Set<String>): DayStats? = synchronized(lock) {
    todayForLocked(userExcluded)
  }

  private fun todayForLocked(userExcluded: Set<String>): DayStats? {
    val day = today()
    val raw = _log.value.days[day.toString()] ?: return null
    if (userExcluded.isEmpty()) return raw
    if (lastTodayDay == day && lastTodaySessions.isNotEmpty()) {
      return Stats.usage(raw, lastTodaySessions, lastTodayUnlocks, excluded() + userExcluded, lastTodayStart, lastTodayNow)
    }
    return raw.without(userExcluded)
  }

  /**
   * Reads in full the past days Android still has events for and that aren't saved as final
   * yet. Slow (reads whole days): call off the main thread.
   */
  fun backfill() {
    // Before the first unlock after a reboot Android has no events to give: a day would look empty.
    if (!hasUsageAccess() || !context.getSystemService(UserManager::class.java).isUserUnlocked) return
    val today = today()
    for (back in BACKFILL_DAYS downTo 1L) {
      val day = today.minusDays(back)
      val key = day.toString()
      if (key in _log.value.final) continue
      val start = startOf(day)
      val end = startOf(day.plusDays(1))
      val source = UsageSource(context)
      val events = source.events(start, end)
      synchronized(lock) {
        val old = _log.value.days[key]
        // Nothing left in Android for that day: keep what was saved, if anything.
        if (events.none { it.time >= start } && source.unlocks.isEmpty()) {
          if (old != null) _log.value = _log.value.copy(final = _log.value.final + key)
          return@synchronized
        }
        val sessions = UsageFromEvents.visible(events, start, end)
        val next = Stats.usage(old ?: DayStats(), sessions, source.unlocks, excluded(), start, end)
        _log.value = _log.value.copy(days = _log.value.days + (key to next), final = _log.value.final + key)
        dirty = true
      }
    }
    synchronized(lock) {
      _log.value = Stats.prune(_log.value, today)
      dirty = true
      flush()
    }
  }

  /**
   * Called each time the guard blocks [target]. The guard blocks the same thing many times while
   * it stays on screen: that's one attempt until it hasn't been blocked for 30 seconds.
   */
  fun recordBlocked(target: String, kind: BlockReason.Kind) = synchronized(lock) {
    val now = repo.now()
    val group = BlockGroup.of(kind)
    val key = "$group/$target"
    val isNew = Stats.isNewAttempt(lastTarget, lastBlockAt, key, now)
    lastTarget = key
    lastBlockAt = now
    if (!isNew) return@synchronized
    val day = today(now)
    _log.value = Stats.addBlocked(_log.value, day.toString(), group, Stats.hourOf(now, startOf(day)))
    dirty = true
    flush()
  }

  fun flush() = synchronized(lock) {
    if (!dirty) return@synchronized
    dirty = false
    savedAt = repo.now()
    val out = file.startWrite()
    try {
      out.write(StateCodec.encodeStats(_log.value).toByteArray())
      file.finishWrite(out)
    } catch (e: Exception) {
      file.failWrite(out)
      DiagnosticLog.error("save statistics", e)
    }
  }

  private fun load(): StatsLog = try {
    if (file.baseFile.exists()) StateCodec.decodeStats(String(file.readFully())) else StatsLog()
  } catch (e: Exception) {
    DiagnosticLog.error("statistics can't be read, starting from nothing", e)
    StatsLog()
  }

  private companion object {
    const val KEY_PERIOD = "period"
    const val SAVE_EVERY_MS = 5 * 60_000L
    /** Android usually keeps about a week of detailed events. */
    const val BACKFILL_DAYS = 7L
  }
}
