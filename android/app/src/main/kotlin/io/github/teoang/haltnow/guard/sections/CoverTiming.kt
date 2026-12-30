package io.github.teoang.haltnow.guard.sections

import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.CustomSection

/** What a look found in a window. Only for the log: nothing is decided with it. */
internal class Found(
  /** Each [AppSection] and [CustomSection] that is hidden. */
  val sections: Set<Any>,
  /** The views read one by one, for what the user chose by themselves. */
  val views: Int,
  /** The ids looked for that are there, but not visible. */
  val notVisible: Set<String>,
)

/**
 * For the log: how long a section stays on screen before it's covered, and where that time goes.
 * Times are in milliseconds, on any clock that only goes forward.
 *
 * When a page really appears isn't known, only when its app says that something changed. If it says
 * it late, the look before, which didn't find the section, tells how long it can have been there.
 */
internal class CoverTiming {
  private class Seen(val at: Long, val found: Found)

  /** The last look at each window. */
  private val seen = HashMap<Int, Seen>()
  private var lastLook = Long.MIN_VALUE
  /** The first event that [lastLook] can have missed. */
  private var event: Long? = null
  private var movingFrom = 0L
  private var movedAt = Long.MIN_VALUE / 2

  /** Told after a look for what happened during it. [contentOnly]: maybe by itself, like a video. */
  fun onEvent(at: Long, contentOnly: Boolean) {
    if (event == null && at >= lastLook) event = at
    if (contentOnly) return
    if (at - movedAt > STILL_MS) movingFrom = at
    movedAt = at
  }

  /**
   * A look from [start] to [end] saw [found], by window. Returns the windows with something hidden
   * that wasn't at the look before. The others [kept] still have the covers they had.
   */
  fun onLooked(start: Long, end: Long, found: Map<Int, Found>, kept: Set<Int>): Map<Int, NewCover> {
    val new = LinkedHashMap<Int, NewCover>()
    for ((window, now) in found) {
      val before = seen[window]
      val sections = now.sections - before?.found?.sections.orEmpty()
      if (sections.isEmpty()) continue
      new[window] = NewCover(
        sections = sections,
        from = event ?: before?.at ?: start,
        start = start,
        end = end,
        views = now.views,
        lookBefore = before?.at,
        movingFrom = movingFrom.takeIf { start - movedAt <= STILL_MS },
        appeared = before?.found?.notVisible.orEmpty() - now.notVisible,
      )
    }
    seen.keys.retainAll(kept)
    for ((window, now) in found) seen[window] = Seen(start, now)
    lastLook = start
    event = null
    return new
  }

  /** The covers were taken off: what is found next is new. */
  fun onCleared() = seen.clear()

  /** Nothing can be covered for now: what happens until the next look doesn't count. */
  fun reset() {
    onCleared()
    event = null
  }

  private companion object {
    /** Between two events of the same movement, like a change of page. */
    const val STILL_MS = 500L
  }
}

/** [sections] just found, by the look from [start] to [end]. */
internal class NewCover(
  private val sections: Set<Any>,
  private val from: Long,
  private val start: Long,
  private val end: Long,
  private val views: Int,
  private val lookBefore: Long?,
  private val movingFrom: Long?,
  /** Ids that were there at the look before, but not visible. */
  private val appeared: Set<String>,
) {
  fun isLate(drawn: Long) = drawn - from > LATE_MS

  /** The line of the log, once the cover is [drawn]. */
  fun text(drawn: Long): String = buildString {
    append("hidden ").append(sections.joinToString { if (it is CustomSection) DiagnosticText.customSection(it) else it.toString() })
    append(" after ${drawn - from} ms: waited ${start - from}, read ${end - start}")
    if (views > 0) append(" for $views views")
    append(", drawn in ${drawn - end}")
    lookBefore?.let { append("; last look without it ${drawn - it} ms before") }
    movingFrom?.let { append("; app moving for ${drawn - it} ms") }
    if (appeared.isNotEmpty()) append("; was there but not visible: ${appeared.joinToString()}")
  }

  private companion object {
    const val LATE_MS = 1_000L
  }
}
