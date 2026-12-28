package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Profile
import java.time.ZoneOffset

/** The sections blocked at one moment. Immutable, so another thread can use it. */
class SectionRules(private val state: AppState, private val c: Conditions) {
  private val byPackage: Map<String, List<SectionDetector>> =
    if (state.profiles.all { it.sections.isEmpty() }) emptyMap()
    else SectionDetectors.all
      .filter { BlockEngine.sectionBlocker(state, c, it.section) != null }
      .flatMap { d -> d.section.app.packages.map { it to d } }
      .groupBy({ it.first }, { it.second })

  val isEmpty: Boolean get() = byPackage.isEmpty()

  /** What to look for in [pkg], nothing when none of its sections is blocked. */
  fun inApp(pkg: String?): List<SectionDetector> = byPackage[pkg].orEmpty()

  /** The profile that blocks what [screen] shows of [d]'s section, null when it is an exception. */
  fun blocker(d: SectionDetector, screen: Screen): Profile? = BlockEngine.sectionBlocker(state, c, d.section, d.open(screen))

  companion object {
    val NONE = SectionRules(AppState(), Conditions(0, ZoneOffset.UTC))
  }
}

/** Turns the windows on screen into what to cover and whether to leave. No state, no Android service. */
internal object SectionReader {

  /** [solid]: where it hides the windows below it. [root] is null while an app's window has no content yet. */
  class Window(val id: Int, val isApp: Boolean, val root: AccessibilityNodeInfo?, val bounds: Rect, val solid: List<Rect> = listOf(bounds))

  /**
   * [covers] by window. [leave]: a section that can't be covered is open. [watched]: something
   * to look at again soon.
   */
  class Result(val covers: Map<Int, List<CoverRect>>, val leave: Boolean, val watched: Boolean)

  /**
   * [windows] from the topmost. [before] are the covers now: a window that can't be read keeps its
   * own. [screenOf] prepares a window for the detectors.
   */
  fun read(
    windows: List<Window>,
    rules: SectionRules,
    before: Map<Int, List<CoverRect>>,
    screenOf: (AccessibilityNodeInfo, Rect) -> Screen = ::Screen,
  ): Result {
    val covers = LinkedHashMap<Int, List<CoverRect>>()
    var leave = false
    var watched = false
    val above = ArrayList<Rect>()
    for (w in windows) {
      if (w.isApp && w.root == null) {
        watched = true
        before[w.id]?.let { covers[w.id] = it }
      }
      val detectors = if (w.isApp) rules.inApp(w.root?.packageName?.toString()) else emptyList()
      if (w.root != null && detectors.isNotEmpty()) {
        watched = true
        val screen = screenOf(w.root, w.bounds)
        covers[w.id] = detectors.flatMap { d ->
          if (!leave && d.leaves?.invoke(screen) == true && rules.blocker(d, screen) != null) leave = true
          cover(w.id, d, d.hides?.invoke(screen).orEmpty(), above) { rules.blocker(d, screen)?.name }
        }
      }
      above += w.solid
    }
    return Result(covers.filterValues { it.isNotEmpty() }, leave, watched)
  }

  /**
   * The strip for the swipe gestures at the bottom of the screen, up to [maxHeight]. It shows the
   * app through it, so a cover goes on under it, and swipes still work. The bar with buttons is
   * taller: it must stay usable.
   */
  fun isGestureBar(r: Rect, screenBottom: Int, maxHeight: Int): Boolean =
    r.bottom == screenBottom && r.height() <= maxHeight && r.width() > r.height() * 4

  /** Never over what is above the window: another app, the notification shade, the keyboard. */
  private fun cover(window: Int, d: SectionDetector, areas: List<Rect>, above: List<Rect>, blocker: () -> String?): List<CoverRect> {
    if (areas.isEmpty()) return emptyList()
    val profile = blocker() ?: return emptyList()
    val pieces = above.fold(areas) { left, hole -> left.flatMap { it.minus(hole) } }
    val largest = pieces.maxByOrNull { it.width().toLong() * it.height() }
    return pieces.mapIndexed { i, r -> CoverRect("$window/${d.section.id}/$i", r, profile.takeIf { r === largest }) }
  }
}
