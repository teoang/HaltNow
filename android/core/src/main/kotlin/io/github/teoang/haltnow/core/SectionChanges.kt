package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.SectionException
import io.github.teoang.haltnow.core.sections.with
import io.github.teoang.haltnow.core.sections.withException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Blocks a section of an app ([AppSection.id]) or stops blocking it. Its exceptions go with it. */
@Serializable
@SerialName("section")
data class SetSection(override val profileId: String, val section: String, val on: Boolean) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.section(profileId, section)
  override fun loosens(state: AppState, now: Long): Boolean =
    !on && state.profile(profileId)?.sections?.containsKey(section) == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(sections = it.sections.with(section, on)) }
}

/**
 * Adds a [CustomSection], changes it, or removes it (null). One that is being tried goes at once:
 * nobody relies on it yet.
 */
@Serializable
@SerialName("custom_section")
data class SetCustomSection(override val profileId: String, val sectionId: String, val section: CustomSection?) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.customSection(profileId, sectionId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val was = state.profile(profileId)?.customSections?.find { it.id == sectionId } ?: return false
    if (was.isTest) return false
    return section == null || section.isTest || !section.hidesSameAs(was)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    val list = p.customSections
    p.copy(
      customSections = when {
        section == null -> list.filterNot { it.id == sectionId }
        list.any { it.id == sectionId } -> list.map { if (it.id == sectionId) section else it }
        else -> list + section
      },
    )
  }
}

/** Leaves a part of a blocked section available ([SectionException.id]), or blocks that too. */
@Serializable
@SerialName("section_exception")
data class SetSectionException(
  override val profileId: String,
  val section: String,
  val exception: String,
  val on: Boolean,
) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.sectionException(profileId, section, exception)
  override fun loosens(state: AppState, now: Long): Boolean {
    val rule = state.profile(profileId)?.sections?.get(section) ?: return false
    return on && exception !in rule.exceptions
  }
  override fun apply(state: AppState) =
    state.updateProfile(profileId) { it.copy(sections = it.sections.withException(section, exception, on)) }
}
