package io.github.teoang.haltnow.core

/** Why something is blocked. [until] is null when the block has no planned end. */
data class BlockReason(
  val kind: Kind,
  val profileId: String? = null,
  val profileName: String? = null,
  val until: Long? = null,
  /** The limit that ran out, for limit kinds. */
  val limit: Limit? = null,
  /** For a site blocked by a link entry, that entry ("reddit.com/r/popular"), to name it (#62). */
  val link: String? = null,
) {
  enum class Kind {
    QUICK_BLOCK,
    LISTED_APP,
    NOT_IN_ALLOWED_APPS,
    LIMIT_APP_TIME,
    LIMIT_APP_OPENS,
    LIMIT_TOTAL_TIME,
    LISTED_SITE,
    NOT_IN_ALLOWED_SITES,
    UNSUPPORTED_BROWSER,
    SHORTS,
    REELS,
  }
}

/**
 * Decides what is blocked right now (SPEC §1-2). Conflicts between profiles: blocking wins,
 * a single rule that blocks is enough.
 */
object BlockEngine {

  /** [ON_OUTSIDE_AREA]: on and inside its time window, but not in its place (or in the excluded one). */
  enum class Status { BLOCKING, ON_OUTSIDE_SCHEDULE, ON_OUTSIDE_AREA, OFF }

  /** A profile is active when it is on, in its window, in its place, and not globally paused. */
  fun isActive(p: Profile, state: AppState, c: Conditions): Boolean {
    if (!p.enabled || state.isGloballyPaused(c.now)) return false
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
    if (!state.inEmergency(c.now)) {
      state.activeQuickBlock(c.now)?.let { q ->
        if (packageName !in q.allowed) return BlockReason(BlockReason.Kind.QUICK_BLOCK, until = q.endsAt)
      }
    }
    for (p in state.profiles) {
      if (!isActive(p, state, c)) continue
      appReason(p, state, packageName, c)?.let { return it }
    }
    return null
  }

  private fun appReason(p: Profile, state: AppState, pkg: String, c: Conditions): BlockReason? {
    val until = Schedule.windowEnd(p, c.time)?.toInstant()?.toEpochMilli()
    fun reason(kind: BlockReason.Kind, limit: Limit? = null, end: Long? = until) =
      BlockReason(kind, p.id, p.name, end, limit)

    when (p.appRules[pkg]?.access) {
      null -> if (p.otherApps == AppAccess.BLOCKED) return reason(BlockReason.Kind.NOT_IN_ALLOWED_APPS)
      AppRule.Access.BLOCKED -> return reason(BlockReason.Kind.LISTED_APP)
      AppRule.Access.LIMITED, AppRule.Access.ALLOWED -> Unit
    }
    val limits = p.dailyLimits()
    if (limits.isEmpty()) return null

    val day = Schedule.dayKey(c.time, state.settings.dayStartMinute)
    val usage = c.usage.usage(p.id, day.toString())
    // Limits last until the start of the next day.
    val nextDay = Schedule.dayKey(c.time, state.settings.dayStartMinute).plusDays(1)
      .atStartOfDay(c.zone).plusMinutes(state.settings.dayStartMinute.toLong()).toInstant().toEpochMilli()
    for (limit in limits) {
      val exhausted = when (limit.kind) {
        LimitKind.MINUTES_PER_APP ->
          limit.packageName == pkg && (usage.msByApp[pkg] ?: 0) >= limit.amount * MINUTE_MS
        LimitKind.OPENS_PER_APP ->
          limit.packageName == pkg && run {
            val opens = usage.opensByApp[pkg] ?: 0
            if (usage.activeOpen == pkg) opens > limit.amount else opens >= limit.amount
          }
        LimitKind.MINUTES_ALL_APPS -> usage.totalMs >= limit.amount * MINUTE_MS
      }
      if (exhausted) {
        val kind = when (limit.kind) {
          LimitKind.MINUTES_PER_APP -> BlockReason.Kind.LIMIT_APP_TIME
          LimitKind.OPENS_PER_APP -> BlockReason.Kind.LIMIT_APP_OPENS
          LimitKind.MINUTES_ALL_APPS -> BlockReason.Kind.LIMIT_TOTAL_TIME
        }
        return reason(kind, limit, minOf(nextDay, until ?: Long.MAX_VALUE))
      }
    }
    return null
  }

  /** Whether an opening of [pkg] would be refused because its opens limit is used up. */
  fun opensLeft(state: AppState, pkg: String, c: Conditions): Int? {
    var left: Int? = null
    val day = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()
    for (p in state.profiles) {
      if (!isActive(p, state, c)) continue
      for (l in p.dailyLimits()) if (l.kind == LimitKind.OPENS_PER_APP && l.packageName == pkg) {
        val n = l.amount - (c.usage.usage(p.id, day).opensByApp[pkg] ?: 0)
        left = minOf(left ?: n, n)
      }
    }
    return left
  }

  /** Whether any active profile blocks websites (then unsupported browsers are blocked). */
  fun anySiteBlockActive(state: AppState, c: Conditions): Boolean =
    state.profiles.any { isActive(it, state, c) && (it.sites.isNotEmpty() || it.siteMode == BlockMode.ALL_EXCEPT) }

  /**
   * A browser HaltNow can't read is blocked as a whole while any website rule is active.
   * [browsers] are the installed packages that open web links.
   */
  fun decideBrowser(state: AppState, pkg: String, browsers: Set<String>, c: Conditions): BlockReason? {
    if (pkg !in browsers || Browsers.isSupported(pkg)) return null
    val p = state.profiles.firstOrNull {
      isActive(it, state, c) && (it.sites.isNotEmpty() || it.siteMode == BlockMode.ALL_EXCEPT)
    } ?: return null
    val until = Schedule.windowEnd(p, c.time)?.toInstant()?.toEpochMilli()
    return BlockReason(BlockReason.Kind.UNSUPPORTED_BROWSER, p.id, p.name, until)
  }

  /** YouTube Shorts, while an active profile blocks them (#27). */
  fun decideShorts(state: AppState, c: Conditions): BlockReason? =
    decideOption(state, c, ProfileOption.BLOCK_SHORTS, BlockReason.Kind.SHORTS)

  /** Instagram Reels, while an active profile blocks them. */
  fun decideReels(state: AppState, c: Conditions): BlockReason? =
    decideOption(state, c, ProfileOption.BLOCK_REELS, BlockReason.Kind.REELS)

  private fun decideOption(state: AppState, c: Conditions, o: ProfileOption, kind: BlockReason.Kind): BlockReason? {
    val p = state.profiles.firstOrNull { isActive(it, state, c) && it.options.get(o) } ?: return null
    return BlockReason(kind, p.id, p.name, Schedule.windowEnd(p, c.time)?.toInstant()?.toEpochMilli())
  }

  /** [address] is what the address bar shows: a host, or a full link (#62). */
  fun decideSite(state: AppState, address: String, c: Conditions): BlockReason? {
    val a = Sites.parse(address) ?: return null
    for (p in state.profiles) {
      if (!isActive(p, state, c)) continue
      val covering = p.sites.filter { Sites.covers(it, a) }
      // The broadest: a whole site wins over a link.
      val entry = covering.firstOrNull { '/' !in it } ?: covering.minByOrNull { it.length }
      val listed = entry != null
      val until = Schedule.windowEnd(p, c.time)?.toInstant()?.toEpochMilli()
      when (p.siteMode) {
        BlockMode.ONLY_THESE -> if (listed) {
          val link = entry?.takeIf { '/' in it }
          return BlockReason(BlockReason.Kind.LISTED_SITE, p.id, p.name, until, link = link)
        }
        BlockMode.ALL_EXCEPT -> if (!listed) return BlockReason(BlockReason.Kind.NOT_IN_ALLOWED_SITES, p.id, p.name, until)
      }
    }
    return null
  }
}
