package io.github.teoang.haltnow.core

/**
 * "Block new apps": an app installed from any source becomes Blocked in every profile
 * that has the option on and lets other apps through, until its rule is changed (which waits
 * for `D`). Where other apps are blocked it is blocked already. An app with a rule keeps it, and
 * an app in a category with a rule follows its category.
 */
object NewApps {

  /** Changes that catch [installed] packages. Tightening, so they apply at once. */
  fun catch(state: AppState, installed: Collection<String>): List<Change> = buildList {
    for (p in state.profiles) {
      if (!p.options.blockNewApps || p.otherApps == AppAccess.BLOCKED) continue
      for (pkg in installed.sorted()) if (pkg !in p.appRules && p.categoryFor(pkg) == null) add(SetAppRule(p.id, pkg, AppRule.BLOCKED))
    }
  }

  /**
   * Packages that appeared since [known] was saved: covers installs while HaltNow wasn't
   * running. An empty [known] means first run: nothing is new.
   */
  fun appeared(known: Set<String>, now: Set<String>): Set<String> =
    if (known.isEmpty()) emptySet() else now - known
}
