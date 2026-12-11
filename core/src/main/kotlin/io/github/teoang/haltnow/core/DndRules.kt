package io.github.teoang.haltnow.core

/**
 * Do Not Disturb as one Android rule per profile (#52), so Android's Do Not Disturb settings
 * show which HaltNow profile turned it on. The app turns this plan into AutomaticZenRules.
 */
object DndRules {

  /** The rule a profile with the Do Not Disturb option should have, and whether it's on now. */
  data class Wanted(val profileId: String, val name: String, val active: Boolean)

  fun wanted(state: AppState, c: Conditions): List<Wanted> =
    state.profiles.filter { it.options.doNotDisturb }
      .map { Wanted(it.id, it.name, BlockEngine.isActive(it, state, c)) }

  /** HaltNow's rules (by rule id, with the profile each is for) that no profile wants any more. */
  fun stale(existing: Map<String, String?>, wanted: List<Wanted>): List<String> {
    val ids = wanted.map { it.profileId }.toSet()
    return existing.filterValues { it == null || it !in ids }.keys.toList()
  }
}
