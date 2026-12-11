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
