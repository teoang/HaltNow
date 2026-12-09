package io.github.teoang.haltnow.core

/**
 * "Block new apps" (SPEC §1): an app installed from any source is added to every profile that
 * has the option on, and stays blocked until it is unblocked (which waits for `D`).
 */
object NewApps {

  /** Changes that catch [installed] packages. Tightening, so they apply at once. */
  fun catch(state: AppState, installed: Collection<String>): List<Change> = buildList {
    for (p in state.profiles) {
      if (!p.options.blockNewApps) continue
      for (pkg in installed.sorted()) if (pkg !in p.newApps) add(SetNewApp(p.id, pkg, true))
    }
  }

  /**
   * Packages that appeared since [known] was saved: covers installs while HaltNow wasn't
   * running. An empty [known] means first run: nothing is new.
   */
  fun appeared(known: Set<String>, now: Set<String>): Set<String> =
    if (known.isEmpty()) emptySet() else now - known
}
