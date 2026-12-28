package io.github.teoang.haltnow.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import kotlinx.serialization.json.Json

/**
 * Sorts apps into categories: the hand-made list in `assets/app_categories.json` first, then
 * games as declared to Android. Fills [Categories.byPackage].
 *
 * Other declared categories aren't used: apps pick them freely and often wrongly (Chrome,
 * Firefox and Meet declare Social), and a wrong one blocks apps the user never chose.
 */
class AppCategoryCatalog(private val context: Context) {

  /** Package to category id, from the hand-made list. Read once. */
  private val listed: Map<String, String> by lazy {
    try {
      val text = context.assets.open(FILE).bufferedReader().use { it.readText() }
      buildMap {
        for ((id, packages) in Json.decodeFromString<Map<String, List<String>>>(text)) {
          if (AppCategory.of(id) == null) continue
          for (pkg in packages) putIfAbsent(pkg, id)
        }
      }
    } catch (e: Exception) {
      Log.e("HaltNow", "Can't read $FILE", e)
      DiagnosticLog.error("categories of apps", e)
      emptyMap()
    }
  }

  /** Reads the list and the installed apps again. Slow: call it off the main thread. */
  fun refresh() {
    val declared = context.packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
      .mapNotNull { info -> declared(info.category)?.let { info.packageName to it.id } }
      .toMap()
    Categories.byPackage = declared + listed
  }

  private fun declared(category: Int): AppCategory? =
    if (category == ApplicationInfo.CATEGORY_GAME) AppCategory.GAMES else null

  private companion object {
    const val FILE = "app_categories.json"
  }
}
