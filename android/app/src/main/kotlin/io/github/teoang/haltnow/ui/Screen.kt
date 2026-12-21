package io.github.teoang.haltnow.ui

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.ProfileOption

/** A profile section to highlight when arriving from a block banner. */
enum class ProfileHighlight { APPS, SITES, APP_SECTIONS }

/** Which section of a profile explains [kind], or null when none applies. */
fun highlightSectionFor(kind: BlockReason.Kind?): ProfileHighlight? = when (kind) {
  BlockReason.Kind.LISTED_APP,
  BlockReason.Kind.NOT_IN_ALLOWED_APPS,
  BlockReason.Kind.LIMIT_APP_TIME,
  BlockReason.Kind.LIMIT_APP_OPENS,
  BlockReason.Kind.LIMIT_TOTAL_TIME -> ProfileHighlight.APPS
  BlockReason.Kind.LISTED_SITE,
  BlockReason.Kind.NOT_IN_ALLOWED_SITES,
  BlockReason.Kind.UNSUPPORTED_BROWSER -> ProfileHighlight.SITES
  BlockReason.Kind.SHORTS,
  BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS,
  BlockReason.Kind.REELS,
  BlockReason.Kind.WHATSAPP_UPDATES,
  BlockReason.Kind.WHATSAPP_COMMUNITIES -> ProfileHighlight.APP_SECTIONS
  BlockReason.Kind.QUICK_BLOCK, null -> null
}

/** Which App section option explains [kind], or null when [kind] isn't an App section block. */
fun highlightOptionFor(kind: BlockReason.Kind?): ProfileOption? = when (kind) {
  BlockReason.Kind.SHORTS -> ProfileOption.BLOCK_SHORTS
  BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS -> ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS
  BlockReason.Kind.REELS -> ProfileOption.BLOCK_REELS
  BlockReason.Kind.WHATSAPP_UPDATES -> ProfileOption.BLOCK_WHATSAPP_UPDATES
  BlockReason.Kind.WHATSAPP_COMMUNITIES -> ProfileOption.BLOCK_WHATSAPP_COMMUNITIES
  else -> null
}

sealed interface Screen {
  data object Home : Screen
  data object Stats : Screen
  data object Waiting : Screen
  data class Settings(val highlightDelay: Boolean = false, val highlightUpdates: Boolean = false) : Screen
  data object About : Screen
  /** A subpage of Settings, opened from its main list. */
  data class SettingsSub(val page: SettingsPage) : Screen
  data object NewProfile : Screen
  data class Profile(val id: String, val highlightReason: BlockReason.Kind? = null) : Screen

  companion object {
    /**
     * Keeps the back stack when Android recreates the activity (a theme change, for example
     * from a Do Not Disturb mode that turns on the dark theme) or restarts the process (#34).
     */
    val BackStackSaver = listSaver<SnapshotStateList<Screen>, String>(
      save = { stack -> stack.map(::encode) },
      restore = { saved -> saved.mapNotNull(::decode).ifEmpty { listOf(Home) }.toMutableStateList() },
    )

    private const val PROFILE = "profile:"
    private const val SETTINGS_DELAY = "settings:delay"
    private const val SETTINGS_UPDATES = "settings:updates"
    private const val SETTINGS_PAGE = "settings_page:"

    /** A stable name for [s]: saved back stack entries and per-screen saved state (#48). */
    fun encode(s: Screen): String = when (s) {
      Home -> "home"
      Stats -> "stats"
      Waiting -> "waiting"
      is Settings -> when {
        s.highlightDelay -> SETTINGS_DELAY
        s.highlightUpdates -> SETTINGS_UPDATES
        else -> "settings"
      }
      About -> "about"
      is SettingsSub -> SETTINGS_PAGE + s.page.name
      NewProfile -> "new_profile"
      is Profile -> if (s.highlightReason != null) "$PROFILE${s.id}:${s.highlightReason.name}" else PROFILE + s.id
    }

    internal fun decode(s: String): Screen? = when {
      s.startsWith(PROFILE) -> {
        val rest = s.removePrefix(PROFILE)
        val sep = rest.lastIndexOf(':')
        val parsed = if (sep > 0) BlockReason.Kind.entries.find { it.name == rest.substring(sep + 1) } else null
        if (parsed != null) Profile(rest.substring(0, sep), parsed) else Profile(rest)
      }
      s == SETTINGS_DELAY -> Settings(highlightDelay = true)
      s == SETTINGS_UPDATES -> Settings(highlightUpdates = true)
      s.startsWith(SETTINGS_PAGE) -> SettingsPage.entries.find { it.name == s.removePrefix(SETTINGS_PAGE) }?.let(::SettingsSub)
      else -> when (s) {
        "home" -> Home
        "stats" -> Stats
        "waiting" -> Waiting
        "settings" -> Settings()
        "about" -> About
        "new_profile" -> NewProfile
        else -> null
      }
    }
  }
}

/** The subpages of Settings, in the order they are listed. */
enum class SettingsPage { EMERGENCY, GENERAL, PRIVACY, UPDATES, BACKUP }
