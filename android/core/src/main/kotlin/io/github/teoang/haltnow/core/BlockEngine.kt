package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.SectionException

/**
 * Why something is blocked. [kind], [profileId] and [limit] come from the first profile that
 * blocks it; [profileNames] and [profileIds] list every profile blocking it right now. [until] is when nothing
 * blocks it any more, all profiles together: null when that has no planned end.
 */
data class BlockReason(
  val kind: Kind,
  val profileId: String? = null,
  @property:UsersOwn val profileName: String? = null,
  val until: Long? = null,
  /** The limit that ran out, for limit kinds. */
  val limit: Limit? = null,
  /** For a site blocked by a link entry, that entry ("reddit.com/r/popular"), to name it (#62). */
  @property:UsersOwn val link: String? = null,
  @property:UsersOwn val profileNames: List<String> = listOfNotNull(profileName),
  val profileIds: List<String> = listOfNotNull(profileId),
  /** The [UnblockTarget] that would lift this block, or null when it can't be lifted on its own. */
  val target: String? = null,
  /** The [AppSection.id], for [Kind.APP_SECTION]. */
  val section: String? = null,
) {
  enum class Kind {
    QUICK_BLOCK,
    LISTED_APP,
    NOT_IN_ALLOWED_APPS,
    LIMIT_APP_TIME,
    LIMIT_APP_OPENS,
    LIMIT_TOTAL_TIME,
    /** The time chosen when opening the app is over. */
    BREAK,
    LISTED_SITE,
    NOT_IN_ALLOWED_SITES,
    UNSUPPORTED_BROWSER,
    /** A part of an app: [BlockReason.section]. */
    APP_SECTION,
  }
}

/**
 * Decides what is blocked right now. Conflicts between profiles: blocking wins,
 * a single rule that blocks is enough.
 */
object BlockEngine {

  /** [ON_OUTSIDE_AREA]: on and inside its time window, but not in its place (or in the excluded one). */
  enum class Status { BLOCKING, ON_OUTSIDE_SCHEDULE, ON_OUTSIDE_AREA, OFF }

  /** A profile is active when it is on, in its window, in its place, and not paused. */
  fun isActive(p: Profile, state: AppState, c: Conditions): Boolean {
    if (!p.enabled || state.isPaused(p, c.now)) return false
    if (!Schedule.inWindow(p, c.time)) return false
    return placeMatches(p, c)
  }

  /** Unknown location (off, no permission) counts as matching: place blocks switch on. */
  fun placeMatches(p: Profile, c: Conditions): Boolean {
    if (p.places.isEmpty()) return true
    return when (c.places[p.id] ?: PlaceStatus.UNKNOWN) {
      PlaceStatus.UNKNOWN -> true
      PlaceStatus.INSIDE -> p.placeMode == PlaceMode.BLOCK_HERE
      PlaceStatus.OUTSIDE -> p.placeMode == PlaceMode.BLOCK_EVERYWHERE_BUT_HERE
    }
  }

  fun status(p: Profile, state: AppState, c: Conditions): Status = when {
    !p.enabled -> Status.OFF
    isActive(p, state, c) -> Status.BLOCKING
    Schedule.inWindow(p, c.time) && !placeMatches(p, c) -> Status.ON_OUTSIDE_AREA
    else -> Status.ON_OUTSIDE_SCHEDULE
  }

  /**
   * Why [pkg] can't be used now, or null if it can: blocked itself, or a browser that can't be read.
   * Whatever acts on a blocked app asks this. [alwaysAllowed] and [browsers] are those on the phone.
   */
  fun decide(state: AppState, pkg: String, c: Conditions, alwaysAllowed: Set<String>, browsers: Set<String>): BlockReason? =
    if (pkg in alwaysAllowed) null else decideApp(state, pkg, c, alwaysAllowed) ?: decideBrowser(state, pkg, browsers, c)

  /**
   * @param alwaysAllowed packages never blocked: HaltNow, System UI, the launcher, the dialer
   *   (emergency calls), keyboards.
   */
  fun decideApp(
    state: AppState,
    packageName: String,
    c: Conditions,
    alwaysAllowed: Set<String>,
  ): BlockReason? {
    if (packageName in alwaysAllowed) return null
    return combined(c) { at ->
      buildList {
        if (!state.inEmergency(at.now)) {
          state.activeQuickBlock(at.now)?.let { q ->
            if (packageName !in q.allowed) add(BlockReason(BlockReason.Kind.QUICK_BLOCK, until = q.endsAt))
          }
        }
        val unblocked = state.isUnblocked(UnblockTarget.app(packageName), at.now)
        for (p in state.profiles) {
          if (!unblocked && isActive(p, state, at)) appReason(p, state, packageName, at)?.let(::add)
        }
      }
    }
  }

  /** At most this many blocks handing over to the next one are followed to find the real end. */
  private const val MAX_HANDOVERS = 32

  /**
   * The first of the reasons [reasonsAt] gives now, naming every profile and ending when nothing
   * blocks any more. Each block lasts without a gap until its own end, so the latest end among
   * them is checked next: a profile starting right then (Work until 18:00, Night from 18:00)
   * carries the block on.
   */
  private fun combined(c: Conditions, reasonsAt: (Conditions) -> List<BlockReason>): BlockReason? {
    val now = reasonsAt(c)
    val first = now.firstOrNull() ?: return null
    var reasons = now
    var until: Long? = null
    for (i in 0 until MAX_HANDOVERS) {
      if (reasons.any { it.until == null }) break
      val end = reasons.maxOf { it.until!! }
      reasons = reasonsAt(c.copy(now = end))
      if (reasons.isEmpty()) {
        until = end
        break
      }
    }
    return first.copy(
      profileNames = now.mapNotNull { it.profileName }.distinct(),
      profileIds = now.mapNotNull { it.profileId }.distinct(),
      until = until,
    )
  }

  private fun appReason(p: Profile, state: AppState, pkg: String, c: Conditions): BlockReason? {
    // Only worked out for a profile that blocks.
    val until by lazy { windowEnd(p, c) }
    fun reason(kind: BlockReason.Kind, limit: Limit? = null, end: Long? = until) =
      BlockReason(kind, p.id, p.name, end, limit, target = UnblockTarget.app(pkg))

    val category = p.categoryFor(pkg)
    val own = p.appRules[pkg] ?: category?.let { p.categoryRules.getValue(it).rule }
    when (own?.access) {
      null -> if (p.otherApps == AppAccess.BLOCKED) return reason(BlockReason.Kind.NOT_IN_ALLOWED_APPS)
      AppRule.Access.BLOCKED -> return reason(BlockReason.Kind.LISTED_APP)
      AppRule.Access.LIMITED, AppRule.Access.ALLOWED -> Unit
    }
    val shared = p.countsToward(pkg)
    val breakEnd = Openings.rules(p, pkg).keys.mapNotNull { c.usage.sessions[it]?.blockedUntil }.maxOrNull()?.takeIf { it > c.now }
    val limits = p.dailyLimits()
    if (limits.isEmpty() && breakEnd == null) return null

    val day = Schedule.dayKey(c.time, state.settings.dayStartMinute)
    val usage = c.usage.usage(p.id, day.toString())
    // Limits last until the start of the next day.
    val nextDay = Schedule.nextDayStart(c.now, state.settings.dayStartMinute, c.zone)
    for (limit in limits) {
      val applies = when (limit.kind) {
        LimitKind.MINUTES_PER_APP, LimitKind.OPENS_PER_APP -> limit.packageName == pkg
        LimitKind.MINUTES_PER_CATEGORY, LimitKind.OPENS_PER_CATEGORY -> limit.category == shared
        LimitKind.MINUTES_ALL_APPS -> pkg !in state.settings.excludedFromScreenTime
      }
      if (applies && isSpent(limit, p, usage, pkg)) {
        val kind = when (limit.kind) {
          LimitKind.MINUTES_PER_APP, LimitKind.MINUTES_PER_CATEGORY -> BlockReason.Kind.LIMIT_APP_TIME
          LimitKind.OPENS_PER_APP, LimitKind.OPENS_PER_CATEGORY -> BlockReason.Kind.LIMIT_APP_OPENS
          LimitKind.MINUTES_ALL_APPS -> BlockReason.Kind.LIMIT_TOTAL_TIME
        }
        return reason(kind, limit, minOf(nextDay, until ?: Long.MAX_VALUE))
      }
    }
    if (breakEnd != null) return reason(BlockReason.Kind.BREAK, end = minOf(breakEnd, until ?: Long.MAX_VALUE))
    return null
  }

  /** Whether [limit] of [p] is used up. The open going on now, already counted, is still allowed. */
  internal fun isSpent(limit: Limit, p: Profile, usage: ProfileUsage, pkg: String? = null): Boolean {
    fun opens(count: Int, inOpen: Boolean) = if (inOpen) count > limit.amount else count >= limit.amount
    return when (limit.kind) {
      LimitKind.MINUTES_PER_APP -> (usage.msByApp[limit.packageName] ?: 0) >= limit.amount * MINUTE_MS
      LimitKind.MINUTES_PER_CATEGORY -> (usage.msByCategory[limit.category] ?: 0) >= limit.amount * MINUTE_MS
      LimitKind.MINUTES_ALL_APPS -> usage.totalMs >= limit.amount * MINUTE_MS
      LimitKind.OPENS_PER_APP -> opens(usage.opensByApp[limit.packageName] ?: 0, limit.packageName in usage.activeOpens)
      LimitKind.OPENS_PER_CATEGORY -> opens(
        usage.opensByApp.entries.sumOf { (k, n) -> if (p.countsToward(k) == limit.category) n else 0 },
        if (pkg != null) pkg in usage.activeOpens else usage.activeOpens.any { p.countsToward(it) == limit.category },
      )
    }
  }

  /**
   * A browser HaltNow can't read is blocked as a whole while any website rule is active.
   * [browsers] are the installed packages that open web links.
   */
  fun decideBrowser(state: AppState, pkg: String, browsers: Set<String>, c: Conditions): BlockReason? {
    if (pkg !in browsers || Browsers.isSupported(pkg)) return null
    return combined(c) { at ->
      state.profiles
        .filter { isActive(it, state, at) && (it.sites.isNotEmpty() || it.siteMode == BlockMode.ALL_EXCEPT) }
        .map { BlockReason(BlockReason.Kind.UNSUPPORTED_BROWSER, it.id, it.name, windowEnd(it, at)) }
    }
  }

  private fun windowEnd(p: Profile, c: Conditions): Long? = Schedule.windowEnd(p, c.time)?.toInstant()?.toEpochMilli()

  /**
   * Whether [p] blocks [section] when active. [open] are the exceptions on screen right now: one
   * the profile leaves available is enough. Another profile that doesn't still blocks it.
   */
  private fun blocks(p: Profile, section: AppSection, open: Set<SectionException>): Boolean {
    val rule = p.sections[section.id] ?: return false
    return open.none { it.id in rule.exceptions }
  }

  fun decideSection(
    state: AppState,
    c: Conditions,
    section: AppSection,
    open: Set<SectionException> = emptySet(),
  ): BlockReason? {
    val target = UnblockTarget.section(section.id)
    return combined(c) { at ->
      if (state.isUnblocked(target, at.now)) emptyList()
      else state.profiles.filter { blocks(it, section, open) && isActive(it, state, at) }.map {
        BlockReason(BlockReason.Kind.APP_SECTION, it.id, it.name, windowEnd(it, at), target = target, section = section.id)
      }
    }
  }

  /** The first profile blocking [section] right now: [decideSection] without working out when it ends. */
  fun sectionBlocker(
    state: AppState,
    c: Conditions,
    section: AppSection,
    open: Set<SectionException> = emptySet(),
  ): Profile? =
    if (state.isUnblocked(UnblockTarget.section(section.id), c.now)) null
    else state.profiles.firstOrNull { blocks(it, section, open) && isActive(it, state, c) }

  /**
   * The custom sections to hide right now, each with its profile. One being tried is hidden also
   * outside the hours and places of the profile, or there would be nothing to see.
   */
  fun customSections(state: AppState, c: Conditions): List<Pair<CustomSection, Profile>> = state.profiles.flatMap { p ->
    if (p.customSections.isEmpty()) return@flatMap emptyList()
    val active = isActive(p, state, c)
    p.customSections.filter { active || it.isTest && !state.inEmergency(c.now) }.map { it to p }
  }

  /** [address] is what the address bar shows: a host, or a full link (#62). */
  fun decideSite(state: AppState, address: String, c: Conditions): BlockReason? {
    val a = Sites.parse(address) ?: return null
    return combined(c) { at ->
      if (state.isSiteUnblocked(a, at.now)) emptyList()
      else state.profiles.filter { isActive(it, state, at) }.mapNotNull { siteReason(it, a, at) }
    }
  }

  private fun siteReason(p: Profile, a: Sites.Address, c: Conditions): BlockReason? {
    val covering = p.sites.filter { Sites.covers(it, a) }
    // The broadest: a whole site wins over a link.
    val entry = covering.firstOrNull { '/' !in it } ?: covering.minByOrNull { it.length }
    val until = windowEnd(p, c)
    return when (p.siteMode) {
      BlockMode.ONLY_THESE -> if (entry != null) {
        BlockReason(BlockReason.Kind.LISTED_SITE, p.id, p.name, until, link = entry.takeIf { '/' in it }, target = UnblockTarget.site(entry))
      } else null
      BlockMode.ALL_EXCEPT -> if (entry == null) {
        BlockReason(BlockReason.Kind.NOT_IN_ALLOWED_SITES, p.id, p.name, until, target = UnblockTarget.site(a.host.removePrefix("www.")))
      } else null
    }
  }
}
