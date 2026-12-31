package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.content.pm.ActivityInfo
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.teoang.haltnow.core.Banner
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.LocalWindowType

/**
 * One full-screen accessibility overlay with Compose content. It covers the whole screen,
 * status and navigation bars included, and takes every touch, so nothing behind it can be
 * used while it is shown.
 *
 * A lightweight [FrameLayout] window is attached ahead of time ([prepare]) and parked at one
 * transparent pixel, without paying for Compose initialization during boot. Showing is two steps:
 * first a resize of the empty window, whose plain background in the banner's color covers the
 * screen and takes every touch on the very next frame; then, one frame later, the Compose banner
 * itself. The cover never waits for Compose. [warmUp] attaches Compose after startup settles so
 * the first real banner doesn't pay for loading classes, fonts and vectors.
 */
class OverlayHost(private val service: AccessibilityService) {

  private val wm = service.getSystemService(WindowManager::class.java)
  private var host: FrameLayout? = null
  private var compose: ComposeView? = null
  private var owner: OverlayOwner? = null
  private var content by mutableStateOf<(@Composable () -> Unit)?>(null)
  /** The banner to put in once the cover is on screen; the latest request wins. */
  private var next: (@Composable () -> Unit)? = null

  /** Also read by the thread of [io.github.teoang.haltnow.guard.sections.SectionWatcher]. */
  @Volatile
  var isShown = false
    private set

  /** The banner's own color, so the cover already looks like it. Black until a banner tells it. */
  @Volatile
  var coverColor = OPAQUE
    set(value) { field = value or OPAQUE }

  internal val rootView: FrameLayout? get() = host

  // 1 px, not 0: a window brought back from zero size is never drawn again.
  private val parked = params(1, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
  private val covering = params(WindowManager.LayoutParams.MATCH_PARENT, 0)
  /** [covering], but turning with the phone and not with what is behind it. See [turnWithPhone]. */
  private val turning = params(WindowManager.LayoutParams.MATCH_PARENT, 0).apply {
    screenOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
  }
  private var opaque = false

  /**
   * Attaches the lightweight parked window. Safe to call again: it only acts when there is no
   * window yet.
   */
  fun prepare() {
    if (host != null) return
    val h = FrameLayout(service)
    try {
      wm.addView(h, parked)
      host = h
    } catch (e: Exception) {
      // The service is going away; the next show() will try again.
      DiagnosticLog.error("block screen, window", e)
    }
  }

  /**
   * Attaches the Compose runtime inside the parked window and composes each of [banners] once while
   * parked, so the first real banner doesn't pay for loading classes, fonts and vectors. They are
   * laid out as large as the screen: in the parked window's one pixel most of them is left out.
   */
  fun warmUp(vararg banners: @Composable () -> Unit) {
    prepare()
    val h = host ?: return
    if (compose != null) return
    ensureCompose(h)
    if (isShown) return
    val screen = wm.currentWindowMetrics.bounds
    compose?.layoutParams = FrameLayout.LayoutParams(screen.width(), screen.height())
    warmNext(h, banners.toList())
  }

  /** One at a time, so the main thread is never busy for long. A real banner ends it. */
  private fun warmNext(h: FrameLayout, banners: List<@Composable () -> Unit>) {
    if (isShown || h !== host) return
    content = banners.firstOrNull()
    if (banners.isEmpty()) fill() else h.postDelayed({ warmNext(h, banners.drop(1)) }, 500)
  }

  /** Compose as large as the window again, whatever its size. */
  private fun fill() {
    val v = compose ?: return
    if (v.layoutParams.width == FrameLayout.LayoutParams.MATCH_PARENT) return
    v.layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
  }

  private fun ensureCompose(h: FrameLayout) {
    if (compose != null) return
    val o = OverlayOwner()
    h.setViewTreeLifecycleOwner(o)
    h.setViewTreeSavedStateRegistryOwner(o)
    val v = ComposeView(service).apply {
      setContent {
        CompositionLocalProvider(
          // Sheets and dialogs of a banner open over it, in windows of the same kind.
          LocalWindowType provides WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
          LocalHaptics provides ::haptic,
        ) { content?.invoke() }
      }
    }
    try {
      h.addView(
        v,
        FrameLayout.LayoutParams(
          FrameLayout.LayoutParams.MATCH_PARENT,
          FrameLayout.LayoutParams.MATCH_PARENT,
        ),
      )
      compose = v
      owner = o
      o.resume()
    } catch (e: Exception) {
      DiagnosticLog.error("block screen, content", e)
      o.destroy()
    }
  }

  /**
   * [opaque] is for an app that can't be sent away (a pinned app). It leaves the navigation
   * bar free: with 3-button navigation, holding Back and
   * Overview there is the only way to unpin.
   */
  fun show(opaque: Boolean = false, content: @Composable () -> Unit) {
    prepare()
    val h = host ?: return
    next = content
    if (isShown && opaque == this.opaque) {
      if (this.content != null) {
        ensureCompose(h)
        this.content = content
      }
      return
    }
    if (!isShown) this.content = null
    fill()
    try {
      h.setBackgroundColor(coverColor)
      if (!opaque) turnWithPhone(h)
      wm.updateViewLayout(h, if (opaque) aboveNavigationBar() else covering)
      this.opaque = opaque
      if (!isShown) {
        isShown = true
        Choreographer.getInstance().postFrameCallback {
          if (isShown) {
            ensureCompose(h)
            this.content = next
          }
        }
      } else if (this.content != null) {
        // Already on screen, only the cover changed (a pinned app was let go): swap the banner too.
        ensureCompose(h)
        this.content = content
      }
    } catch (e: Exception) {
      DiagnosticLog.error("block screen, show", e)
    }
  }

  /**
   * Most Home screens are portrait only: with the phone held sideways, the banner would turn with
   * them and lie on its side. Turning the screen takes time, so it is asked for only once the
   * cover has been drawn: the block never waits for it.
   */
  private fun turnWithPhone(h: FrameLayout) {
    val asked = SystemClock.uptimeMillis()
    h.viewTreeObserver.registerFrameCommitCallback {
      val drawn = SystemClock.uptimeMillis()
      DiagnosticLog.log("banner") { "on the screen after ${drawn - asked} ms" }
      h.post {
        if (!isShown || opaque || h !== host) return@post
        try {
          wm.updateViewLayout(h, turning)
        } catch (_: Exception) {}
      }
    }
  }

  /** A vibration from the cover, following the phone's touch vibration setting (#37). */
  fun haptic(feedback: Int) {
    host?.performHapticFeedback(feedback)
  }

  /**
   * Strong double buzz for bypass attempts (Strict mode), clearly stronger than the
   * standard touch haptic used for regular app/website blocks. On purpose it ignores the touch
   * vibration setting and is stronger than the light REJECT that Settings gives for Reset or
   * Uninstall: there you only pressed a button, here you are trying to get around a block.
   */
  fun strongBypassBuzz() {
    val vibrator = service.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
    val attrs = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build()
    runCatching { vibrator.vibrate(bypassVibrationEffect(), attrs) }
  }

  /** The whole screen but the navigation bar, wherever it is. */
  private fun aboveNavigationBar(): WindowManager.LayoutParams {
    val metrics = wm.currentWindowMetrics
    val bounds = metrics.bounds
    val nav = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
    return params(0, 0).apply {
      x = nav.left
      y = 0
      width = bounds.width() - nav.left - nav.right
      height = bounds.height() - nav.bottom
    }
  }

  fun hide() {
    content = null
    next = null
    if (!isShown) return
    isShown = false
    opaque = false
    val h = host ?: return
    try {
      h.setBackgroundColor(0)
      wm.updateViewLayout(h, parked)
    } catch (e: Exception) {
      DiagnosticLog.error("block screen, hide", e)
    }
  }

  /** Removes the window for good (service stopping). */
  fun destroy() {
    content = null
    next = null
    isShown = false
    val h = host ?: return
    host = null
    compose = null
    try {
      wm.removeViewImmediate(h)
    } catch (_: Exception) {}
    owner?.destroy()
    owner = null
  }

  private fun params(size: Int, extraFlags: Int) = WindowManager.LayoutParams(
    size,
    size,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    // Not focusable: Back from the guard must reach the page underneath, not the banner.
    // Being full screen when shown, it still receives every touch.
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
      WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
      WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
      WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
      extraFlags,
    PixelFormat.TRANSLUCENT,
  ).apply {
    gravity = Gravity.TOP or Gravity.START
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    // No window animation: the banner must be there on the very next frame.
    windowAnimations = 0
    title = "HaltNow"
  }

  private companion object {
    const val OPAQUE = 0xFF000000.toInt()
  }
}

/** What Compose needs from an Activity, for the windows of the service. */
internal class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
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

/** Full-amplitude double buzz ("no-no") for Strict mode attempts. */
internal val BYPASS_VIBRATION_TIMINGS = longArrayOf(0L, 110L, 70L, 180L)
internal val BYPASS_VIBRATION_AMPLITUDES = intArrayOf(0, 255, 0, 255)

internal fun bypassVibrationEffect(): VibrationEffect =
  VibrationEffect.createWaveform(BYPASS_VIBRATION_TIMINGS, BYPASS_VIBRATION_AMPLITUDES, -1)

internal fun triggerBannerFeedback(
  banner: Banner,
  onBlockHaptic: (Int) -> Unit,
  onBypassBuzz: () -> Unit,
) {
  if (banner == Banner.Protected) onBypassBuzz()
  else onBlockHaptic(HapticFeedbackConstants.REJECT)
}
