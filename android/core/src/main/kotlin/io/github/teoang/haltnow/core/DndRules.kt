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
    val settings: Map<DndKey, Int> = MODE_SETTINGS.associateWith { it.default },
    /** Profile icon id (or null for Dumbphone mode). */
    val icon: String? = null,
  )

  /** Rule id for Dumbphone mode's Do Not Disturb rule (distinct from any UUID profile id). */
  const val DUMBPHONE_ID = "dumbphone"

  /** What Android's Mode itself has. */
  private val MODE_SETTINGS = DndKey.entries - DndKey.GRAYSCALE_EXCEPT_CALLS

  /**
   * Rule id for the one that only makes the screen black and white: in the apps with `Grayscale`,
   * and for the profiles whose `Grayscale` stops during calls, as the rest of their mode goes on.
   */
  const val GRAYSCALE_ID = "grayscale"

  /** It silences nothing and changes only the colors. */
  private val GRAYSCALE_SETTINGS = MODE_SETTINGS.associateWith { if (it == DndKey.GRAYSCALE || it == DndKey.ALLOW_ALL_NOTIFICATIONS) 1 else 0 }

  /** Whether one of the apps [onScreen] has `Grayscale` now. */
  fun isGray(state: AppState, onScreen: Set<String>, c: Conditions): Boolean = onScreen.any { pkg ->
    Openings.active(state, pkg, c).any { p -> Openings.rules(p, pkg).values.any { it.grayscale } }
  }

  /** The settings of a mode of its own, and whether its black and white goes in the other rule. */
  private fun split(all: Map<DndKey, Int>): Pair<Map<DndKey, Int>, Boolean> {
    val isApart = all[DndKey.GRAYSCALE] == 1 && all[DndKey.GRAYSCALE_EXCEPT_CALLS] == 1
    val own = all - DndKey.GRAYSCALE_EXCEPT_CALLS
    return (if (isApart) own + (DndKey.GRAYSCALE to 0) else own) to isApart
  }

  /** [gray]: an app with `Grayscale` is on screen. [inCall]: in a call or a video call. */
  fun wanted(
    state: AppState,
    c: Conditions,
    dumbphoneName: String = "Dumbphone mode",
    grayscaleName: String = "Grayscale",
    gray: Boolean = false,
    inCall: Boolean = false,
  ): List<Wanted> = buildList {
    // Whether each mode with its black and white apart is on.
    val apart = mutableListOf<Boolean>()
    fun add(id: String, name: String, active: Boolean, all: Map<DndKey, Int>, icon: String? = null) {
      val (own, isApart) = split(all)
      if (isApart) apart += active
      add(Wanted(id, name, active, own, icon))
    }
    state.profiles.filter { it.options.doNotDisturb }
      .forEach { add(it.id, it.name, BlockEngine.isActive(it, state, c), it.options.allDnd(), it.emoji) }
    val d = state.settings.dumbphone
    if (d.doNotDisturb) {
      val active = !state.inEmergency(c.now) && state.activeQuickBlock(c.now) != null
      add(DUMBPHONE_ID, dumbphoneName, active, d.allDnd())
    }
    if (apart.isNotEmpty() || state.profiles.any { it.hasLimitOption(LimitOption.GRAYSCALE) }) {
      add(Wanted(GRAYSCALE_ID, grayscaleName, gray || !inCall && apart.any { it }, GRAYSCALE_SETTINGS))
    }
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
