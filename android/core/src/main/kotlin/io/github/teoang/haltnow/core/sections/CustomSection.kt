@file:OptIn(UsersOwn::class)

package io.github.teoang.haltnow.core.sections

import io.github.teoang.haltnow.core.UsersOwn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A part of an app that the user chose by themselves, for apps [SectionCatalog] doesn't know (BETA).
 * It is always covered, never left with Back: a section wrongly recognized must not close the app.
 */
@Serializable
data class CustomSection(
  val id: String,
  val packageName: String,
  /** Distinct controls or words inside what is hidden, from the screen or the user. */
  @property:UsersOwn val labels: List<String> = emptyList(),
  val target: SectionTarget,
  /** Being tried: it hides the same, but can be removed without the Time Delay. */
  val isTest: Boolean = false,
) {
  /** Whether [other] hides the same thing. */
  fun hidesSameAs(other: CustomSection) = packageName == other.packageName && target == other.target

  override fun toString() = "custom section $id"
}

/** What a [CustomSection] hides. */
@Serializable
sealed interface SectionTarget {
  /** One view, as small as a button, or all those like it. */
  @Serializable
  @SerialName("view")
  data class OneView(val mark: ViewMark) : SectionTarget

  /** What is in a page, leaving its bars usable. */
  @Serializable
  @SerialName("page")
  data class Page(val signs: List<PageSign>) : SectionTarget

  /** The buttons and posts with one of [words], or the [wholePage] that shows one. */
  @Serializable
  @SerialName("words")
  data class Words(@property:UsersOwn val words: List<String>, val wholePage: Boolean = false) : SectionTarget
}

/**
 * How to find a view again. Its [id] is enough when it's the only one with it; else its [label], or
 * the [path] to it from the closest view that can be found by id ([from]), or from the window.
 */
@Serializable
data class ViewMark(
  val kind: String,
  val id: String? = null,
  @property:UsersOwn val label: String? = null,
  val from: String? = null,
  val path: List<Step>? = null,
) {
  /** The child number [index] among those of the same [kind]. Null: any of them. */
  @Serializable
  data class Step(val kind: String, val index: Int?)
}

/** Something a page has and the others don't. */
@Serializable
data class PageSign(val kind: Kind, @property:UsersOwn val value: String) {
  /** From the most reliable. */
  @Serializable
  enum class Kind { SELECTED, TITLE, ID, LABEL }
}
