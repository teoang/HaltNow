package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class AppWindow(val pkg: String, val id: Int, val bounds: Rect, val focused: Boolean, val active: Boolean, val pip: Boolean, val root: AccessibilityNodeInfo)

/** The app windows on screen at one moment, topmost first. */
class AppsOnScreen private constructor(
  val windows: List<AppWindow>,
  /** Some windows have no content yet: which app they are of isn't known. */
  val unread: Boolean,
) {
  val packages: Set<String> = windows.mapTo(HashSet()) { it.pkg }

  /** The focused app window on the default display; falls back to the topmost app window. */
  val top: AppWindow? = windows.firstOrNull { it.focused } ?: windows.firstOrNull { it.active } ?: windows.firstOrNull()

  companion object {
    fun read(service: AccessibilityService): AppsOnScreen {
      var unread = false
      val windows = service.windows.mapNotNull { w ->
        if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@mapNotNull null
        val root = w.root
        val pkg = root?.packageName?.toString()
        if (root == null || pkg == null) {
          unread = true
          return@mapNotNull null
        }
        AppWindow(pkg, w.id, Rect().also(w::getBoundsInScreen), w.isFocused, w.isActive, w.isInPictureInPictureMode, root)
      }
      return AppsOnScreen(windows, unread)
    }
  }
}
