package io.github.teoang.haltnow.guard.sections

/**
 * When to read the screen, so covers follow it closely without keeping the phone busy. Times are
 * in milliseconds, on any clock that only goes forward.
 *
 * - After each look it rests as long as the look took: a slow phone never spends more than half
 *   of its time here.
 * - Android's events come before the screen settles, so after one it keeps looking by itself:
 *   right away while things move, then less and less, and then it stops.
 * - Content that changes by itself, like a video's time, only gets a look now and then.
 */
internal class LookPace {
  private var restUntil = 0L
  private var lastLook = Long.MIN_VALUE / 2
  /** The wait before the next look of its own, null when it stopped. */
  private var follow: Long? = null

  /** When to look after an event at [now]. */
  fun onEvent(now: Long, contentOnly: Boolean): Long {
    if (contentOnly) return maxOf(now, restUntil, lastLook + CONTENT_MS)
    follow = FIRST_FOLLOW_MS
    return maxOf(now, restUntil)
  }

  /** When to look again after a look from [start] to [end], null to wait for an event. */
  fun onLooked(start: Long, end: Long, changed: Boolean): Long? {
    lastLook = start
    restUntil = end + (end - start).coerceIn(MIN_REST_MS, MAX_REST_MS)
    if (changed) follow = FIRST_FOLLOW_MS
    val wait = follow ?: return null
    follow = (wait * 2).takeIf { it <= LAST_FOLLOW_MS }
    return maxOf(restUntil, end + wait)
  }

  /** Nothing to look at any more. */
  fun stop() {
    follow = null
  }

  companion object {
    const val MIN_REST_MS = 16L
    const val MAX_REST_MS = 80L
    const val FIRST_FOLLOW_MS = 16L
    const val LAST_FOLLOW_MS = 1024L
    const val CONTENT_MS = 100L
  }
}
