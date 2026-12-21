package io.github.teoang.haltnow.update

import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.UpdateHandled
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Field of the waiting update (#5). */
const val UPDATE_FIELD = FieldKeys.UPDATE

/**
 * Installs an update the user asked for once its Time Delay is over (#5): the latest version
 * available at that moment, without asking again. Without network it retries every few minutes.
 */
object ApprovedUpdate {

  private const val RETRY_MS = 5 * 60_000L
  private val running = AtomicBoolean(false)

  fun start(app: HaltNowApp) {
    app.scope.launch {
      app.repository.state.map { it.settings.updateApproved }.distinctUntilChanged().collect { approved ->
        if (approved) app.scope.launch { install(app) }
      }
    }
  }

  private suspend fun install(app: HaltNowApp) {
    if (!running.compareAndSet(false, true)) return
    try {
      val updater = app.updater
      while (app.repository.state.value.settings.updateApproved) {
        if (!updater.canInstall()) {
          delay(RETRY_MS)
          continue
        }
        when (val s = updater.check(force = true)) {
          is UpdateState.Available -> {
            updater.downloadAndInstall(s.release)
            if (updater.state.value !is UpdateState.Failed) {
              app.repository.submit(UpdateHandled)
              return
            }
          }
          UpdateState.UpToDate -> {
            app.repository.submit(UpdateHandled)
            return
          }
          else -> {}
        }
        delay(RETRY_MS)
      }
    } finally {
      running.set(false)
    }
  }
}
