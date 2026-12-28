package io.github.teoang.haltnow.diagnostics

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.guard.sections.Screen
import io.github.teoang.haltnow.guard.sections.SectionDetectors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * While recording, writes what the screen is made of: the windows, the kind, id and position of
 * their views, and the sections found in them. It's what is needed when an app changes its screens,
 * or to support a new browser. Never their texts, only whether there is one and whether it's the
 * address of a website, and nothing inside a web page.
 *
 * On its own thread, when the windows stop moving and now and then while an app changes page.
 */
internal class ScreenShape(private val service: AccessibilityService) {

  private val thread = background("ScreenShape")
  private var next: Future<*>? = null
  private var last = ""
  /** When each screen was written, by what is in it: going back to one, or scrolling it, takes a line. */
  private val written = HashMap<String, String>()

  private val look = Runnable {
    runCatching {
      val shape = service.windows.joinToString("\n", transform = ::describe)
      if (shape != last) DiagnosticLog.detail("screen") { shape }
      last = shape
    }
    // Android keeps what was read, and gives it to the guard too: it must read the screen by itself.
    runCatching { service.clearCache() }
  }

  /** The windows changed: looks once they stop. */
  fun changed() {
    next?.cancel(false)
    next = thread.schedule(look, STILL_MS, TimeUnit.MILLISECONDS)
  }

  /** Doesn't wait for it to stop: a video never does. */
  fun contentChanged() {
    if (next?.isDone == false) return
    next = thread.schedule(look, CONTENT_MS, TimeUnit.MILLISECONDS)
  }

  fun stop() {
    thread.shutdownNow()
  }

  private fun describe(w: AccessibilityWindowInfo): String = buildString {
    val root = w.root
    val pkg = root?.packageName?.toString()
    append("window ${w.id} type ${w.type} layer ${w.layer} $pkg ${bounds(Rect().also(w::getBoundsInScreen))}")
    if (w.isFocused) append(" focused")
    if (w.isActive) append(" active")
    if (w.isInPictureInPictureMode) append(" pip")
    if (root == null || w.type != AccessibilityWindowInfo.TYPE_APPLICATION || pkg == service.packageName) return@buildString
    append(sections(pkg, root))
    val names = sortedSetOf<String>()
    val views = views(root, names)
    val screen = "$pkg ${bounds(Rect().also(w::getBoundsInScreen))} $names"
    val before = written[screen]
    if (before != null) append("\n same views as at $before") else append(views)
    // A log can go on for days.
    if (written.size > MAX_KNOWN) written.clear()
    if (before == null) written[screen] = DiagnosticText.time(System.currentTimeMillis())
  }

  /** What HaltNow recognizes in an app with sections, whether or not it's blocked. */
  private fun sections(pkg: String?, root: AccessibilityNodeInfo): String {
    val all = SectionDetectors.all.filter { pkg in it.section.app.packages }.ifEmpty { return "" }
    val screen = Screen(root)
    val (found, not) = all.partition { d -> runCatching { d.hides?.invoke(screen)?.isNotEmpty() == true || d.leaves?.invoke(screen) == true }.getOrDefault(false) }
    return ", sections found ${found.map { it.section }}, not found ${not.map { it.section }}"
  }

  /** [names] gets the ids there are, which tell one screen from another. */
  private fun views(root: AccessibilityNodeInfo, names: MutableSet<String>): String = buildString {
    var left = MAX_NODES
    fun add(n: AccessibilityNodeInfo, depth: Int) {
      if (left-- <= 0) return
      val isAddress = Browsers.hostFromBar(n.text, focused = false) != null || Browsers.addressInDescription(n.contentDescription) != null
      val id = n.viewIdResourceName?.takeIf { ID.matches(it) || isAddress && TAG.matches(it) }?.substringAfter(":id/")
      append("\n").repeat(depth + 1) { append(' ') }
      val kind = n.className?.toString()?.substringAfterLast('.')
      append(kind)
      if (id != null) append(" #$id")
      append(' ').append(bounds(Rect().also(n::getBoundsInScreen)))
      if (!n.isVisibleToUser) append(" hidden")
      if (n.isSelected) append(" selected")
      if (n.isScrollable) append(" scrolls")
      if (n.isClickable) append(" button")
      if (n.isEditable) append(" field")
      if (isAddress) append(" WEBSITE ADDRESS") else if (!n.text.isNullOrEmpty()) append(" text")
      if (!n.contentDescription.isNullOrEmpty()) append(" described")
      names += "${id ?: kind}${if (n.isSelected) "*" else ""}${if (isAddress) "@" else ""}"
      if (n.className == WEB_VIEW) return
      for (i in 0 until n.childCount) n.getChild(i)?.let { add(it, depth + 1) }
    }
    add(root, 0)
  }

  private fun bounds(r: Rect) = "${r.left},${r.top}-${r.right},${r.bottom}"

  private companion object {
    const val STILL_MS = 700L
    const val CONTENT_MS = 3_000L
    const val MAX_NODES = 1_000
    const val MAX_KNOWN = 300
    const val WEB_VIEW = "android.webkit.WebView"
    /** An id written in the app's own resources. A Compose tag or a page's id could hold anything. */
    val ID = Regex("""[\w.]+:id/\w+""")
    /** The Compose tag of an address bar, like Firefox's. */
    val TAG = Regex("[A-Za-z_]{1,60}")
  }
}

private inline fun StringBuilder.repeat(times: Int, action: StringBuilder.() -> Unit): StringBuilder {
  kotlin.repeat(times) { action() }
  return this
}
