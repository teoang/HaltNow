package io.github.teoang.haltnow.core

/** What covers the screen: one thing at a time. */
sealed interface Cover {
  data object None : Cover

  /** The screen before an app is opened (`Pause before opening`, `Ask how long`), up since [since]. */
  data class Waiting(val id: Int, val pkg: String, val splitScreen: Boolean, val since: Long) : Cover

  /** `Check in`: whether the user still wants to be in [pkg]. */
  data class CheckIn(val id: Int, val pkg: String) : Cover

  /** Given up: the same screen says goodbye while [pkg] is sent away. */
  data class Goodbye(val id: Int, val pkg: String) : Cover
}

/** A cover that explains: a blocked app or website, or a protected system screen. */
sealed interface Banner : Cover {
  /**
   * [what]: always the real name, for a website too ([isSite]): only the screen hides it in Diagnostic mode.
   * [pinned]: the app is pinned to the screen, so it stays behind the banner until unpinned.
   */
  data class Blocked(
    @property:UsersOwn val what: String,
    val reason: BlockReason,
    val pinned: Boolean = false,
    val isSite: Boolean = false,
  ) : Banner

  data object Protected : Banner
}

/** How to get out of what is blocked. [NONE]: another page takes its place. */
enum class Leave { HOME, BACK, NONE }

/**
 * How many times in a row a page inside an app was left with Back. After a few tries that didn't work,
 * the app is left.
 */
data class Backs(private val count: Int = 0) {
  fun next() = Backs(count + 1)

  /** Not [isFocused], Back would go to another window. */
  fun leave(isFocused: Boolean) = if (isFocused && count <= MAX) Leave.BACK else Leave.HOME

  private companion object {
    const val MAX = 3
  }
}

/** What to bring back if the user lifts the block while its banner is still up. */
sealed interface Reopen {
  data class App(val pkg: String) : Reopen
  data class Page(val browser: String, @property:UsersOwn val address: String?) : Reopen
}

/** Something for the guard to do, in the order given. */
sealed interface CoverEffect {
  /** [fresh]: nothing covered the screen before. */
  data class ShowBanner(val banner: Banner, val fresh: Boolean) : CoverEffect
  data class ShowWaiting(val waiting: Cover.Waiting, val opening: Opening) : CoverEffect
  data class ShowCheckIn(val checkIn: Cover.CheckIn) : CoverEffect
  data object Uncover : CoverEffect
  /** The wait for [pkg] is over, and [opened] tells if the app was then used. */
  data class EndWait(val pkg: String, val opened: Boolean) : CoverEffect
  /** Leave [pkg], after its banner is up. */
  data class GoAway(val pkg: String, val leave: Leave) : CoverEffect
  data class AlreadyAsked(val leave: Leave, val agoMs: Long) : CoverEffect
  /** Home, and [Covers.goodbyeOver] after [ms]. In a [smallWindow] only that is closed: what is behind stays. */
  data class SayGoodbye(val id: Int, val ms: Long, val smallWindow: String? = null) : CoverEffect
  data object Unpin : CoverEffect
  /** [Covers.pinWatched] after [ms]. */
  data class WatchPin(val ms: Long) : CoverEffect
  data class StartUse(val pkg: String, val minutes: Int) : CoverEffect
  data object CountUsage : CoverEffect
  data object FollowSections : CoverEffect
  /** Look again at the apps on screen, right away with 0. [settings]: at the protected screens too. */
  data class LookAgain(val ms: Long, val settings: Boolean = false) : CoverEffect
  /** The app that is covered has no window yet: look again after [ms] if it doesn't show up before. */
  data class AwaitWindow(val ms: Long) : CoverEffect
}

class CoverStep(val state: Covers, val effects: List<CoverEffect> = emptyList())

/**
 * What covers the screen, what was covered just before, and which apps went through their wait. Each
 * function is something that happened: it gives what comes next and what to do about it. Times are
 * milliseconds since the phone was turned on.
 */
data class Covers(
  val cover: Cover = Cover.None,
  val reopen: Reopen? = null,
  /** Apps that went through their wait and are still in use, and when they left the screen: null while on it. */
  val passed: Map<String, Long?> = emptyMap(),
  /** The app of the last block. */
  val blockedApp: String? = null,
  private val waits: Int = 0,
  private val askedAt: Long = 0,
  private val closedAt: Long = -LATE_EVENTS_MS,
  /** When a button of a banner last opened HaltNow. */
  private val leftAt: Long = -LATE_EVENTS_MS,
) {
  /** The app behind the screen before opening, its goodbye included. */
  val waitingFor: String? get() = (cover as? Cover.Waiting)?.pkg ?: (cover as? Cover.Goodbye)?.pkg
  val isWaiting get() = waitingFor != null

  /** Something is asked about the app behind: only an answer uncovers it. */
  val isAsking get() = isWaiting || cover is Cover.CheckIn

  private fun stay() = CoverStep(this)

  // ---- Blocks ----

  /** Whatever is up gives way to [banner]. [isShown]: a cover is really on the screen. */
  fun show(banner: Banner, reopen: Reopen?, isShown: Boolean): CoverStep {
    if (cover == banner && isShown) return stay()
    return CoverStep(
      copy(cover = banner, reopen = reopen),
      buildList {
        waitingFor?.let { add(CoverEffect.EndWait(it, opened = false)) }
        add(CoverEffect.ShowBanner(banner, fresh = !isShown))
        if (banner is Banner.Blocked && banner.pinned) add(CoverEffect.WatchPin(PIN_WATCH_MS))
      },
    )
  }

  /**
   * Covers what is blocked and leaves it, once in a while however many events come. A pinned app
   * can't be left with Home or Back: it is covered for good and unpinned.
   *
   * The banner of a protected screen stays until the user closes it. While that screen is open
   * ([protectedOpen]) only `Strict mode` acts, and it ends on Home; then [pkg] is left behind the same
   * banner. Only a pinned app takes its place then: its banner says how to unpin it.
   */
  fun block(
    pkg: String,
    banner: Banner.Blocked,
    leave: Leave,
    reopen: Reopen?,
    at: Long,
    pinned: Boolean,
    isShown: Boolean,
    protectedOpen: Boolean,
  ): CoverStep {
    val isProtected = cover == Banner.Protected && isShown
    if (isProtected && protectedOpen) return stay()
    if (pinned) return show(banner.copy(pinned = true), reopen, isShown).then(CoverEffect.Unpin)
    val shown = if (isProtected) stay() else show(banner, reopen, isShown)
    if (at - askedAt < ASK_AGAIN_MS) return shown.then(CoverEffect.AlreadyAsked(leave, at - askedAt))
    return CoverStep(shown.state.copy(askedAt = at), shown.effects + CoverEffect.GoAway(pkg, leave) + CoverEffect.CountUsage)
  }

  /**
   * The user closes the banner. The one of a protected screen stays until that is closed for sure,
   * the one of a pinned app as long as the app is right behind it.
   */
  fun close(at: Long, protectedOpen: Boolean, isPinned: () -> Boolean): CoverStep {
    if (isAsking || isHeld(protectedOpen, isPinned)) return stay()
    return CoverStep(
      copy(cover = Cover.None, reopen = null, closedAt = at),
      // If something blocked is still in front (Home didn't work), it is blocked again.
      listOf(CoverEffect.Uncover, CoverEffect.LookAgain(LOOK_AGAIN_MS, settings = true)),
    )
  }

  private fun isHeld(protectedOpen: Boolean, isPinned: () -> Boolean) = when (cover) {
    Banner.Protected -> protectedOpen
    is Banner.Blocked -> cover.pinned && isPinned()
    else -> false
  }

  /**
   * The pinned banner has no OK button. Once the pin ends (by our gesture or by the user), it
   * becomes a normal one and the app is sent Home.
   */
  fun pinWatched(at: Long, pinned: Boolean, isShown: Boolean): CoverStep {
    val b = (cover as? Banner.Blocked)?.takeIf { it.pinned && isShown } ?: return stay()
    if (pinned) return CoverStep(this, listOf(CoverEffect.WatchPin(PIN_WATCH_MS)))
    return block(blockedApp.orEmpty(), b.copy(pinned = false), Leave.HOME, reopen, at, pinned = false, isShown, protectedOpen = false)
  }

  fun leftForHaltNow(at: Long) = copy(leftAt = at)

  /**
   * Whether an event of [pkg], with no window listed yet, is about an app already sent away: slow to
   * start, it names its second window late, also behind the banner. Opened again, it takes the place
   * of what was in front before its window is listed.
   */
  fun isLate(pkg: String, visible: Set<String>, at: Long): Boolean {
    if (at - leftAt <= LATE_EVENTS_MS) return true
    if (pkg != blockedApp) return false
    val otherInFront = visible.isNotEmpty() && pkg !in visible
    if (cover is Banner) return otherInFront
    if (cover != Cover.None) return false
    val closedFor = at - closedAt
    return closedFor <= JUST_CLOSED_MS || closedFor <= LATE_EVENTS_MS && otherInFront
  }

  // ---- Before opening ----

  /** Whether [pkg] went through its wait and is still the same use: away for a short time counts. */
  fun hasPassed(pkg: String, at: Long): Boolean = pkg in passed && passed[pkg].let { it == null || at - it <= SAME_USE_MS }

  /** Whether [pkg] has to go through [opening] now. */
  fun asks(pkg: String, opening: Opening, at: Long) = opening.choices.isNotEmpty() || !hasPassed(pkg, at)

  /**
   * [pkg] has to go through [opening]. Null: not now, as it is behind a dialog of another app, and it
   * is asked when the app is back in front. Behind the banner of a protected screen it is asked once
   * that is closed.
   */
  fun ask(pkg: String, opening: Opening, splitScreen: Boolean, isFocused: Boolean, at: Long): CoverStep? {
    if (cover == Banner.Protected) return stay()
    val now = cover as? Cover.Waiting
    if (now?.pkg == pkg && now.splitScreen == splitScreen) return stay()
    if (!isFocused && !splitScreen) return null
    val next = Cover.Waiting(waits, pkg, splitScreen, at)
    return CoverStep(
      copy(cover = next, reopen = null, passed = passed - pkg, waits = waits + 1),
      buildList {
        waitingFor?.let { add(CoverEffect.EndWait(it, opened = false)) }
        add(CoverEffect.ShowWaiting(next, opening))
      },
    )
  }

  /** The user opens the app of the wait [id], for [minutes] if it was asked. */
  fun open(id: Int, minutes: Int?): CoverStep {
    val pkg = pkgOf(id) ?: return stay()
    val ended = endWait(opened = true)
    return CoverStep(
      ended.state.copy(passed = passed + (pkg to null)),
      buildList {
        addAll(ended.effects)
        if (minutes != null) {
          add(CoverEffect.StartUse(pkg, minutes))
          add(CoverEffect.CountUsage)
        }
        add(CoverEffect.LookAgain(LOOK_AGAIN_MS))
      },
    )
  }

  /** The user gives up. */
  fun refuse(id: Int): CoverStep {
    val pkg = pkgOf(id) ?: return stay()
    return CoverStep(copy(cover = Cover.Goodbye(id, pkg)), listOf(CoverEffect.EndWait(pkg, opened = false), CoverEffect.SayGoodbye(id, GOODBYE_MS)))
  }

  fun goodbyeOver(id: Int): CoverStep {
    if ((cover as? Cover.Goodbye)?.id != id) return stay()
    return CoverStep(copy(cover = Cover.None), listOf(CoverEffect.Uncover, CoverEffect.CountUsage, CoverEffect.LookAgain(0)))
  }

  /**
   * The apps on screen were read. Whoever leaves the app doesn't wait: the seconds stop, and start
   * again next time. The event that names an app comes before its window, so it gets some time.
   */
  fun onApps(visible: Set<String>, top: String?, at: Long): CoverStep {
    (cover as? Cover.CheckIn)?.let { return if (top == null || it.pkg in visible) stay() else uncover() }
    val w = cover as? Cover.Waiting ?: return stay()
    if (top == null || if (w.splitScreen) w.pkg in visible else top == w.pkg) return stay()
    val age = at - w.since
    return if (age < OPENING_MS) CoverStep(this, listOf(CoverEffect.AwaitWindow(OPENING_MS - age))) else endWait(opened = false)
  }

  /** Coming back from another app soon (a photo, a message) is still the same use. */
  fun followPassed(visible: Set<String>, at: Long): Covers {
    if (passed.isEmpty()) return this
    return copy(passed = passed.filterKeys { hasPassed(it, at) }.mapValues { (pkg, left) -> if (pkg in visible) null else left ?: at })
  }

  /** The seconds don't go by with the screen off, and an app left on it is opened again. */
  fun screenOff(at: Long): CoverStep {
    val ended = if (isWaiting) endWait(opened = false) else if (cover is Cover.CheckIn) uncover() else stay()
    return CoverStep(ended.state.copy(passed = passed.mapValues { it.value ?: at }), ended.effects)
  }

  // ---- While in use ----

  /** [pkg] has been used for a while: asks whether to go on. Anything else that covers the screen comes first. */
  fun checkIn(pkg: String): CoverStep {
    if (cover != Cover.None) return stay()
    val next = Cover.CheckIn(waits, pkg)
    return CoverStep(copy(cover = next, waits = waits + 1), listOf(CoverEffect.ShowCheckIn(next)))
  }

  /** The user goes on. */
  fun keepGoing(id: Int): CoverStep = if ((cover as? Cover.CheckIn)?.id == id) uncover() else stay()

  /** The user is done. [inSmallWindow]: the app is only in picture in picture. */
  fun doneWith(id: Int, inSmallWindow: Boolean): CoverStep {
    val pkg = (cover as? Cover.CheckIn)?.takeIf { it.id == id }?.pkg ?: return stay()
    // Opened again right away, it is a new use: its pause too.
    val next = copy(cover = Cover.Goodbye(id, pkg), passed = passed - pkg)
    return CoverStep(next, listOf(CoverEffect.SayGoodbye(id, GOODBYE_MS, pkg.takeIf { inSmallWindow })))
  }

  private fun uncover() = CoverStep(
    copy(cover = Cover.None),
    listOf(CoverEffect.Uncover, CoverEffect.CountUsage, CoverEffect.FollowSections, CoverEffect.LookAgain(LOOK_AGAIN_MS)),
  )

  /** The app of the wait [id]. Null once it is over, its goodbye included: a late tap changes nothing. */
  private fun pkgOf(id: Int): String? = (cover as? Cover.Waiting)?.takeIf { it.id == id }?.pkg

  /** The app is in front already: its sections are covered without waiting for its next event. */
  private fun endWait(opened: Boolean) = CoverStep(
    copy(cover = Cover.None),
    listOf(CoverEffect.EndWait(waitingFor.orEmpty(), opened), CoverEffect.Uncover, CoverEffect.CountUsage, CoverEffect.FollowSections),
  )

  private fun CoverStep.then(effect: CoverEffect) = CoverStep(state, effects + effect)

  companion object {
    const val ASK_AGAIN_MS = 400L
    const val PIN_WATCH_MS = 500L
    const val LATE_EVENTS_MS = 3_000L
    const val JUST_CLOSED_MS = 700L
    /** How long an app can take to show its window after the event that names it. */
    const val OPENING_MS = 1_000L
    /** Back within this time, an app doesn't make you wait again. */
    const val SAME_USE_MS = 60_000L
    const val GOODBYE_MS = 1_000L
    const val LOOK_AGAIN_MS = 150L
  }
}
