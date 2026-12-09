package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * One full-screen accessibility overlay with Compose content. It covers the whole screen,
 * status and navigation bars included, and takes every touch, so nothing behind it can be
 * used while it is shown.
 */
class OverlayHost(private val service: AccessibilityService) {

  private val wm = service.getSystemService(WindowManager::class.java)
  private var view: ComposeView? = null
  private var owner: Owner? = null

  val isShown get() = view != null

  fun show(content: @Composable () -> Unit) {
    view?.let { it.setContent(content); return }
    val o = Owner().also { owner = it }
    val v = ComposeView(service).apply {
      setViewTreeLifecycleOwner(o)
      setViewTreeSavedStateRegistryOwner(o)
      setContent(content)
    }
    val lp = WindowManager.LayoutParams(
      WindowManager.LayoutParams.MATCH_PARENT,
      WindowManager.LayoutParams.MATCH_PARENT,
      WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
      // Not focusable: Back from the guard must reach the page underneath, not the banner.
      // Being full screen, it still receives every touch.
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
      title = "HaltNow"
    }
    try {
      wm.addView(v, lp)
      view = v
      o.resume()
    } catch (_: Exception) {
      // The service is going away; the next event will try again.
      o.destroy()
      owner = null
    }
  }

  fun hide() {
    val v = view ?: return
    view = null
    try {
      wm.removeViewImmediate(v)
    } catch (_: Exception) {}
    owner?.destroy()
    owner = null
  }

  private class Owner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    init {
      saved.performRestore(Bundle())
      registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() { registry.currentState = Lifecycle.State.RESUMED }
    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
  }
}
