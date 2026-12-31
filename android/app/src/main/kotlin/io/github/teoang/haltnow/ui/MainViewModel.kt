package io.github.teoang.haltnow.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.ActivateEmergencyMode
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.ApproveUpdate
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.DayStats
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.ProfileUsage
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.Schedule
import io.github.teoang.haltnow.core.SetCustomSection
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.Stats
import io.github.teoang.haltnow.core.StatsLog
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.DumbphoneLiveUpdate
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.PendingDumbphone
import io.github.teoang.haltnow.telemetry.Telemetry
import io.github.teoang.haltnow.update.Release
import io.github.teoang.haltnow.update.UPDATE_FIELD
import java.time.LocalDate
import io.github.teoang.haltnow.ui.components.LocalHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {

  private val haltNow = app as HaltNowApp
  private val repo = haltNow.repository
  val installed = haltNow.installedApps
  val updater = haltNow.updater

  val state: StateFlow<AppState> = repo.state
  val dumbphoneCountdown: StateFlow<PendingDumbphone?> = haltNow.dumbphoneCountdown.pending

  /** Ticks every second so countdowns move and due changes apply while the UI is open. */
  private val _now = MutableStateFlow(repo.now())
  val now: StateFlow<Long> = _now.asStateFlow()

  private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
  val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

  private val _alwaysAllowed = MutableStateFlow<Set<String>>(emptySet())
  val alwaysAllowed: StateFlow<Set<String>> = _alwaysAllowed.asStateFlow()

  private val _guardOn = MutableStateFlow(GuardService.isEnabled(app))
  val guardOn: StateFlow<Boolean> = _guardOn.asStateFlow()

  private val _adminOn = MutableStateFlow(AdminReceiver.isActive(app))
  val adminOn: StateFlow<Boolean> = _adminOn.asStateFlow()

  /** The What's new banner on Home: after an update, until opened or the UI starts again (#32). */
  private val _whatsNew = MutableStateFlow(updater.takeWhatsNew())
  val whatsNew: StateFlow<Boolean> = _whatsNew.asStateFlow()
  fun whatsNewSeen() { _whatsNew.value = false }

  /** The saved rules couldn't be read: Home says so until it's closed. */
  val rulesLost: StateFlow<Boolean> = repo.rulesLost
  fun rulesLostSeen() = repo.rulesLostSeen()

  /**
   * Starts the update from Home or Settings. Runs in the ViewModel, so leaving the screen
   * doesn't cancel the download. Without the install permission, opens Android's page for it.
   */
  fun installUpdate(release: Release) {
    if (!updater.canInstall()) {
      getApplication<Application>().startActivitySafely(
        updater.installPermissionIntent(),
        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
      )
    } else if (state.value.settings.updatesWaitForDelay) {
      // Waits for the Time Delay; ApprovedUpdate installs the latest version when it ends (#5).
      if (state.value.pendingOn(UPDATE_FIELD) == null) submit(ApproveUpdate)
    } else viewModelScope.launch { updater.downloadAndInstall(release) }
  }

  init {
    viewModelScope.launch {
      combine(
        combine(_now.subscriptionCount, _guardOn.subscriptionCount, _adminOn.subscriptionCount) { a, b, c ->
          a + b + c > 0
        }.distinctUntilChanged(),
        state,
        dumbphoneCountdown,
        GuardService.isRunning,
      ) { active, _, _, _ -> active }.collectLatest { active ->
        if (!active) return@collectLatest
        while (isActive) {
          repo.tick()
          val t = repo.now()
          _now.value = t
          val guard = GuardService.isEnabled(app)
          _guardOn.value = guard
          _adminOn.value = AdminReceiver.isActive(app)
          val fast = !guard ||
            !GuardService.isRunning.value ||
            dumbphoneCountdown.value != null ||
            needsSecondTick(state.value, t)
          val step = if (fast) 1000L else 60_000L
          delay(step - (t % step))
        }
      }
    }
    refreshApps()
    viewModelScope.launch { updater.check() }
  }

  /** Whether any visible countdown or pending change needs 1-second UI updates. */
  private fun needsSecondTick(s: AppState, now: Long): Boolean =
    s.pending.isNotEmpty() ||
      s.activeQuickBlock(now) != null ||
      s.inEmergency(now) ||
      s.onVacation(now) ||
      s.unblocked.values.any { it.isSet(now) } ||
      s.profiles.any { s.isPaused(it, now) }

  fun refreshApps() {
    viewModelScope.launch {
      val (launchable, allowed) = withContext(Dispatchers.IO) { installed.launchable() to installed.alwaysAllowed() }
      _apps.value = launchable
      _alwaysAllowed.value = allowed
    }
  }

  /** Today's usage counted for [profileId]'s limits. */
  fun todayUsage(profileId: String): ProfileUsage {
    val c = conditions()
    val day = Schedule.dayKey(c.time, state.value.settings.dayStartMinute).toString()
    return c.usage.usage(profileId, day)
  }

  fun conditions(): Conditions = haltNow.blocking.conditions()

  fun submit(vararg changes: Change): List<PendingChange> = submit(changes.toList())
  fun submit(changes: List<Change>): List<PendingChange> =
    repo.submit(changes).also { queued ->
      _now.value = repo.now()
      Telemetry.changes(changes, queued.size)
      feel(changes, queued)
    }

  private val _haptics = Channel<Int>(Channel.UNLIMITED)
  /**
   * Vibrations for the UI to play (#37), following the phone's touch vibration setting. Those
   * asked for in the same frame are played as one, the strongest (see [LocalHaptics]).
   */
  val haptics: ReceiveChannel<Int> = _haptics

  /** A touch vibration asked for by a control (a switch, a picker). */
  fun haptic(feedback: Int) {
    _haptics.trySend(feedback)
  }

  /**
   * A confirmation for the changes that matter (Strict mode, Vacation Mode, pausing or resuming a
   * profile, unblocking or re-blocking an item, creating, turning on or deleting a profile,
   * extending or stopping Dumbphone mode, Emergency mode, or restoring a backup right away),
   * and a lighter tick when something waits for the Time Delay instead. Nothing for ordinary edits.
   */
  private fun feel(changes: List<Change>, queued: List<PendingChange>) {
    hapticForChanges(changes, queued)?.let { _haptics.trySend(it) }
  }
  fun preview(changes: List<Change>) = repo.preview(changes)
  fun cancel(pendingId: String) {
    if (state.value.pending.any { it.id == pendingId }) haptic(HapticFeedbackConstants.CONFIRM)
    repo.cancel(pendingId)
  }
  fun cancelAll() {
    if (state.value.pending.isNotEmpty()) haptic(HapticFeedbackConstants.CONFIRM)
    repo.cancelAll()
  }

  fun startQuickBlock(minutes: Int) {
    haltNow.dumbphoneCountdown.requestStart(minutes)
  }

  fun cancelQuickBlockCountdown() {
    haltNow.dumbphoneCountdown.cancel()
  }

  fun extendQuickBlock(minutes: Int) {
    val q = state.value.activeQuickBlock(repo.now()) ?: return
    submit(SetQuickBlockEnd(q.endsAt + minutes * 60_000L))
    syncLiveUpdate()
  }

  fun stopQuickBlock() {
    submit(SetQuickBlockEnd(repo.now()))
    syncLiveUpdate()
  }

  /** Right away, not at the guard's next check: the countdown appears as the session starts. */
  private fun syncLiveUpdate() = DumbphoneLiveUpdate.sync(getApplication(), state.value, repo.now())

  fun label(pkg: String) = installed.label(pkg)

  /** Statistics, kept on the phone (screen time, unlocks, blocked attempts). */
  val stats: StateFlow<StatsLog> = haltNow.stats.log
  fun statsToday(): LocalDate = haltNow.stats.today()
  fun statsPeriod(): Stats.Period = haltNow.stats.savedPeriod()
  fun setStatsPeriod(period: Stats.Period) = haltNow.stats.savePeriod(period)
  fun todayStatsFor(excluded: Set<String>): DayStats? = haltNow.stats.todayFor(excluded)
  fun hasUsageAccess(): Boolean = haltNow.stats.hasUsageAccess()

  /** Reads today's screen time and unlocks again, and saves past days Android still has. */
  fun refreshStats() {
    viewModelScope.launch(Dispatchers.IO) {
      haltNow.stats.refreshToday()
      haltNow.stats.backfill()
    }
  }

  // ---- Backup ----

  suspend fun exportBackup(uri: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
      haltNow.stats.refreshToday()
      haltNow.contentResolver.openOutputStream(uri, "wt")!!.use {
        it.write(StateCodec.encodeBackup(Backup.of(state.value, haltNow.stats.log.value)).toByteArray())
      }
    }.isSuccess.also { Telemetry.event("backup_exported", "ok" to if (it) 1L else 0L) }
  }

  /** Reads a backup as a single [RestoreBackup] change, or null if the file isn't valid. */
  suspend fun readBackup(uri: Uri): RestoreBackup? = withContext(Dispatchers.IO) {
    runCatching {
      val text = haltNow.contentResolver.openInputStream(uri)!!.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
          val n = input.read(buf)
          if (n == -1) break
          total += n
          if (total > MAX_BACKUP_BYTES) return@withContext null
          out.write(buf, 0, n)
        }
        out.toString(Charsets.UTF_8.name())
      }
      val backup = StateCodec.decodeBackup(text)
      if (!Backup.isValid(backup)) return@withContext null
      RestoreBackup(backup)
    }.getOrNull()
  }

  private companion object {
    const val MAX_BACKUP_BYTES = 2 * 1024 * 1024
  }
}

internal fun hapticForChanges(
  changes: List<Change>,
  queued: List<PendingChange>,
): Int? {
  if (queued.isNotEmpty()) return HapticFeedbackConstants.CLOCK_TICK
  val important = changes.any {
    (it is SetPreventBypasses && it.on) ||
      (it is SetVacation && it.vacation != null) || it is SetPause || it is SetUnblock || (it is SetEnabled && it.enabled) ||
      it is CreateProfile || it is DeleteProfile || it is RestoreBackup || it is ActivateEmergencyMode ||
      it is SetQuickBlockEnd || (it is SetCustomSection && it.section != null)
  }
  return if (important) HapticFeedbackConstants.CONFIRM else null
}
