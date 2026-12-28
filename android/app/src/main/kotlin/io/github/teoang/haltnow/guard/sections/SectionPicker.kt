@file:OptIn(UsersOwn::class)

package io.github.teoang.haltnow.guard.sections

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.SetCustomSection
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.sections.Box
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.PageSign
import io.github.teoang.haltnow.core.sections.SectionTarget
import io.github.teoang.haltnow.core.sections.ViewFinder
import io.github.teoang.haltnow.core.sections.ViewTree
import io.github.teoang.haltnow.data.StateRepository
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.OverlayOwner
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.LocalWindowType
import io.github.teoang.haltnow.ui.sections.PickerPanel
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lets the user choose what to hide in an app, over the app itself (BETA): a small panel, and while
 * a view is being chosen a layer that takes the touches and draws around it. The app is only read
 * when the user asks for it. Main thread.
 */
class SectionPicker(
  private val service: AccessibilityService,
  private val repo: StateRepository,
  private val scope: CoroutineScope,
  /** Whether an app can be chosen in, and isn't blocked right now. */
  private val isAllowed: (pkg: String) -> Boolean,
  private val open: (pkg: String) -> Unit,
) {
  /** What the panel shows. */
  sealed interface Stage {
    /** The app can be used, to get to the right screen. */
    data class Browse(val step: Step, val problem: Int? = null) : Stage
    enum class Step { VIEW, PAGE, PAGE_TO_KEEP }

    data object Reading : Stage

    /** [views] at the point that was tapped, the smallest first, null before a tap. */
    data class Choose(val tree: ViewTree, val views: List<Int>? = null, val at: Int = 0, val all: Boolean = false) : Stage {
      val canBeSmaller get() = at > 0
      val canBeLarger get() = views != null && at < views.lastIndex
    }

    data class Found(val signs: List<PageSign>, val at: Int = 0) : Stage {
      val sign get() = signs[at]
    }

    data class Testing(val id: String) : Stage
  }

  private class Use(val profileId: String, val pkg: String) {
    val since = SystemClock.elapsedRealtime()
    var wasSeen = false
    var page: ViewTree? = null
    /** Where its window is on the screen. */
    var origin = Rect()
  }

  private val wm = service.getSystemService(WindowManager::class.java)
  private var use: Use? = null
  private var reading: Job? = null
  private var stage by mutableStateOf<Stage>(Stage.Reading)
  private var onTop by mutableStateOf(false)

  private var layer: Layer? = null
  private var panel: ComposeView? = null
  private var owner: OverlayOwner? = null

  /** Opens [pkg] to choose a view, or a whole [page]. */
  fun pick(profileId: String, pkg: String, page: Boolean) =
    begin(profileId, pkg, Stage.Browse(if (page) Stage.Step.PAGE else Stage.Step.VIEW))

  /** Opens the app of a section that is being tried. */
  fun test(profileId: String, sectionId: String) {
    val section = repo.state.value.profile(profileId)?.customSections?.find { it.id == sectionId } ?: return
    begin(profileId, section.packageName, Stage.Testing(sectionId))
  }

  private fun begin(profileId: String, pkg: String, first: Stage) {
    close()
    if (!isAllowed(pkg)) return
    DiagnosticLog.log("picker") { "opens $pkg, ${first::class.simpleName}" }
    use = Use(profileId, pkg)
    stage = first
    open(pkg)
    show()
  }

  /** The apps on screen now: without its own there is nothing to choose in. */
  fun onScreen(packages: Set<String>) {
    val u = use ?: return
    if (u.pkg in packages) u.wasSeen = true
    else if (u.wasSeen || SystemClock.elapsedRealtime() - u.since > OPENING_MS) close()
  }

  fun close() {
    if (use == null) return
    DiagnosticLog.log("picker") { "closed" }
    use = null
    reading?.cancel()
    layer?.let { runCatching { wm.removeViewImmediate(it) } }
    panel?.let { runCatching { wm.removeViewImmediate(it) } }
    owner?.destroy()
    layer = null
    panel = null
    owner = null
  }

  // ---- The buttons of the panel ----

  interface Actions {
    fun cancel()
    fun move()
    /** This screen: to choose a view in it, or as the page to hide or to keep. */
    fun read()
    fun back()
    fun size(by: Int)
    fun all(on: Boolean)
    fun nextSign()
    fun save(isTest: Boolean)
    /** Ends a test: the section stays, or goes and another one can be chosen. */
    fun keep(on: Boolean)
  }

  private val actions = object : Actions {
    override fun cancel() = close()

    override fun move() {
      onTop = !onTop
      panel?.let { wm.updateViewLayout(it, panelParams()) }
    }

    override fun read() {
      val step = (stage as? Stage.Browse)?.step ?: return
      readScreen(step)
    }

    override fun back() {
      val u = use ?: return
      set(Stage.Browse(if (stage is Stage.Choose) Stage.Step.VIEW else Stage.Step.PAGE))
      u.page = null
    }

    override fun size(by: Int) = change { it.copy(at = (it.at + by).coerceIn(0, it.views.orEmpty().lastIndex.coerceAtLeast(0))) }

    override fun all(on: Boolean) = change { it.copy(all = on) }

    override fun nextSign() {
      (stage as? Stage.Found)?.let { set(it.copy(at = (it.at + 1) % it.signs.size)) }
    }

    override fun save(isTest: Boolean) = this@SectionPicker.save(isTest)

    override fun keep(on: Boolean) {
      val u = use ?: return
      val id = (stage as? Stage.Testing)?.id ?: return
      val section = repo.state.value.profile(u.profileId)?.customSections?.find { it.id == id } ?: return close()
      DiagnosticLog.log("picker") { "test ended, kept $on" }
      repo.submit(SetCustomSection(u.profileId, id, if (on) section.copy(isTest = false) else null))
      if (on) {
        done()
      } else when (section.target) {
        is SectionTarget.OneView -> set(Stage.Browse(Stage.Step.VIEW))
        is SectionTarget.Page -> { u.page = null; set(Stage.Browse(Stage.Step.PAGE)) }
        is SectionTarget.Words -> close()
      }
    }
  }

  private fun change(block: (Stage.Choose) -> Stage.Choose) {
    (stage as? Stage.Choose)?.let { set(block(it)) }
  }

  private fun set(next: Stage) {
    stage = next
    layer?.let { l ->
      l.show((next as? Stage.Choose)?.let(::hiddenBy).orEmpty())
      wm.updateViewLayout(l, layerParams(takesTouches = next is Stage.Choose))
    }
  }

  /** What would be hidden, on the screen. */
  private fun hiddenBy(s: Stage.Choose): List<Rect> {
    val view = s.views?.getOrNull(s.at) ?: return emptyList()
    val from = use?.origin ?: return emptyList()
    return ViewFinder.hides(SectionTarget.OneView(ViewFinder.mark(s.tree, view, s.all)), s.tree)
      .map { Rect(it.left, it.top, it.right, it.bottom).apply { offset(from.left, from.top) } }
  }

  private fun onTap(x: Int, y: Int) {
    val u = use ?: return
    val s = stage as? Stage.Choose ?: return
    // A whole screen isn't a view: there are pages for that.
    val most = Box(0, 0, s.tree.width, s.tree.height).area * MOST
    val views = ViewFinder.at(s.tree, x - u.origin.left, y - u.origin.top).filter { s.tree.nodes[it].box.area < most }
    layer?.performHapticFeedback(if (views.isNotEmpty()) HapticFeedbackConstants.CLOCK_TICK else HapticFeedbackConstants.REJECT)
    set(s.copy(views = views.ifEmpty { null }, at = 0))
  }

  private fun save(isTest: Boolean) {
    val u = use ?: return
    val (labels, target) = when (val s = stage) {
      is Stage.Choose -> {
        val view = s.views?.getOrNull(s.at) ?: return
        s.tree.labelsIn(view).map { it.take(MAX_NAME) } to SectionTarget.OneView(ViewFinder.mark(s.tree, view, s.all))
      }
      is Stage.Found -> s.sign.let {
        listOfNotNull(it.value.takeIf { _ -> it.kind != PageSign.Kind.ID }?.replaceFirstChar(Char::uppercase)?.take(MAX_NAME)) to SectionTarget.Page(listOf(it))
      }
      else -> return
    }
    val section = CustomSection(UUID.randomUUID().toString(), u.pkg, labels, target, isTest)
    DiagnosticLog.log("picker") { "chosen: ${DiagnosticText.customSection(section)}" }
    repo.submit(SetCustomSection(u.profileId, section.id, section))
    if (isTest) set(Stage.Testing(section.id)) else done()
  }

  private fun done() {
    close()
    Toast.makeText(service, R.string.picker_added, Toast.LENGTH_SHORT).show()
  }

  // ---- Reading the app ----

  private fun readScreen(step: Stage.Step) {
    val u = use ?: return
    set(Stage.Reading)
    reading?.cancel()
    reading = scope.launch(Dispatchers.Main.immediate) {
      val start = SystemClock.uptimeMillis()
      val read = withContext(Dispatchers.Default) { runCatching { read(u.pkg) }.onFailure { DiagnosticLog.error("picker", it) }.getOrNull() }
      if (use !== u) return@launch
      DiagnosticLog.log("picker") { "read ${read?.first?.nodes?.size ?: "nothing"} views in ${SystemClock.uptimeMillis() - start} ms, $step" }
      if (read == null || read.first.nodes.size < 2) {
        panel?.performHapticFeedback(HapticFeedbackConstants.REJECT)
        return@launch set(Stage.Browse(step, R.string.picker_cant_read))
      }
      val (tree, origin) = read
      u.origin = origin
      when (step) {
        Stage.Step.VIEW -> set(Stage.Choose(tree))
        Stage.Step.PAGE -> {
          u.page = tree
          set(Stage.Browse(Stage.Step.PAGE_TO_KEEP))
        }
        Stage.Step.PAGE_TO_KEEP -> {
          val signs = ViewFinder.signsOnlyIn(u.page ?: return@launch, listOf(tree))
          DiagnosticLog.log("picker") { "page told by ${signs.groupingBy { it.kind }.eachCount()}" }
          if (signs.isEmpty()) {
            u.page = null
            panel?.performHapticFeedback(HapticFeedbackConstants.REJECT)
            set(Stage.Browse(Stage.Step.PAGE, R.string.picker_page_unknown))
          } else {
            panel?.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            set(Stage.Found(signs))
          }
        }
      }
    }
  }

  private fun read(pkg: String): Pair<ViewTree, Rect>? {
    service.clearCache()
    val root = service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
      .firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName?.toString() == pkg } } ?: return null
    return ViewTrees.read(Screen(root)) to Rect().also(root::getBoundsInScreen)
  }

  // ---- Windows ----

  private fun show() {
    val o = OverlayOwner()
    val theme = repo.state.value.settings.theme
    val view = ComposeView(service).apply {
      setViewTreeLifecycleOwner(o)
      setViewTreeSavedStateRegistryOwner(o)
      setContent {
        CompositionLocalProvider(
          LocalWindowType provides WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
          LocalHaptics provides { performHapticFeedback(it) },
        ) { PickerPanel(theme, stage, onTop, actions) }
      }
    }
    val touches = Layer(service, ::onTap)
    try {
      wm.addView(touches, layerParams(takesTouches = false))
      layer = touches
      wm.addView(view, panelParams())
      panel = view
      owner = o
      o.resume()
    } catch (e: Exception) {
      DiagnosticLog.error("picker", e)
      close()
    }
  }

  private fun params(width: Int, height: Int, flags: Int) = WindowManager.LayoutParams(
    width,
    height,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    // Not focusable: Back is for the app underneath.
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or flags,
    PixelFormat.TRANSLUCENT,
  ).apply {
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    title = "HaltNow"
  }

  private fun layerParams(takesTouches: Boolean) = params(
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or if (takesTouches) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
  )

  private fun panelParams() = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, 0).apply {
    val bars = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
    gravity = if (onTop) Gravity.TOP else Gravity.BOTTOM
    y = if (onTop) bars.top else bars.bottom
    // Already placed by hand.
    fitInsetsTypes = 0
  }

  /** Takes the touches while a view is being chosen, and draws around what would be hidden. */
  @SuppressLint("ViewConstructor")
  private class Layer(context: Context, private val onTap: (Int, Int) -> Unit) : View(context) {
    private val dp = resources.displayMetrics.density
    private val fill = Paint().apply { color = FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * dp; color = LINE }
    private var areas = emptyList<RectF>()
    private val place = IntArray(2)

    init {
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(next: List<Rect>) {
      areas = next.map(::RectF)
      invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
      if (event.actionMasked == MotionEvent.ACTION_UP) onTap(event.rawX.toInt(), event.rawY.toInt())
      return true
    }

    override fun onDraw(canvas: Canvas) {
      getLocationOnScreen(place)
      canvas.translate(-place[0].toFloat(), -place[1].toFloat())
      for (a in areas) {
        canvas.drawRect(a, fill)
        canvas.drawRoundRect(a, 4 * dp, 4 * dp, line)
      }
    }
  }

  private companion object {
    /** Slow apps take a while to show their first window. */
    const val OPENING_MS = 8_000L
    const val MOST = 0.9
    const val MAX_NAME = 40
    const val FILL = 0x40E53935
    const val LINE = 0xFFE53935.toInt()
  }
}
