package io.github.teoang.haltnow.ui

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList

sealed interface Screen {
  data object Home : Screen
  data object Waiting : Screen
  data class Settings(val highlightStrict: Boolean = false) : Screen
  data object About : Screen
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
    private const val SETTINGS_STRICT = "settings:strict"

    /** A stable name for [s]: saved back stack entries and per-screen saved state (#48). */
    fun encode(s: Screen): String = when (s) {
      Home -> "home"
      Waiting -> "waiting"
      is Settings -> if (s.highlightStrict) SETTINGS_STRICT else "settings"
      About -> "about"
      NewProfile -> "new_profile"
      is Profile -> PROFILE + s.id
    }

    private fun decode(s: String): Screen? = when {
      s.startsWith(PROFILE) -> Profile(s.removePrefix(PROFILE))
      s == SETTINGS_STRICT -> Settings(highlightStrict = true)
      else -> when (s) {
        "home" -> Home
        "waiting" -> Waiting
        "settings" -> Settings()
        "about" -> About
        "new_profile" -> NewProfile
        else -> null
      }
    }
  }
}
