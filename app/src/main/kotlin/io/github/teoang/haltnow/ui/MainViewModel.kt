package io.github.teoang.haltnow.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.telemetry.Telemetry
import io.github.teoang.haltnow.update.Release
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {

  private val haltNow = app as HaltNowApp
  private val repo = haltNow.repository
  val installed = haltNow.installedApps
  val updater = haltNow.updater

  val state: StateFlow<AppState> = repo.state

  /** Ticks every second so countdowns move and due changes apply while the UI is open. */
  private val _now = MutableStateFlow(repo.now())
  val now: StateFlow<Long> = _now.asStateFlow()

  private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
  val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

  private val _guardOn = MutableStateFlow(GuardService.isEnabled(app))
  val guardOn: StateFlow<Boolean> = _guardOn.asStateFlow()

  private val _adminOn = MutableStateFlow(AdminReceiver.isActive(app))
  val adminOn: StateFlow<Boolean> = _adminOn.asStateFlow()

  /** The What's new banner on Home: after an update, until opened or the UI starts again (#32). */
  private val _whatsNew = MutableStateFlow(updater.takeWhatsNew())
  val whatsNew: StateFlow<Boolean> = _whatsNew.asStateFlow()
  fun whatsNewSeen() { _whatsNew.value = false }

  /**
   * Starts the update from Home or Settings. Runs in the ViewModel, so leaving the screen
   * doesn't cancel the download. Without the install permission, opens Android's page for it.
   */
  fun installUpdate(release: Release) {
    if (!updater.canInstall()) getApplication<Application>().startActivity(updater.installPermissionIntent())
    else viewModelScope.launch { updater.downloadAndInstall(release) }
  }

  init {
    viewModelScope.launch {
      while (isActive) {
        repo.tick()
        _now.value = repo.now()
        _guardOn.value = GuardService.isEnabled(app)
        _adminOn.value = AdminReceiver.isActive(app)
        delay(1000 - (_now.value % 1000))
      }
    }
    refreshApps()
    viewModelScope.launch { updater.check() }
  }

  fun refreshApps() {
    viewModelScope.launch { _apps.value = withContext(Dispatchers.IO) { installed.launchable() } }
  }

  fun conditions(): Conditions = Conditions(repo.now(), ZoneId.systemDefault(), repo.usage.value)

  fun submit(vararg changes: Change): List<PendingChange> = submit(changes.toList())
  fun submit(changes: List<Change>): List<PendingChange> =
    repo.submit(changes).also { Telemetry.changes(changes, it.size) }
  fun preview(changes: List<Change>) = repo.preview(changes)
  fun cancel(pendingId: String) = repo.cancel(pendingId)

  fun startQuickBlock(minutes: Int) {
    submit(SetQuickBlockEnd(repo.now() + minutes * 60_000L, installed.quickBlockAllowlist()))
  }

  fun extendQuickBlock(minutes: Int) {
    val q = state.value.activeQuickBlock(repo.now()) ?: return
    submit(SetQuickBlockEnd(q.endsAt + minutes * 60_000L))
  }

  fun stopQuickBlock() {
    submit(SetQuickBlockEnd(repo.now()))
  }

  fun label(pkg: String) = installed.label(pkg)

  // ---- Backup ----

  suspend fun exportBackup(uri: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
      haltNow.contentResolver.openOutputStream(uri, "wt")!!.use {
        it.write(StateCodec.encodeBackup(Backup.of(state.value)).toByteArray())
      }
    }.isSuccess.also { Telemetry.event("backup_exported", "ok" to if (it) 1L else 0L) }
  }

  /** Reads a backup as a single [RestoreBackup] change, or null if the file isn't valid. */
  suspend fun readBackup(uri: Uri): RestoreBackup? = withContext(Dispatchers.IO) {
    runCatching {
      val text = haltNow.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
      RestoreBackup(StateCodec.decodeBackup(text))
    }.getOrNull()
  }
}
