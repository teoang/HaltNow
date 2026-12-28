package io.github.teoang.haltnow.core.sections

import io.github.teoang.haltnow.core.Sites
import kotlinx.serialization.Serializable

/**
 * An app that has sections. [name] is its brand, the same in every language. [packages] are the app
 * and the modified versions of it that have the same screens.
 */
data class SectionApp(val name: String, val packages: List<String>) {
  constructor(name: String, vararg packages: String) : this(name, packages.toList())
}

/**
 * A part of an app that a profile can block on its own, like YouTube's Home.
 *
 * Only what is the same everywhere is here. How a section is found on screen is in the app module
 * (`guard/sections`), its texts too (`ui/sections`).
 */
data class AppSection(
  /** Saved in profiles, waiting changes and unblocks: never change or reuse it. */
  val id: String,
  val app: SectionApp,
  /** Its page on the app's website, null when only the app can be checked. */
  val website: WebPage? = null,
  /** What can stay available while the section is blocked. */
  val exceptions: List<SectionException> = emptyList(),
) {
  override fun toString() = id
}

/** Something left available inside a blocked section. The same rule as [AppSection.id] applies to [id]. */
data class SectionException(val id: String)

/** A page of a website, on any host of [domain]. With [andUnder], the pages below it too. */
data class WebPage(val domain: String, val paths: Set<String>, val andUnder: Boolean) {
  fun matches(address: Sites.Address): Boolean =
    Sites.matches(address.host, domain) &&
      paths.any { address.path == it || andUnder && address.path.startsWith("$it/") }

  companion object {
    /** The first page of [domain], without the pages below it. */
    fun home(domain: String) = WebPage(domain, setOf(""), andUnder = false)
    fun only(domain: String, path: String) = WebPage(domain, setOf(path), andUnder = false)
    fun under(domain: String, vararg paths: String) = WebPage(domain, paths.toSet(), andUnder = true)
  }
}

/** A profile's rule for one section. Having a rule means blocking it, apart from its [exceptions]. */
@Serializable
data class SectionRule(val exceptions: Set<String> = emptySet())

/** These rules with [section] blocked, or not any more: its exceptions go with it. */
fun Map<String, SectionRule>.with(section: String, on: Boolean): Map<String, SectionRule> =
  if (on) this + (section to (this[section] ?: SectionRule())) else this - section

/** These rules with [exception] left available in [section], or not. No effect while it isn't blocked. */
fun Map<String, SectionRule>.withException(section: String, exception: String, on: Boolean): Map<String, SectionRule> {
  val rule = this[section] ?: return this
  return this + (section to rule.copy(exceptions = if (on) rule.exceptions + exception else rule.exceptions - exception))
}
