package io.github.teoang.haltnow.guard

import android.content.Context
import io.github.teoang.haltnow.core.NewApps
import io.github.teoang.haltnow.data.InstalledApps
import io.github.teoang.haltnow.data.StateRepository

/** Blocks the apps just installed where `Block new apps` is on, also those installed while HaltNow wasn't running. */
internal class NewAppsWatcher(private val context: Context, private val repo: StateRepository, private val installed: InstalledApps) {

  private val saved = context.createDeviceProtectedStorageContext().getSharedPreferences("packages", Context.MODE_PRIVATE)

  private fun known(): Set<String> = saved.getStringSet("known", null).orEmpty()

  /** Remembers the apps on the phone: any other one found later is new. */
  fun save() {
    saved.edit().putStringSet("known", installed.launchablePackages()).apply()
  }

  /** Apps installed while HaltNow wasn't running. */
  fun catchMissed() {
    catch(NewApps.appeared(known(), installed.launchablePackages()))
    save()
  }

  fun catch(pkgs: Set<String>) {
    if (pkgs.isEmpty()) return
    // Only apps a user can open: libraries and overlays installed in the background don't count.
    val launchable = installed.launchablePackages()
    val fresh = pkgs.filter { it != context.packageName && it in launchable }
    if (fresh.isEmpty()) return
    val changes = NewApps.catch(repo.state.value, fresh)
    if (changes.isNotEmpty()) repo.submit(changes)
  }
}
