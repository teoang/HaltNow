package io.github.teoang.haltnow.core

/** The apps in use: the one in front [since] then, and all those [shown] in a window (split screen, behind dialogs). */
data class AppsInUse(val front: String? = null, val since: Long = 0, val shown: Set<String> = emptySet()) {

  val all: Set<String> get() = shown + listOfNotNull(front)

  /** Those that times, limits and the rest count for: not the launcher, the keyboard and the others [alwaysAllowed]. */
  fun counted(alwaysAllowed: Set<String>): Set<String> = all - alwaysAllowed

  operator fun contains(pkg: String) = pkg == front || pkg in shown

  /**
   * [packages] are on screen now, with [top] in front. While no app is known to be, the last one still
   * counts as in front.
   */
  fun seen(packages: Set<String>, top: String?, now: Long) =
    if (top == null || top == front) copy(shown = packages) else AppsInUse(top, now, packages)
}
