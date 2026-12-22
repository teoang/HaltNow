package io.github.teoang.haltnow.data

import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockingNow
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.PlaceStatus
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The one place that says what is blocked right now. Whatever acts on a block collects [now]
 * instead of checking again and again. Changes of rules and usage are noticed here; what moves
 * without them (time, places, app categories) calls [refresh]. Main thread only.
 */
class Blocking(
  private val repository: StateRepository,
  private val places: () -> Map<String, PlaceStatus>,
  scope: CoroutineScope,
  /** Runs before new rules count, so a place they add isn't unknown (and blocked) for a moment. */
  private val beforeNewRules: (AppState) -> Unit = {},
) {
  private val _now = MutableStateFlow(compute())
  val now: StateFlow<BlockingNow> = _now.asStateFlow()

  init {
    scope.launch(Dispatchers.Main) {
      repository.state.collect {
        beforeNewRules(it)
        refresh()
      }
    }
    scope.launch(Dispatchers.Main) { repository.usage.collect { refresh() } }
  }

  /** What decisions depend on, up to date. */
  fun conditions() = Conditions(repository.now(), ZoneId.systemDefault(), repository.usage.value, places())

  fun refresh() {
    _now.value = compute()
  }

  private fun compute() = BlockingNow.of(repository.state.value, conditions())
}
