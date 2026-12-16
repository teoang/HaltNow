package io.github.teoang.haltnow.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/**
 * Shows the top of [stack]. Each screen in the stack keeps its saved state (scroll position,
 * open section, wizard step) while another screen is on top of it, and drops it once it leaves
 * the stack, however it leaves (#48, #55).
 */
@Composable
fun ScreenStack(stack: List<Screen>, content: @Composable (Screen) -> Unit) {
  val saved = rememberSaveableStateHolder()
  val inStack = stack.map(Screen::encode).toSet()
  val known = remember { mutableSetOf<String>() }
  LaunchedEffect(inStack) {
    (known - inStack).forEach(saved::removeState)
    known.clear()
    known.addAll(inStack)
  }
  AnimatedContent(stack.last(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { screen ->
    saved.SaveableStateProvider(Screen.encode(screen)) { content(screen) }
  }
}

/**
 * Like [ScreenStack], for subpages inside a screen (profile sections, Do Not Disturb display
 * settings, #67). Ancestors in [stack] keep their scroll position while a subpage is open, and
 * closed subpages drop their state so reopening them starts at the top.
 */
@Composable
fun SubpageStack(stack: List<String>, content: @Composable (String) -> Unit) {
  val saved = rememberSaveableStateHolder()
  val inStack = stack.toSet()
  val known = remember { mutableSetOf<String>() }
  LaunchedEffect(inStack) {
    (known - inStack).forEach(saved::removeState)
    known.clear()
    known.addAll(inStack)
  }
  val top = stack.last()
  saved.SaveableStateProvider(top) { content(top) }
}
