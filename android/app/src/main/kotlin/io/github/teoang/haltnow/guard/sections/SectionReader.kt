package io.github.teoang.haltnow.guard.sections

import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.diagnostics.Shown
import java.time.ZoneOffset

/** The sections blocked at one moment. Immutable, so another thread can use it. */
class SectionRules(private val state: AppState, private val c: Conditions) {
  private val blockers: Map<SectionDetector, Profile> =
    if (state.profiles.all { it.sections.isEmpty() }) emptyMap()
    else SectionDetectors.all.mapNotNull { d -> BlockEngine.sectionBlocker(state, c, d.section)?.let { d to it } }.toMap()

  private val byPackage: Map<String, List<SectionDetector>> =
    blockers.keys.flatMap { d -> d.section.app.packages.map { it to d } }.groupBy({ it.first }, { it.second })

  val isEmpty: Boolean get() = byPackage.isEmpty()

  /** What to look for in [pkg], nothing when none of its sections is blocked. */
  fun inApp(pkg: String?): List<SectionDetector> = byPackage[pkg].orEmpty()

  /** Whether [other] hides the same, for the same profiles. */
  fun sameAs(other: SectionRules): Boolean = blockers == other.blockers

  /** The profile that blocks what [screen] shows of [d]'s section, null when it is an exception. */
  fun blocker(d: SectionDetector, screen: Screen): Profile? = BlockEngine.sectionBlocker(state, c, d.section, d.open(screen))

  companion object {
    val NONE = SectionRules(AppState(), Conditions(0, ZoneOffset.UTC))
  }
}

/** Turns the windows on screen into what to cover and whether to leave. No state, no Android service. */
internal object SectionReader {

  /** An app's window. [root] is null while it has no content yet. */
  class Window(val id: Int, val root: AccessibilityNodeInfo?)

  /**
   * [covers] by window, for all those where something could be covered, maybe later. [leave]: a
   * section that can't be covered is open. [watched]: something to look at again soon.
   */
  class Result(val covers: Map<Int, WindowCovers>, val leave: Boolean, val watched: Boolean)

  /**
   * [before] are the covers now: a window that can't be read, or is hidden by another one, keeps its
   * own. [screenOf] prepares a window for the detectors.
   */
  fun read(
    windows: List<Window>,
    rules: SectionRules,
    before: Map<Int, WindowCovers>,
    screenOf: (AccessibilityNodeInfo) -> Screen = ::Screen,
  ): Result {
    val covers = LinkedHashMap<Int, WindowCovers>()
    var leave = false
    var watched = false
    for (w in windows) {
      if (w.root == null) {
        watched = true
        before[w.id]?.let { covers[w.id] = it }
        continue
      }
      val detectors = rules.inApp(w.root.packageName?.toString())
      if (detectors.isEmpty()) continue
      watched = true
      val screen = screenOf(w.root)
      if (detectors.any { d -> d.leaves?.invoke(screen) == true && rules.blocker(d, screen) != null }) leave = true
      if (detectors.none { it.hides != null }) continue
      val areas = detectors.flatMap { cover(it, screen, rules) }
      val now = before[w.id]
      covers[w.id] =
        if (areas.isEmpty() && now != null && now.areas.isNotEmpty() && !isInView(w.root)) now
        else WindowCovers(screen.bounds.width(), screen.bounds.height(), areas)
    }
    return Result(covers, leave, watched)
  }

  /** False under the notification shade or in Recents: there all the views of an app say they aren't visible. */
  private fun isInView(root: AccessibilityNodeInfo): Boolean = root.refresh() && root.isVisibleToUser

  private fun cover(d: SectionDetector, screen: Screen, rules: SectionRules): List<CoverRect> {
    val areas = d.hides?.invoke(screen).orEmpty()
    if (areas.isEmpty()) return emptyList()
    val profile = rules.blocker(d, screen)?.let { Shown.plain(Shown.name(it)) } ?: return emptyList()
    val largest = areas.maxBy { it.width().toLong() * it.height() }
    return areas.map { CoverRect(it, profile.takeIf { _ -> it === largest }) }
  }
}
