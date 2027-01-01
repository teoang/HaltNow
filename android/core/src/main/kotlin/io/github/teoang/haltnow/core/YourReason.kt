package io.github.teoang.haltnow.core

/** How long `Your reason` can be: two lines of the block screen. */
const val MAX_REASON = 60

@OptIn(UsersOwn::class)
object YourReason {
  /** On one line, without what is around it. Null when nothing is left. */
  fun clean(reason: String?): String? =
    reason?.trim()?.replace(Regex("\\s+"), " ")?.take(MAX_REASON)?.trim()?.ifEmpty { null }

  /**
   * The profile whose reason the block for [reason] shows: the first that blocks it and has one, as
   * nobody reads two. Like the apps of [OpenInstead], none during Dumbphone mode.
   */
  fun profile(state: AppState, reason: BlockReason, c: Conditions): Profile? {
    if (state.activeQuickBlock(c.now) != null && !state.inEmergency(c.now)) return null
    return reason.profileIds.firstNotNullOfOrNull { id -> state.profile(id)?.takeIf { it.reason != null } }
  }
}
