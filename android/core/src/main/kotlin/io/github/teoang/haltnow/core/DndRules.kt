package io.github.teoang.haltnow.core

/**
 * Do Not Disturb as one Android rule per profile (#52), so Android's Do Not Disturb settings
 * show which HaltNow profile turned it on. The app turns this plan into AutomaticZenRules.
 */
object DndRules {

  /** The rule a profile with the Do Not Disturb option should have, and whether it's on now. */
  data class Wanted(
    val profileId: String,
    @property:UsersOwn val name: String,
    val active: Boolean,
    /** Every setting of the mode, defaults included (#64). */
    val settings: Map<DndKey, Int> = DndKey.entries.associateWith { it.default },
    /** Profile icon id (or null for Dumbphone mode). */
    val icon: String? = null,
  )

  /** Rule id for Dumbphone mode's Do Not Disturb rule (distinct from any UUID profile id). */
  const val DUMBPHONE_ID = "dumbphone"

  /** Rule id for the one that makes the screen black and white in the apps with `Grayscale`. */
  const val GRAYSCALE_ID = "grayscale"

  /** It silences nothing and changes only the colors. */
  private val GRAYSCALE_SETTINGS = DndKey.entries.associateWith { if (it == DndKey.GRAYSCALE || it == DndKey.ALLOW_ALL_NOTIFICATIONS) 1 else 0 }

  /** Whether one of the apps [onScreen] has `Grayscale` now. */
  fun isGray(state: AppState, onScreen: Set<String>, c: Conditions): Boolean = onScreen.any { pkg ->
    Openings.active(state, pkg, c).any { p -> Openings.rules(p, pkg).values.any { it.grayscale } }
  }

  /** [gray]: an app with `Grayscale` is on screen. */
  fun wanted(
    state: AppState,
    c: Conditions,
    dumbphoneName: String = "Dumbphone mode",
    grayscaleName: String = "Grayscale",
    gray: Boolean = false,
  ): List<Wanted> = buildList {
    state.profiles.filter { it.options.doNotDisturb }
      .mapTo(this) { Wanted(it.id, it.name, BlockEngine.isActive(it, state, c), it.options.allDnd(), it.emoji) }
    val d = state.settings.dumbphone
    if (d.doNotDisturb) {
      val active = !state.inEmergency(c.now) && state.activeQuickBlock(c.now) != null
      add(Wanted(DUMBPHONE_ID, dumbphoneName, active, d.allDnd()))
    }
    if (state.profiles.any { it.hasLimitOption(LimitOption.GRAYSCALE) }) add(Wanted(GRAYSCALE_ID, grayscaleName, gray, GRAYSCALE_SETTINGS))
  }

  /**
   * Whether the rule Android has must be replaced by a new one (#64). Updating it isn't enough:
   * Android keeps what the user changed by hand in Settings over the app's values, and a rule
   * re-added under the same condition id gets those changes back. A new rule doesn't.
   * [current] is what Android's rule has now, read back setting by setting. One the user disabled in
   * Settings ([isEnabled]) never goes on, whatever it is asked.
   */
  fun needsNewRule(current: Map<DndKey, Int>, isEnabled: Boolean, w: Wanted): Boolean =
    current != w.settings || w.active && !isEnabled

  /**
   * The states to send Android for a rule, given the one sent last and whether the rule is
   * currently active on Android. Turning a mode off by hand pauses the rule until it goes off
   * and on again: while the profile blocks, off then on puts it back (#52).
   */
  fun toSend(w: Wanted, lastSent: Boolean?, ruleOn: Boolean): List<Boolean> = when {
    w.active && !ruleOn -> listOf(false, true)
    lastSent == w.active -> emptyList()
    else -> listOf(w.active)
  }

  /** HaltNow's rules (by rule id, with the profile each is for) that no profile wants any more. */
  fun stale(existing: Map<String, String?>, wanted: List<Wanted>): List<String> {
    val ids = wanted.map { it.profileId }.toSet()
    return existing.filterValues { it == null || it !in ids }.keys.toList()
  }
}
