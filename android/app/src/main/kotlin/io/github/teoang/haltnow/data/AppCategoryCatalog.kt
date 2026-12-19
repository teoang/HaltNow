package io.github.teoang.haltnow.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.Categories
import kotlinx.serialization.json.Json

/**
 * Sorts apps into categories: the hand-made list in `assets/app_categories.json` first, then the
 * category an installed app declares to Android. Fills [Categories.byPackage].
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

  private fun declared(category: Int): AppCategory? = when (category) {
    ApplicationInfo.CATEGORY_GAME -> AppCategory.GAMES
    ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.SOCIAL
    ApplicationInfo.CATEGORY_NEWS -> AppCategory.NEWS
    ApplicationInfo.CATEGORY_VIDEO -> AppCategory.VIDEO
    ApplicationInfo.CATEGORY_AUDIO -> AppCategory.MUSIC
    ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.PRODUCTIVITY
    else -> null
  }

  private companion object {
    const val FILE = "app_categories.json"
  }
}
