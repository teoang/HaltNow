package io.github.teoang.haltnow.core

/**
 * What the options that act on blocked apps apply to: hidden notifications, paused playback. An
 * option belongs to what blocks: one profile's isn't applied to the apps only another one blocks.
 */
object OptionBlocks {

  /** Whether a profile, or Dumbphone mode, is blocking right now with [option] on. */
  fun isOn(state: AppState, c: Conditions, option: ProfileOption): Boolean =
    dumbphoneHas(state, c, option) || state.profiles.any { has(it, state, c, option) }

  /**
   * When the block of [pkg] by what has [option] on ends, or null if that doesn't block it. An
   * end that isn't planned counts as an hour from now.
   */
  fun until(state: AppState, pkg: String, c: Conditions, option: ProfileOption, alwaysAllowed: () -> Set<String>): Long? {
    if (!isOn(state, c, option)) return null
    val only = state.copy(
      profiles = state.profiles.filter { has(it, state, c, option) },
      quickBlock = state.quickBlock.takeIf { dumbphoneHas(state, c, option) },
    )
    val reason = BlockEngine.decideApp(only, pkg, c, alwaysAllowed()) ?: return null
    return reason.until ?: (c.now + NO_END_MS)
  }

  /** How long a notification that belongs to a block ending at [until] stays hidden, at a time. */
  fun hideForMs(until: Long, now: Long): Long = (until - now).coerceIn(MINUTE_MS, MAX_HIDDEN_MS)

  private fun has(p: Profile, state: AppState, c: Conditions, option: ProfileOption) =
    p.options.get(option) && BlockEngine.isActive(p, state, c)

  private fun dumbphoneHas(state: AppState, c: Conditions, option: ProfileOption) =
    !state.inEmergency(c.now) && state.activeQuickBlock(c.now) != null && state.settings.dumbphone.get(option)

  private const val NO_END_MS = 60 * 60_000L
  private const val MAX_HIDDEN_MS = 24 * 60 * 60_000L
}
