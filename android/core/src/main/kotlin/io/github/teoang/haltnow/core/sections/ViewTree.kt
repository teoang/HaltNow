@file:OptIn(UsersOwn::class)

package io.github.teoang.haltnow.core.sections

import io.github.teoang.haltnow.core.UsersOwn

/** A rectangle in a window. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
  val width get() = right - left
  val height get() = bottom - top
  val isEmpty get() = width <= 0 || height <= 0
  val area get() = if (isEmpty) 0L else width.toLong() * height

  fun has(x: Int, y: Int) = x in left until right && y in top until bottom
  fun has(o: Box) = o.left >= left && o.top >= top && o.right <= right && o.bottom <= bottom
  fun cutTo(o: Box) = Box(maxOf(left, o.left), maxOf(top, o.top), minOf(right, o.right), minOf(bottom, o.bottom))
}

/** A view as it was when the window was read. */
class ViewNode(
  /** Its place in [ViewTree.nodes], -1 for the first. */
  val parent: Int,
  /** The class, without its package. */
  val kind: String,
  val box: Box,
  val id: String? = null,
  val text: String? = null,
  val description: String? = null,
  val isShown: Boolean = true,
  val isSelected: Boolean = false,
  val isClickable: Boolean = false,
  val scrolls: Boolean = false,
  /** A text field: what is typed is never looked at. */
  val isField: Boolean = false,
) {
  val label: String? get() = if (isField) null else text?.trim()?.ifEmpty { null } ?: description?.trim()?.ifEmpty { null }
}

/** The views of a window, each one after the view it is in. */
class ViewTree(val width: Int, val height: Int, val nodes: List<ViewNode>) {
  private val children: List<List<Int>> by lazy {
    val out = List(nodes.size) { ArrayList<Int>() }
    nodes.forEachIndexed { i, n -> if (n.parent >= 0) out[n.parent] += i }
    out
  }

  fun childrenOf(i: Int): List<Int> = children[i]

  /** [i], then the view it is in, and so on up to the window. */
  fun upFrom(i: Int): Sequence<Int> = generateSequence(i) { nodes[it].parent.takeIf { p -> p >= 0 } }

  /** Its own label, or the first one inside it. */
  fun labelOf(i: Int): String? {
    nodes[i].label?.let { return it }
    for (c in children[i]) labelOf(c)?.let { return it }
    return null
  }

  /** Its own label, or the distinct visible labels inside it (stopping at each labeled child). */
  fun labelsIn(i: Int, limit: Int = 5): List<String> {
    val out = ArrayList<String>()
    val seen = HashSet<String>()
    fun visit(k: Int) {
      if (out.size >= limit) return
      val n = nodes[k]
      if (n.isField || (k != i && !n.isShown)) return
      val own = n.label?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
      if (own != null) {
        if (seen.add(own.lowercase())) out += own
        return
      }
      for (c in children[k]) visit(c)
    }
    visit(i)
    return out
  }
}

/** Finds [CustomSection]s in a [ViewTree], and makes the marks to find them again. Pure functions. */
object ViewFinder {

  /** What to cover for [target], nothing when it isn't on the screen. */
  fun hides(target: SectionTarget, tree: ViewTree): List<Box> {
    if (tree.nodes.isEmpty()) return emptyList()
    val window = Box(0, 0, tree.width, tree.height)
    val boxes = when (target) {
      is SectionTarget.OneView -> find(tree, target.mark).map { tree.nodes[it].box }
      is SectionTarget.Page -> if (isOpen(tree, target.signs)) listOf(pageArea(tree, target.signs)) else emptyList()
      is SectionTarget.Words -> words(tree, target)
    }.map { it.cutTo(window) }.filter { !it.isEmpty }.distinct()
    return boxes.filter { b -> boxes.none { it != b && it.has(b) } }.take(MAX_BOXES)
  }

  /** Whether the page that [target] hides as a whole is on the screen. */
  fun isPageOpen(target: SectionTarget, tree: ViewTree): Boolean = when (target) {
    is SectionTarget.OneView -> false
    is SectionTarget.Page -> isOpen(tree, target.signs)
    is SectionTarget.Words -> target.wholePage && withWords(tree, target).isNotEmpty()
  }

  // ---- One view ----

  /** The views at a point, the smallest first: what "smaller" and "larger" go through. */
  fun at(tree: ViewTree, x: Int, y: Int): List<Int> = tree.nodes.indices
    .filter { tree.nodes[it].isShown && tree.nodes[it].box.has(x, y) }
    // The inner one of two as large: it says more about what is there.
    .sortedWith(compareBy<Int> { tree.nodes[it].box.area }.thenByDescending { it })
    .distinctBy { tree.nodes[it].box }

  /** How to find view [i] again. [all]: with those like it, like the same button of every post. */
  fun mark(tree: ViewTree, i: Int, all: Boolean = false): ViewMark {
    val n = tree.nodes[i]
    if (n.id != null) {
      val same = tree.nodes.indices.filter { tree.nodes[it].id == n.id && tree.nodes[it].kind == n.kind }
      if (all || same.size == 1) return ViewMark(n.kind, id = n.id)
      val label = stableLabel(tree, i)
      if (label != null && same.count { tree.labelOf(it).equals(label, ignoreCase = true) } == 1) return ViewMark(n.kind, id = n.id, label = label)
    } else if (!all) {
      val label = stableLabel(tree, i)
      if (label != null && tree.nodes.indices.count { tree.nodes[it].kind == n.kind && tree.labelOf(it).equals(label, ignoreCase = true) } == 1) {
        return ViewMark(n.kind, label = label)
      }
    }
    return byPath(tree, i, all)
  }

  private fun byPath(tree: ViewTree, i: Int, all: Boolean): ViewMark {
    val up = tree.upFrom(i).toList()
    val anchor = up.drop(1).firstOrNull { a -> tree.nodes[a].id.let { id -> id != null && tree.nodes.count { it.id == id } == 1 } }
    val chain = up.takeWhile { it != anchor }.filter { tree.nodes[it].parent >= 0 }.reversed()
    // The one that changes from a post to the next is the child of the list.
    val item = if (!all) null else chain.lastOrNull { tree.nodes[tree.nodes[it].parent].scrolls } ?: chain.lastOrNull()
    val steps = chain.map { c ->
      val kind = tree.nodes[c].kind
      val index = tree.childrenOf(tree.nodes[c].parent).filter { tree.nodes[it].kind == kind }.indexOf(c)
      ViewMark.Step(kind, index.takeIf { c != item })
    }
    return ViewMark(tree.nodes[i].kind, id = tree.nodes[i].id, from = anchor?.let { tree.nodes[it].id }, path = steps)
  }

  fun find(tree: ViewTree, mark: ViewMark): List<Int> {
    val path = mark.path
    val found = if (path != null) {
      var at = if (mark.from != null) tree.nodes.indices.filter { tree.nodes[it].id == mark.from } else listOf(0)
      for (step in path) {
        at = at.flatMap { p ->
          val same = tree.childrenOf(p).filter { tree.nodes[it].kind == step.kind }
          if (step.index == null) same else listOfNotNull(same.getOrNull(step.index))
        }
      }
      at.filter { mark.id == null || tree.nodes[it].id == mark.id }
    } else {
      tree.nodes.indices.filter { i ->
        val n = tree.nodes[i]
        n.kind == mark.kind && (mark.id == null || n.id == mark.id) &&
          (mark.label == null || tree.labelOf(i).equals(mark.label, ignoreCase = true))
      }
    }
    return found.filter { tree.nodes[it].isShown && !tree.nodes[it].box.isEmpty }
  }

  /** Not with numbers, which change by themselves ("3 new"). */
  private fun stableLabel(tree: ViewTree, i: Int): String? = tree.labelOf(i)?.takeIf(::isStable)

  private fun isStable(label: String) = label.length <= MAX_LABEL && label.any { it.isLetter() } && label.none { it.isDigit() }

  // ---- A page ----

  /** What could tell the page in [tree] from the others, the best first. */
  fun signs(tree: ViewTree): List<PageSign> {
    val out = LinkedHashSet<Pair<PageSign, Int>>()
    val inside = BooleanArray(tree.nodes.size)
    tree.nodes.forEachIndexed { i, n ->
      inside[i] = n.parent >= 0 && (inside[n.parent] || tree.nodes[n.parent].scrolls)
      if (!n.isShown || n.isField) return@forEachIndexed
      if (n.isSelected) stableLabel(tree, i)?.let { out += PageSign(PageSign.Kind.SELECTED, it.lowercase()) to i }
      val label = n.label?.takeIf(::isStable)
      // A title can scroll away with its page, and can be the button of a menu.
      if (label != null && n.text != null && n.box.top < tree.height * TOP) out += PageSign(PageSign.Kind.TITLE, label.lowercase()) to i
      if (inside[i]) return@forEachIndexed
      if (n.id != null) out += PageSign(PageSign.Kind.ID, n.id) to i
      if (label != null) out += PageSign(PageSign.Kind.LABEL, label.lowercase()) to i
    }
    // Of the selected ones, the bar at the bottom says more than the filters of a page.
    return out.sortedWith(compareBy({ it.first.kind }, { (_, i) -> if (tree.nodes[i].box.top > tree.height * BOTTOM) 0 else 1 }, { it.second }))
      .map { it.first }.distinct()
  }

  /** The signs of [page] that none of [others] has. */
  fun signsOnlyIn(page: ViewTree, others: List<ViewTree>): List<PageSign> {
    val known = others.flatMapTo(HashSet()) { signs(it) }
    return signs(page).filter { it !in known }
  }

  private fun isOpen(tree: ViewTree, wanted: List<PageSign>): Boolean = wanted.isNotEmpty() && signs(tree).containsAll(wanted)

  /** What is in a page: its list, or all there is between the bars. What tells the page stays free. */
  fun pageArea(tree: ViewTree, signs: List<PageSign> = emptyList()): Box {
    val w = tree.width
    val h = tree.height
    val lists = tree.nodes.filter { it.isShown && it.scrolls && it.box.width > w / 2 && it.box.height > h * LIST_LEAST }
    val largest = lists.maxOfOrNull { it.box.area } ?: 0
    // Tabs are often a list of pages with the real list inside.
    val list = lists.lastOrNull { it.box.area >= largest * INNER_LEAST }
    var top = list?.box?.top ?: (h * BAR).toInt()
    var bottom = list?.box?.bottom ?: h
    val free = tree.nodes.filterIndexed { i, n ->
      n.isShown && signs.any { s ->
        when (s.kind) {
          PageSign.Kind.SELECTED -> n.isSelected && tree.labelOf(i).equals(s.value, ignoreCase = true)
          PageSign.Kind.TITLE -> n.box.top < h * TOP && n.label.equals(s.value, ignoreCase = true)
          else -> false
        }
      }
    }
    for (n in free) {
      if (n.box.bottom < h * 0.35) top = maxOf(top, n.box.bottom)
      if (n.box.top > h * BOTTOM) bottom = minOf(bottom, n.box.top)
    }
    // A bar at the bottom with nothing selected: its buttons are side by side.
    tree.nodes.filter { it.isShown && it.isClickable && !it.box.isEmpty && it.box.top > h * 0.85 && it.box.width < w / 2 }
      .takeIf { it.size >= 2 }?.let { bar -> bottom = minOf(bottom, bar.minOf { it.box.top }) }
    // Without anything at the top to go by, the way back stays.
    if (top < h * 0.03) top = (h * BAR).toInt()
    return Box(list?.box?.left ?: 0, top, list?.box?.right ?: w, bottom)
  }

  // ---- Words ----

  private fun withWords(tree: ViewTree, target: SectionTarget.Words): List<Int> {
    val patterns = target.words.mapNotNull(::pattern)
    if (patterns.isEmpty()) return emptyList()
    return tree.nodes.indices.filter { i ->
      val n = tree.nodes[i]
      n.isShown && !n.isField && listOfNotNull(n.text, n.description).any { t -> patterns.any { it.containsMatchIn(t) } }
    }
  }

  private fun words(tree: ViewTree, target: SectionTarget.Words): List<Box> {
    val found = withWords(tree, target)
    if (target.wholePage) return if (found.isEmpty()) emptyList() else listOf(pageArea(tree))
    return found.map { item(tree, it) }
  }

  /** The button or the post that view [i] is a part of. */
  private fun item(tree: ViewTree, i: Int): Box {
    val label = tree.nodes[i].label.orEmpty()
    if (label.length <= MAX_LABEL) {
      tree.upFrom(i).take(4).firstOrNull { tree.nodes[it].isClickable }?.let {
        if (tree.nodes[it].box.height < tree.height * BUTTON_MOST) return tree.nodes[it].box
      }
    }
    val up = tree.upFrom(i).toList()
    val list = up.indexOfFirst { tree.nodes[it].scrolls }
    if (list <= 0) return tree.nodes[i].box
    // A page that scrolls as one piece has everything in one view: its parts are the posts.
    val at = if (tree.childrenOf(up[list]).size == 1) list - 2 else list - 1
    val post = tree.nodes[up[maxOf(at, 0)]].box.cutTo(tree.nodes[up[list]].box)
    return if (post.isEmpty) tree.nodes[i].box else post
  }

  /** A whole word, in any letter case: "art" isn't in "party". */
  private fun pattern(word: String): Regex? {
    val w = word.trim().ifEmpty { return null }
    val quoted = Regex.escape(w)
    // Written without spaces between words, so a word has no edges.
    val joined = w.any { Character.UnicodeScript.of(it.code) in NO_SPACES }
    return Regex(if (joined) quoted else "(?<![\\p{L}\\p{N}])$quoted(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
  }

  private val NO_SPACES = setOf(
    Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
    Character.UnicodeScript.HANGUL, Character.UnicodeScript.THAI, Character.UnicodeScript.LAO,
    Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
  )

  private const val MAX_LABEL = 40
  private const val MAX_BOXES = 40
  /** Where titles are, and bars, as a part of the height. */
  private const val TOP = 0.2
  private const val BOTTOM = 0.75
  private const val BAR = 0.12
  private const val LIST_LEAST = 0.35
  private const val INNER_LEAST = 0.7
  private const val BUTTON_MOST = 0.15
}
