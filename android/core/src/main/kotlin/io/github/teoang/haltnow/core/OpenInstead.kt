package io.github.teoang.haltnow.core

/** How many apps a profile can offer in `Open instead`, and how many a block shows. */
const val MAX_OPEN_INSTEAD = 3

object OpenInstead {
  /**
   * The apps to offer on the block for [reason]: those of every profile that blocks it, in order.
   * Never one that is blocked now, nor one that can't be opened ([canOpen]), nor any during
   * Dumbphone mode.
   */
  fun suggestions(
    state: AppState,
    reason: BlockReason,
    c: Conditions,
    alwaysAllowed: Set<String>,
    browsers: Set<String>,
    canOpen: (String) -> Boolean,
  ): List<String> {
    if (state.activeQuickBlock(c.now) != null && !state.inEmergency(c.now)) return emptyList()
    return reason.profileIds.asSequence()
      .flatMap { state.profile(it)?.openInstead.orEmpty() }
      .distinct()
      .filter { BlockEngine.decideApp(state, it, c, alwaysAllowed) == null && BlockEngine.decideBrowser(state, it, browsers, c) == null }
      .filter(canOpen)
      .take(MAX_OPEN_INSTEAD)
      .toList()
  }
}
