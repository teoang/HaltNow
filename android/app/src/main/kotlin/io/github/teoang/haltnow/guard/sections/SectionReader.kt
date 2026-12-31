package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.ViewFinder
import io.github.teoang.haltnow.core.sections.ViewTree
import io.github.teoang.haltnow.diagnostics.Shown
import java.time.ZoneOffset

/**
 * The sections blocked at one moment. Immutable, so another thread can use it. In the apps of
 * [neverIn], like the launcher, nothing the user chose by themselves is hidden.
 */
class SectionRules(private val state: AppState, private val c: Conditions, neverIn: Set<String> = emptySet()) {
  val theme: ThemeMode = state.settings.theme

  private val blockers: Map<SectionDetector, Profile> =
    if (state.profiles.all { it.sections.isEmpty() }) emptyMap()
    else SectionDetectors.all.mapNotNull { d -> BlockEngine.sectionBlocker(state, c, d.section)?.let { d to it } }.toMap()

  private val byPackage: Map<String, List<SectionDetector>> =
    blockers.keys.flatMap { d -> d.section.app.packages.map { it to d } }.groupBy({ it.first }, { it.second })

  private val custom: Map<String, List<Pair<CustomSection, Profile>>> =
    BlockEngine.customSections(state, c).filter { it.first.packageName !in neverIn }.groupBy { it.first.packageName }

  val isEmpty: Boolean get() = byPackage.isEmpty() && custom.isEmpty()

  /** Whether something of [pkg] is hidden. */
  fun has(pkg: String?): Boolean = pkg in byPackage || pkg in custom

  /** What the user chose by themselves in [pkg], with the profile of each. */
  fun customIn(pkg: String?): List<Pair<CustomSection, Profile>> = custom[pkg].orEmpty()

  /** What to look for in [pkg], nothing when none of its sections is blocked. */
  fun inApp(pkg: String?): List<SectionDetector> = byPackage[pkg].orEmpty()

  /** Whether [other] hides the same, for the same profiles and in the same theme. */
  fun sameAs(other: SectionRules): Boolean = blockers == other.blockers && custom == other.custom && theme == other.theme

  /** The profile that blocks what [screen] shows of [d]'s section, null when it is an exception. */
  fun blocker(d: SectionDetector, screen: Screen): Profile? = BlockEngine.sectionBlocker(state, c, d.section, d.open(screen))

  companion object {
    val NONE = SectionRules(AppState(), Conditions(0, ZoneOffset.UTC))
  }
}

/** Turns the windows on screen into what to cover and whether to leave. No state of its own, no Android service. */
internal object SectionReader {

  /** An app's window. [root] is null while it has no content yet. */
  class Window(val id: Int, val root: AccessibilityNodeInfo?)

  /**
   * [covers] by window, for all those where something could be covered, maybe later. [leave]: a
   * section that can't be covered is open. [watched]: something to look at again soon. [found]: what
   * each window that could be read shows, for the log.
   */
  class Result(val covers: Map<Int, WindowCovers>, val leave: Boolean, val watched: Boolean, val found: Map<Int, Found>)

  /**
   * [before] are the covers now: a window that can't be read, or is hidden by another one, keeps its
   * own. [pages] learns where the user's own are. [screenOf] prepares a window for the detectors.
   */
  fun read(
    windows: List<Window>,
    rules: SectionRules,
    before: Map<Int, WindowCovers>,
    pages: KnownPages = KnownPages(),
    screenOf: (AccessibilityNodeInfo) -> Screen = ::Screen,
  ): Result {
    val covers = LinkedHashMap<Int, WindowCovers>()
    val found = LinkedHashMap<Int, Found>()
    var leave = false
    var watched = false
    for (w in windows) {
      if (w.root == null) {
        watched = true
        before[w.id]?.let { covers[w.id] = it }
        continue
      }
      val pkg = w.root.packageName?.toString()
      if (!rules.has(pkg)) continue
      val detectors = rules.inApp(pkg)
      val custom = rules.customIn(pkg)
      watched = true
      val screen = screenOf(w.root)
      if (detectors.any { d -> d.leaves?.invoke(screen) == true && rules.blocker(d, screen) != null }) leave = true
      if (detectors.none { it.hides != null } && custom.isEmpty()) continue
      val sections = LinkedHashSet<Any>()
      val known = detectors.flatMap { d -> cover(d, screen, rules).also { if (it.isNotEmpty()) sections += d.section } }
      val tree = if (custom.isEmpty()) null else ViewTrees.read(screen)
      val chosen = tree?.let { t ->
        custom.flatMap { (s, profile) -> cover(s, t, screen, profile, pages).also { if (it.isNotEmpty()) sections += s } }.distinctBy { it.bounds }
      }.orEmpty()
      val areas = known + chosen
      val now = before[w.id]
      if (areas.isEmpty() && now != null && now.areas.isNotEmpty() && !isInView(w.root)) {
        covers[w.id] = now
        continue
      }
      covers[w.id] = WindowCovers(screen.bounds.width(), screen.bounds.height(), areas)
      found[w.id] = Found(sections, tree?.nodes?.size ?: 0, screen.notVisible)
    }
    return Result(covers, leave, watched, found)
  }

  /**
   * The windows without covers where one of the [pages] known from before just opened. A few quick
   * questions: [read] comes right after, and has the last word.
   */
  fun readKnown(windows: List<Window>, rules: SectionRules, before: Map<Int, WindowCovers>, pages: KnownPages): Result {
    val covers = LinkedHashMap<Int, WindowCovers>()
    val found = LinkedHashMap<Int, Found>()
    for (w in windows) {
      val custom = rules.customIn(w.root?.packageName?.toString())
      if (w.root == null || custom.isEmpty() || before[w.id]?.areas?.isNotEmpty() == true) continue
      val screen = Screen(w.root)
      val open = custom.map { (s, profile) -> s to named(pages.find(s, screen), profile) }.filter { it.second.isNotEmpty() }
      if (open.isEmpty()) continue
      covers[w.id] = WindowCovers(screen.bounds.width(), screen.bounds.height(), open.flatMap { it.second }.distinctBy { it.bounds })
      found[w.id] = Found(open.mapTo(LinkedHashSet()) { it.first }, views = 0, screen.notVisible)
    }
    return Result(covers, leave = false, watched = covers.isNotEmpty(), found)
  }

  /** False under the notification shade or in Recents: there all the views of an app say they aren't visible. */
  private fun isInView(root: AccessibilityNodeInfo): Boolean = root.refresh() && root.isVisibleToUser

  private fun cover(d: SectionDetector, screen: Screen, rules: SectionRules): List<CoverRect> {
    val areas = d.hides?.invoke(screen).orEmpty()
    if (areas.isEmpty()) return emptyList()
    return rules.blocker(d, screen)?.let { named(areas, it) }.orEmpty()
  }

  private fun cover(s: CustomSection, tree: ViewTree, screen: Screen, by: Profile, pages: KnownPages): List<CoverRect> {
    val from = screen.bounds
    val areas = ViewFinder.hides(s.target, tree).map { Rect(it.left, it.top, it.right, it.bottom).apply { offset(from.left, from.top) } }
    pages.learn(s, screen, areas)
    return named(areas, by)
  }

  /** Who hides them is written on the largest one. */
  private fun named(areas: List<Rect>, by: Profile): List<CoverRect> {
    val largest = areas.maxByOrNull { it.width().toLong() * it.height() }
    return areas.map { CoverRect(it, if (it === largest) Shown.plain(Shown.name(by)) else null) }
  }
}
