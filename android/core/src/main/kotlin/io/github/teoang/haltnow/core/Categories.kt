package io.github.teoang.haltnow.core

import kotlinx.serialization.Serializable

/**
 * The categories apps are sorted into. Profiles store a category by its [id], so an id never
 * changes once released; the order here is the order shown.
 */
enum class AppCategory(val id: String) {
  SOCIAL("social"),
  VIDEO("video"),
  MUSIC("music"),
  MESSAGING("messaging"),
  FORUMS("forums"),
  BROWSERS("browsers"),
  NEWS("news"),
  GAMES("games"),
  SHOPPING("shopping"),
  DATING("dating"),
  BETTING("betting"),
  AI("ai"),
  PAYMENTS("payments"),
  PRODUCTIVITY("productivity"),
  ;

  companion object {
    private val byId = entries.associateBy { it.id }
    fun of(id: String): AppCategory? = byId[id]
  }
}

/**
 * Which category each package is in: the hand-made list, then the category the app declares.
 * The app fills [byPackage] once at start and again when apps are installed; until then no app
 * is in a category.
 */
object Categories {
  @Volatile
  var byPackage: Map<String, String> = emptyMap()

  fun of(pkg: String): String? = byPackage[pkg]
}

/**
 * A category's rule in a profile: every app of the category follows [rule], apps installed later
 * too, except the apps in [except] and the apps with a rule of their own (the more specific rule
 * always wins; an app with limits of its own has the category's too).
 */
@Serializable
data class CategoryRule(
  val rule: AppRule,
  /** Apps of the category that don't follow it: they follow the rule for other apps. */
  val except: Set<String> = emptySet(),
  /** Apps blocked instead of limited with the others, whose use still takes from the limits while that waits to end. */
  val stillCounted: Set<String> = emptySet(),
)
