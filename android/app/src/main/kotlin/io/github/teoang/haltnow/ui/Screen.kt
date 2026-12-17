package io.github.teoang.haltnow.ui

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList

sealed interface Screen {
  data object Home : Screen
  data object Stats : Screen
  data object Waiting : Screen
  data class Settings(val highlightDelay: Boolean = false) : Screen
  data object About : Screen
  /** A subpage of Settings, opened from its main list. */
  data class SettingsSub(val page: SettingsPage) : Screen
  data object NewProfile : Screen
  data class Profile(val id: String) : Screen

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
    private const val SETTINGS_PAGE = "settings_page:"

    /** A stable name for [s]: saved back stack entries and per-screen saved state (#48). */
    fun encode(s: Screen): String = when (s) {
      Home -> "home"
      Stats -> "stats"
      Waiting -> "waiting"
      is Settings -> if (s.highlightDelay) SETTINGS_DELAY else "settings"
      About -> "about"
      is SettingsSub -> SETTINGS_PAGE + s.page.name
      NewProfile -> "new_profile"
      is Profile -> PROFILE + s.id
    }

    private fun decode(s: String): Screen? = when {
      s.startsWith(PROFILE) -> Profile(s.removePrefix(PROFILE))
      s == SETTINGS_DELAY -> Settings(highlightDelay = true)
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
