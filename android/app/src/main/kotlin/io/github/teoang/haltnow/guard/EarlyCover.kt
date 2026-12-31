package io.github.teoang.haltnow.guard

import android.graphics.PixelFormat
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import io.github.teoang.haltnow.core.TamperDetector
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe

/**
 * Covers a protected page of Settings before the main thread gets to it. It has a thread of its own,
 * which sees every event first, and a plain window in the banner's color: the banner comes up over it.
 *
 * Android holds the event that names a new window until that window is in its list, about 100 ms. The
 * window itself starts sending events before, and can already be read: so it is asked what it is.
 *
 * It only covers. [AntiTamper] decides by itself, closes the page and shows the banner; if it doesn't,
 * the cover goes away after [GIVE_UP_MS].
 */
internal class EarlyCover(private val service: GuardService, private val guard: () -> Guard?) {

  private val thread = HandlerThread("cover", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)
  private val main = Handler(Looper.getMainLooper())
  private val wm = service.getSystemService(WindowManager::class.java)
  val looper: Looper get() = thread.looper

  // Of this thread.
  private var view: View? = null
  private var closings = 0
  /** Windows of Settings already asked, or named by Android. */
  private val known = HashSet<Int>()

  @Volatile
  var isClosed = false
    private set

  /** The last closing the main thread knows about: uncovering never opens a later one. */
  private var closing = 0

  fun execute(r: Runnable) {
    handler.post(r)
  }

  /** Adds the window, parked. On this thread. */
  fun attach(): Unit = safe {
    if (view != null) return@safe
    val v = View(service)
    wm.addView(v, parked)
    view = v
  }

  /** On this thread. The main one gets [e] right after, also when Settings is slow to answer. */
  fun onEvent(e: AccessibilityEvent) {
    val anti = guard()?.anti
    safe { if (anti?.names(e) == true) close(e.eventTime) }
    main.post { guard()?.onEvent(e) }
    if (anti == null || !anti.isActive || e.packageName?.toString() != TamperDetector.SETTINGS || e.windowId < 0) return
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> known += e.windowId
      AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (known.add(e.windowId)) ask(anti, e)
    }
  }

  /** The first times there is no answer, or only part of the page is there. */
  private fun ask(anti: AntiTamper, e: AccessibilityEvent): Unit = safe {
    if (isClosed) return@safe
    if (anti.shows(e)) {
      close(e.eventTime)
      main.post { guard()?.anti?.recheck() }
    } else if (SystemClock.uptimeMillis() - e.eventTime < ASK_FOR_MS) {
      handler.postDelayed({ ask(anti, e) }, ASK_AGAIN_MS)
    }
  }

  private fun close(since: Long) {
    val v = view ?: return
    val id = ++closings
    main.post { closing = id }
    main.postDelayed({ if (guard()?.isCovered != true) open(id) }, GIVE_UP_MS)
    if (isClosed) return
    v.setBackgroundColor(guard()?.coverColor ?: return)
    wm.updateViewLayout(v, covering)
    isClosed = true
    val took = SystemClock.uptimeMillis() - since
    DiagnosticLog.log("strict") { "covered early, $took ms after its event" }
  }

  /** The banner is gone. Main thread. */
  fun open() = open(closing)

  private fun open(id: Int) {
    handler.post {
      safe {
        if (id < closings || !isClosed) return@safe
        isClosed = false
        val v = view ?: return@safe
        v.setBackgroundColor(0)
        wm.updateViewLayout(v, parked)
      }
    }
  }

  fun destroy() {
    handler.post { safe { view?.let(wm::removeViewImmediate) }; view = null }
    thread.quitSafely()
  }

  // 1 px, not 0: see OverlayHost.
  private val parked = params(1, LayoutParams.FLAG_NOT_TOUCHABLE)
  private val covering = params(LayoutParams.MATCH_PARENT, 0)

  private fun params(size: Int, extraFlags: Int) = LayoutParams(
    size,
    size,
    LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
      LayoutParams.FLAG_HARDWARE_ACCELERATED or extraFlags,
    PixelFormat.TRANSLUCENT,
  ).apply {
    gravity = Gravity.TOP or Gravity.START
    layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    windowAnimations = 0
    title = "HaltNowCover"
  }

  private companion object {
    /** Android names a window within half a second: by then the main thread has covered it, or never will. */
    const val GIVE_UP_MS = 1_000L
    const val ASK_FOR_MS = 800L
    const val ASK_AGAIN_MS = 16L
  }
}
