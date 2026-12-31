package io.github.teoang.haltnow.ui

import androidx.navigation3.runtime.NavKey
import io.github.teoang.haltnow.core.BlockReason
import kotlinx.serialization.Serializable

/** A profile section to highlight when arriving from a block banner or waiting change. */
@Serializable
enum class ProfileHighlight { APPS, SITES, APP_SECTIONS, WHEN, PLACE, DND }

/** A Settings row to scroll to and highlight when arriving from Home or Waiting changes. */
@Serializable
enum class SettingsHighlight { DELAY, PREVENT_BYPASSES, VACATION, EMERGENCY, GENERAL, PRIVACY, UPDATES, BACKUP, TROUBLESHOOTING }

/** Which section of a profile explains [kind], or null when none applies. */
fun highlightSectionFor(kind: BlockReason.Kind?): ProfileHighlight? = when (kind) {
  BlockReason.Kind.LISTED_APP,
  BlockReason.Kind.NOT_IN_ALLOWED_APPS,
  BlockReason.Kind.LIMIT_APP_TIME,
  BlockReason.Kind.LIMIT_APP_OPENS,
  BlockReason.Kind.BREAK,
  BlockReason.Kind.LIMIT_TOTAL_TIME -> ProfileHighlight.APPS
  BlockReason.Kind.LISTED_SITE,
  BlockReason.Kind.NOT_IN_ALLOWED_SITES,
  BlockReason.Kind.UNSUPPORTED_BROWSER -> ProfileHighlight.SITES
  BlockReason.Kind.APP_SECTION -> ProfileHighlight.APP_SECTIONS
  BlockReason.Kind.QUICK_BLOCK, null -> null
}

@Serializable
sealed interface Screen : NavKey {
  @Serializable data object Home : Screen
  @Serializable data object Stats : Screen
  @Serializable data object Waiting : Screen
  @Serializable data class Settings(val highlight: SettingsHighlight? = null) : Screen
  @Serializable data object About : Screen
  /** A subpage of Settings, opened from its main list. */
  @Serializable data class SettingsSub(val page: SettingsPage) : Screen
  /** Diagnostic mode, opened from Troubleshooting like the light log. */
  @Serializable data object Diagnostics : Screen
  @Serializable data object LightLog : Screen
  @Serializable data object NewProfile : Screen
  @Serializable data class Dumbphone(val openDnd: Boolean = false) : Screen
  @Serializable data class Profile(
    val id: String,
    val highlight: ProfileHighlight? = null,
    val highlightReason: BlockReason.Kind? = null,
    /** The App section to highlight (`AppSection.id`). */
    val appSection: String? = null,
  ) : Screen
}

/** The subpages of Settings, in the order they are listed. */
@Serializable
enum class SettingsPage { EMERGENCY, GENERAL, PRIVACY, UPDATES, BACKUP, TROUBLESHOOTING }
