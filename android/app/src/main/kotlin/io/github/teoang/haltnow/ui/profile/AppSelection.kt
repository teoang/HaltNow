package io.github.teoang.haltnow.ui.profile

import androidx.compose.runtime.Immutable
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.CategoryRule
import io.github.teoang.haltnow.core.Profile
import kotlinx.serialization.Serializable

/** A category's choice in the picker: on or off, but for the apps in [except]. */
@Immutable
@Serializable
data class CategoryPick(val selected: Boolean, val except: Set<String> = emptySet())

/**
 * The apps checked in the picker, worked out like [Profile.ruleFor]: an app's own choice in
 * [apps], then its category's in [categories], then [all]. Choices equal to what an app would
 * get anyway aren't kept, so the profile only gets the rules that change something.
 *
 * When blocking, [limitedApps] and [limitedCategories] (each with the apps taken out of it) are the
 * limits left as they are: unchecked, until checking one replaces its limit with the block.
 */
@Immutable
@Serializable
data class AppSelection(
  val all: Boolean = false,
  val categories: Map<String, CategoryPick> = emptyMap(),
  val apps: Map<String, Boolean> = emptyMap(),
  val limitedApps: Set<String> = emptySet(),
  val limitedCategories: Map<String, Set<String>> = emptyMap(),
) {
  /** Whether [pkg] keeps its limit, its own or its category's. */
  fun isLimited(pkg: String, categoryOf: (String) -> String?): Boolean =
    pkg in limitedApps || pkg !in apps && inLimitedCategory(pkg, categoryOf)

  private fun inLimitedCategory(pkg: String, categoryOf: (String) -> String?): Boolean =
    categoryOf(pkg)?.let { limitedCategories[it] }?.let { pkg !in it } == true

  fun isSelected(pkg: String, categoryOf: (String) -> String?): Boolean {
    if (isLimited(pkg, categoryOf)) return false
    apps[pkg]?.let { return it }
    val c = categoryOf(pkg)?.let { categories[it] } ?: return all
    return if (pkg in c.except) all else c.selected
  }

  /** [initial] is the selection the picker opened with: an app unchecked again gets back the limit it had. */
  fun withApp(pkg: String, on: Boolean, categoryOf: (String) -> String?, initial: AppSelection = AppSelection()): AppSelection {
    if (!on && pkg in initial.limitedApps) return copy(apps = apps - pkg, limitedApps = limitedApps + pkg)
    if (pkg in limitedApps) return copy(limitedApps = limitedApps - pkg).withApp(pkg, on, categoryOf)
    val rest = apps - pkg
    // Its category keeps its limit: the app is blocked on its own, or follows it again.
    if (inLimitedCategory(pkg, categoryOf)) return copy(apps = if (on) rest + (pkg to true) else rest)
    val cat = categoryOf(pkg)
    val c = cat?.let { categories[it] }
    if (cat != null && c != null) {
      // A category kept here is never the same as [all]: [on] is one or the other.
      val except = if (on == c.selected) c.except - pkg else c.except + pkg
      return copy(apps = rest, categories = categories + (cat to c.copy(except = except)))
    }
    return copy(apps = if (on == all) rest else rest + (pkg to on))
  }

  /** Checks or unchecks a whole category: its apps follow it again. */
  fun withCategory(cat: String, on: Boolean, members: Collection<String>, initial: AppSelection = AppSelection()): AppSelection {
    val rest = copy(apps = apps - members.toSet(), limitedApps = limitedApps - members.toSet(), limitedCategories = limitedCategories - cat)
    val limit = initial.limitedCategories[cat]
    val back = if (on) emptySet() else initial.limitedApps.intersect(members.toSet())
    return rest.copy(
      categories = if (on == all || !on && limit != null) categories - cat else categories + (cat to CategoryPick(on)),
      limitedApps = rest.limitedApps + back,
      limitedCategories = if (!on && limit != null) rest.limitedCategories + (cat to limit) else rest.limitedCategories,
    )
  }

  /** Checks everything but what keeps its limit, or unchecks everything: the limits of [initial] are back. */
  fun withAll(on: Boolean, categoryOf: (String) -> String?, initial: AppSelection = AppSelection()): AppSelection =
    if (!on) AppSelection(limitedApps = initial.limitedApps, limitedCategories = initial.limitedCategories)
    else AppSelection(
      all = true,
      apps = apps.filter { (pkg, checked) -> checked && inLimitedCategory(pkg, categoryOf) },
      limitedApps = limitedApps,
      limitedCategories = limitedCategories,
    )

  fun count(packages: Collection<String>, categoryOf: (String) -> String?) = packages.count { isSelected(it, categoryOf) }

  companion object {
    private val blockDomain = setOf(AppRule.Access.BLOCKED, AppRule.Access.ALLOWED)

    /** What the profile blocks: checked means Blocked. */
    fun blocked(p: Profile): AppSelection {
      val all = p.otherApps == AppAccess.BLOCKED
      return AppSelection(
        all = all,
        categories = p.categoryRules.filterValues { it.rule.access in blockDomain }
          .mapValues { (_, c) -> CategoryPick(c.rule.access == AppRule.Access.BLOCKED, c.except) }
          .filterValues { it.selected != all },
        // The same as [all] still says something where the category says otherwise.
        apps = p.appRules.filterValues { it.access in blockDomain }
          .mapValues { (_, r) -> r.access == AppRule.Access.BLOCKED }
          .filter { (pkg, on) -> on != all || Categories.of(pkg) in p.categoryRules },
        limitedApps = p.appRules.filterValues { it.access == AppRule.Access.LIMITED }.keys,
        limitedCategories = p.categoryRules.filterValues { it.rule.access == AppRule.Access.LIMITED }.mapValues { (_, c) -> c.except },
      )
    }

    /** What the profile limits: checked means Limited. */
    fun limited(p: Profile): AppSelection = AppSelection(
      categories = p.categoryRules.filterValues { it.rule.access == AppRule.Access.LIMITED }
        .mapValues { (_, c) -> CategoryPick(true, c.except) },
      apps = p.appRules.filterValues { it.access == AppRule.Access.LIMITED }.mapValues { true },
    )
  }
}

/** The profile blocking what [s] checks. Limited apps and categories stay as they are, unless checked. */
fun Profile.withBlocked(s: AppSelection): Profile {
  val limitedApps = appRules.filterKeys { it in s.limitedApps }
  val limitedCats = categoryRules.filterKeys { it in s.limitedCategories }
  return copy(
    otherApps = if (s.all) AppAccess.BLOCKED else AppAccess.ALLOWED,
    appRules = limitedApps + s.apps.filterKeys { it !in limitedApps }
      .mapValues { (_, on) -> if (on) AppRule.BLOCKED else AppRule.ALLOWED },
    categoryRules = limitedCats + s.categories.filterKeys { it !in limitedCats }
      .mapValues { (_, c) -> CategoryRule(if (c.selected) AppRule.BLOCKED else AppRule.ALLOWED, c.except) },
  )
}

/**
 * The profile limiting what [s] checks: what was limited keeps its limit, what is new gets
 * [rule]. Blocked and allowed apps and categories stay as they are.
 */
fun Profile.withLimited(s: AppSelection, rule: AppRule): Profile {
  val oldApps = appRules.filterValues { it.access == AppRule.Access.LIMITED }
  val oldCats = categoryRules.filterValues { it.rule.access == AppRule.Access.LIMITED }
  val apps = s.apps.filterValues { it }.keys
  val cats = s.categories.filterValues { it.selected }
  return copy(
    appRules = appRules - oldApps.keys + apps.associateWith { oldApps[it] ?: rule },
    categoryRules = categoryRules - oldCats.keys + cats.mapValues { (cat, c) -> CategoryRule(oldCats[cat]?.rule ?: rule, c.except) },
  )
}

/** Whether [s] limits an app or a category the profile doesn't limit yet: it needs an amount. */
fun Profile.limitsNew(s: AppSelection): Boolean =
  s.apps.any { (pkg, on) -> on && appRules[pkg]?.access != AppRule.Access.LIMITED } ||
    s.categories.any { (cat, c) -> c.selected && categoryRules[cat]?.rule?.access != AppRule.Access.LIMITED }
