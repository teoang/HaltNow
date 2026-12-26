package io.github.teoang.haltnow.ui.profile

import androidx.compose.runtime.Immutable
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppRule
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
 */
@Immutable
@Serializable
data class AppSelection(
  val all: Boolean = false,
  val categories: Map<String, CategoryPick> = emptyMap(),
  val apps: Map<String, Boolean> = emptyMap(),
) {
  fun isSelected(pkg: String, categoryOf: (String) -> String?): Boolean {
    apps[pkg]?.let { return it }
    val c = categoryOf(pkg)?.let { categories[it] } ?: return all
    return if (pkg in c.except) all else c.selected
  }

  fun withApp(pkg: String, on: Boolean, categoryOf: (String) -> String?): AppSelection {
    val rest = apps - pkg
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
  fun withCategory(cat: String, on: Boolean, members: Collection<String>): AppSelection = copy(
    apps = apps - members.toSet(),
    categories = if (on == all) categories - cat else categories + (cat to CategoryPick(on)),
  )

  fun withAll(on: Boolean) = AppSelection(all = on)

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
        apps = p.appRules.filterValues { it.access in blockDomain }
          .mapValues { (_, r) -> r.access == AppRule.Access.BLOCKED }
          .filterValues { it != all },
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

/** The profile blocking what [s] checks. Limited apps and categories stay as they are. */
fun Profile.withBlocked(s: AppSelection): Profile {
  val limitedApps = appRules.filterValues { it.access == AppRule.Access.LIMITED }
  val limitedCats = categoryRules.filterValues { it.rule.access == AppRule.Access.LIMITED }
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
