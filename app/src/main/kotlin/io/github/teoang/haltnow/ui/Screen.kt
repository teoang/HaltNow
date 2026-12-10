package io.github.teoang.haltnow.ui

sealed interface Screen {
  data object Home : Screen
  data object Waiting : Screen
  data object Settings : Screen
  data object About : Screen
  data object NewProfile : Screen
  data object Onboarding : Screen
  data class Profile(val id: String) : Screen
}
