package io.github.teoang.haltnow.core

/** Something for `Strict mode` to do, in the order given. */
sealed interface ThreatEffect {
  data object Cover : ThreatEffect
  /** Remember [hit] on disk, to close it even after a reboot. */
  data class Save(val hit: TamperHit) : ThreatEffect
  /** [point] is closed for sure. */
  data class Forget(val point: CriticalPoint) : ThreatEffect
  data class GoBack(val from: CriticalPoint) : ThreatEffect
  /** Closes the notification shade, whatever is open in it. */
  data object CloseShade : ThreatEffect
  data object GoHome : ThreatEffect
  /** Destroys the pages left behind in Settings, hidden ones too. */
  data object RestartSettings : ThreatEffect
  /** Tap the control labelled [target] on HaltNow's card, then [ThreatWatch.cardTapped]. */
  data class TapCard(val hit: TamperHit, val target: Set<String>) : ThreatEffect
  /** Tap the button labelled [target] of the dialog, then [ThreatWatch.cancelTapped] if it was there. */
  data class TapCancel(val hit: TamperHit, val target: Set<String>) : ThreatEffect
  data class LookAgain(val ms: Long) : ThreatEffect
}

class ThreatStep(val state: ThreatWatch, val effects: List<ThreatEffect> = emptyList())

/**
 * The critical point that is open, and how far closing it has got. Each function is something that
 * happened: it gives what comes next and what to do about it. A threat stays open until its page is
 * seen gone. Times are milliseconds since the phone was turned on.
 */
data class ThreatWatch(
  val threat: TamperHit? = null,
  /**
   * Points whose permission was missing when last checked. Granting it on the page itself must not
   * throw the user out mid-flow: the exception holds until that page leaves the screen.
   */
  private val grace: Set<CriticalPoint> = emptySet(),
  /** When Settings was restarted, if the page was not seen since. */
  private val restartedAt: Long? = null,
  /** The last Back or tap. */
  private val actedAt: Long = 0,
) {
  val isOpen get() = threat != null

  /** While a grace is pending, any other window means the page may be gone: it counts too. */
  fun concerns(pkg: String) = pkg in TamperDetector.WATCHED || isOpen || grace.isNotEmpty()

  /** A threat left open (reboot, service restart) is closed again from scratch. */
  fun restore(hit: TamperHit?) =
    ThreatStep(copy(threat = hit, restartedAt = null), if (hit == null) emptyList() else listOf(ThreatEffect.LookAgain(0)))

  /** `Strict mode` is off. */
  fun off() = if (threat == null) ThreatStep(this) else closed()

  /**
   * [hit] is opening, named by its event before it can be read. It ignores Back for about a second, so
   * this goes Home; the usual checks then close the page for good. Nothing to do if it's in [free].
   * The title of the Accessibility page may also be the one of a page of Settings that grants
   * something: while one of those is free, the page is read first.
   */
  fun opening(hit: TamperHit, free: Set<CriticalPoint>): ThreatStep {
    val s = copy(grace = grace + free.intersect(Permissions.GRANT_PAGES))
    if (hit.point in free || hit.point in s.grace) return ThreatStep(s)
    if (hit.point == CriticalPoint.CP31_ACCESSIBILITY_PAGE && SETTINGS_GRANTS.any { it in free || it in s.grace }) return ThreatStep(s)
    // The cover first: everything else can happen behind it.
    return s.open(hit).then(ThreatEffect.GoHome, ThreatEffect.LookAgain(STEP_MS))
  }

  /** The point [seen] would cover [windows] for, if any. It only looks. */
  fun covers(windows: List<WindowSnap>, free: Set<CriticalPoint>, v: TamperVocab): CriticalPoint? {
    val hit = TamperDetector.detect(windows, v, free + grace) ?: return null
    return hit.point.takeIf { isOpen || TamperDetector.action(hit, v) !is TamperAction.Dismiss }
  }

  /** What is on screen now. [free]: points left open, see [Permissions.exceptions]. */
  fun seen(windows: List<WindowSnap>, free: Set<CriticalPoint>, v: TamperVocab, at: Long): ThreatStep {
    val all = CriticalPoint.entries.toSet()
    val stillThere = (grace + free.intersect(Permissions.GRANT_PAGES)).filterTo(HashSet()) { TamperDetector.detect(windows, v, all - it) != null }
    val hit = TamperDetector.detect(windows, v, free + stillThere)
    val way = hit?.let { TamperDetector.action(it, v) }
    val s = copy(grace = stillThere)
    return when {
      hit == null -> if (isOpen) s.gone(at) else ThreatStep(s)
      // Only the piece of the page that threatens HaltNow (#3), for as long as it's there: Android takes
      // most of a second to remove it after the tap, and that is no reason to cover the page.
      way is TamperAction.Dismiss && !isOpen ->
        ThreatStep(s, listOf(if (justActed(at)) ThreatEffect.LookAgain(CARD_MS) else ThreatEffect.TapCard(hit, way.target)))
      else -> s.leave(hit, v, at)
    }
  }

  /** The X of the card was [found] and tapped, or it isn't on screen yet. */
  fun cardTapped(found: Boolean, at: Long) =
    ThreatStep(if (found) copy(actedAt = at) else this, listOf(ThreatEffect.LookAgain(CARD_MS)))

  fun cancelTapped(at: Long) = ThreatStep(copy(actedAt = at, restartedAt = null))

  /** Back destroys the critical page itself; checked again after each step, never gives up. */
  private fun leave(hit: TamperHit, v: TamperVocab, at: Long): ThreatStep {
    val opened = open(hit)
    val way = TamperDetector.action(hit, v)
    val step = when {
      justActed(at) -> opened
      way is TamperAction.CancelDialog -> opened.then(ThreatEffect.TapCancel(hit, way.target))
      else -> ThreatStep(
        opened.state.copy(actedAt = at, restartedAt = null),
        opened.effects + if (way is TamperAction.CloseShade) ThreatEffect.CloseShade else ThreatEffect.GoBack((threat ?: hit).point),
      )
    }
    return step.then(ThreatEffect.LookAgain(STEP_MS))
  }

  /** The first page counts, also when another one follows. */
  private fun open(hit: TamperHit) =
    if (isOpen) ThreatStep(this, listOf(ThreatEffect.Cover))
    else ThreatStep(copy(threat = hit, restartedAt = null), listOf(ThreatEffect.Cover, ThreatEffect.Save(hit)))

  /**
   * The page is gone from the screen. Back destroyed it, unless the user left it in Recents
   * meanwhile: restarting Settings destroys hidden pages too. It opens its pages one after the other,
   * and would come back in front of a Home asked before the last one.
   */
  private fun gone(at: Long): ThreatStep {
    val left = restartedAt?.let { it + RESTART_MS - at } ?: 0
    return when {
      left > 0 -> ThreatStep(this, listOf(ThreatEffect.LookAgain(left)))
      threat != null && TamperDetector.isSettingsHosted(threat) && restartedAt == null ->
        ThreatStep(copy(restartedAt = at), listOf(ThreatEffect.RestartSettings, ThreatEffect.LookAgain(RESTART_MS)))
      // It went away with its shade: the app behind has nothing to do with it.
      threat?.point == CriticalPoint.CP22_NOTIFICATION_SHEET -> closed()
      else -> closed().let { ThreatStep(it.state, listOf(ThreatEffect.GoHome) + it.effects) }
    }
  }

  /** The banner stays until the user closes it; now there is nothing behind it. */
  private fun closed() = ThreatStep(copy(threat = null), listOfNotNull(threat?.let { ThreatEffect.Forget(it.point) }))

  private fun justActed(at: Long) = at - actedAt < ACT_AGAIN_MS

  private fun ThreatStep.then(vararg more: ThreatEffect) = ThreatStep(state, effects + more)

  private companion object {
    /** Pages of Settings that can be titled HaltNow too, and grant something. Location is asked by another app. */
    val SETTINGS_GRANTS = setOf(
      CriticalPoint.CP07_SPECIAL_ACCESS,
      CriticalPoint.CP23_NOTIFICATION_SETTINGS,
      CriticalPoint.CP25_USAGE_ACCESS,
    )

    /** Between one Back or tap and the next. */
    const val ACT_AGAIN_MS = 300L
    /** To see what a Back or Home did. */
    const val STEP_MS = 350L
    const val CARD_MS = 400L
    const val RESTART_MS = 600L
  }
}
