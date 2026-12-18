package io.github.teoang.haltnow.core

/**
 * Converts profiles saved by older versions. A single start and end time becomes the only time
 * window. Before app rules: a list of apps that was either blocked or the only
 * ones allowed ([Profile.legacyAppMode]), daily limits kept apart from it, and apps caught by
 * "Block new apps" in a list of their own. Blocking stays exactly the same:
 * - "Block these apps": the listed apps and caught new apps become Blocked, apps with a limit
 *   become Limited, other apps are allowed.
 * - "Block all except these": the listed apps become Allowed (Limited when they had a limit),
 *   other apps are blocked.
 * - The limit on all apps becomes the screen time. Limits that could never apply (on an app
 *   that was blocked anyway) are dropped.
 *
 * Changes still waiting on the old fields are turned into the changes they now mean, keeping
 * their times.
 */
object LegacyRules {

  fun hasLegacy(p: Profile): Boolean = hasLegacyApps(p) || p.legacyStartMinute != null || p.legacyEndMinute != null

  private fun hasLegacyApps(p: Profile): Boolean =
    p.legacyAppMode == BlockMode.ALL_EXCEPT || p.legacyApps.isNotEmpty() ||
      p.legacyLimits.isNotEmpty() || p.legacyNewApps.isNotEmpty()

  fun migrate(p: Profile): Profile = migrateApps(migrateWindow(p))

  /** The single window of older versions becomes the only time window. */
  private fun migrateWindow(p: Profile): Profile {
    if (p.legacyStartMinute == null && p.legacyEndMinute == null) return p
    val start = p.legacyStartMinute ?: 9 * 60
    val end = p.legacyEndMinute ?: 18 * 60
    return p.copy(windows = listOf(TimeWindow(start, end)), legacyStartMinute = null, legacyEndMinute = null)
  }

  private fun migrateApps(p: Profile): Profile {
    if (!hasLegacyApps(p)) return p
    val rules = LinkedHashMap(p.appRules)
    val perApp = p.legacyLimits.filter { it.kind != LimitKind.MINUTES_ALL_APPS && it.packageName != null }
      .groupBy { it.packageName!! }
    fun limited(pkg: String): AppRule? {
      val ls = perApp[pkg] ?: return null
      return AppRule.limited(
        minutes = ls.filter { it.kind == LimitKind.MINUTES_PER_APP }.minOfOrNull { it.amount },
        opens = ls.filter { it.kind == LimitKind.OPENS_PER_APP }.minOfOrNull { it.amount },
      )
    }
    val other = when (p.legacyAppMode) {
      BlockMode.ONLY_THESE -> {
        for (pkg in p.legacyApps.sorted()) rules[pkg] = AppRule.BLOCKED
        for (pkg in perApp.keys.sorted()) if (pkg !in p.legacyApps) rules[pkg] = limited(pkg)!!
        AppAccess.ALLOWED
      }
      BlockMode.ALL_EXCEPT -> {
        for (pkg in p.legacyApps.sorted()) rules[pkg] = limited(pkg) ?: AppRule.ALLOWED
        AppAccess.BLOCKED
      }
    }
    // A caught new app was blocked whatever the list said.
    for (pkg in p.legacyNewApps.sorted()) rules[pkg] = AppRule.BLOCKED
    val total = p.legacyLimits.filter { it.kind == LimitKind.MINUTES_ALL_APPS }.minOfOrNull { it.amount }
    return p.copy(
      otherApps = other,
      appRules = rules,
      screenTimeMinutes = listOfNotNull(p.screenTimeMinutes, total).minOrNull(),
      legacyAppMode = BlockMode.ONLY_THESE,
      legacyApps = emptySet(),
      legacyLimits = emptyList(),
      legacyNewApps = emptySet(),
    )
  }

  fun migrate(backup: Backup): Backup =
    if (backup.profiles.none(::hasLegacy)) backup else backup.copy(profiles = backup.profiles.map(::migrate))

  fun migrate(state: AppState): AppState {
    val needed = state.profiles.any(::hasLegacy) || state.pending.any { pc ->
      when (val c = pc.change) {
        is LegacyAppChange -> true
        is CreateProfile -> hasLegacy(c.profile)
        is RestoreBackup -> c.backup.profiles.any(::hasLegacy)
        else -> false
      }
    }
    if (!needed) return state
    val legacyById = state.profiles.associateBy { it.id }
    val converted = state.pending.flatMap { pc ->
      when (val c = pc.change) {
        is LegacyAppChange -> {
          val p = legacyById[c.profileId] ?: return@flatMap emptyList()
          ProfileDiff.changes(migrate(p), migrate(c.applyLegacy(p)))
            .mapIndexed { i, ch -> pc.copy(id = if (i == 0) pc.id else "${pc.id}/$i", change = ch) }
        }
        is CreateProfile -> listOf(pc.copy(change = c.copy(profile = migrate(c.profile))))
        is RestoreBackup -> listOf(pc.copy(change = c.copy(backup = migrate(c.backup))))
        else -> listOf(pc)
      }
    }
    // Two old changes can now touch the same field: the one applying last wins, as it would have.
    val byField = LinkedHashMap<String, PendingChange>()
    for (pc in converted) {
      val prev = byField[pc.change.field]
      if (prev == null || pc.appliesAt >= prev.appliesAt) byField[pc.change.field] = pc
    }
    return state.copy(profiles = state.profiles.map(::migrate), pending = byField.values.toList())
  }
}
