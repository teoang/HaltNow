package io.github.teoang.haltnow.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import io.github.teoang.haltnow.ui.components.screenBackground

/**
 * Displays [stack] via Navigation 3's [NavDisplay], giving every screen interactive predictive back
 * previews and per-entry saved state (scroll position, open section, wizard step) that is dropped
 * automatically once an entry leaves the stack (#48, #55).
 */
@Composable
fun ScreenStack(
  stack: List<Screen>,
  onBack: () -> Unit = { if (stack is MutableList<Screen> && stack.size > 1) stack.removeAt(stack.lastIndex) },
  content: @Composable (Screen) -> Unit,
) {
  NavDisplay(
    backStack = stack,
    onBack = onBack,
    transitionSpec = { fadeIn() togetherWith fadeOut() },
    popTransitionSpec = { fadeIn() togetherWith fadeOut() },
    predictivePopTransitionSpec = predictivePopSpec(),
    entryProvider = { screen ->
      NavEntry(key = screen, contentKey = Screen.encode(screen)) {
        // Each entry paints an opaque surface so the screen underneath never bleeds through during
        // predictive back.
        Box(Modifier.fillMaxSize().screenBackground()) {
          content(screen)
        }
      }
    },
  )
}

/**
 * Like [ScreenStack], for subpages inside a screen (profile sections, Do Not Disturb display
 * settings, #67). Ancestors in [stack] keep their scroll position while a subpage is open, and
 * closed subpages drop their state so reopening them starts at the top.
 */
@Composable
fun SubpageStack(
  stack: List<String>,
  onBack: () -> Unit = {},
  fullScreen: Boolean = true,
  content: @Composable (String) -> Unit,
) {
  NavDisplay(
    backStack = stack,
    onBack = onBack,
    transitionSpec = { fadeIn() togetherWith fadeOut() },
    popTransitionSpec = { fadeIn() togetherWith fadeOut() },
    predictivePopTransitionSpec = predictivePopSpec(),
    entryProvider = { page ->
      NavEntry(key = page, contentKey = page) {
        val bg = if (fullScreen) {
          Modifier.fillMaxSize().screenBackground()
        } else {
          Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
        }
        Box(bg) {
          content(page)
        }
      }
    },
  )
}

/**
 * Material 3 predictive back transition: the leaving screen scales down and drifts away from the
 * swipe edge without fading out, cleanly revealing the previous screen underneath.
 */
private fun <T : Any> predictivePopSpec():
  AnimatedContentTransitionScope<Scene<T>>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform = { swipeEdge ->
  val fromLeft = swipeEdge == NavigationEvent.EDGE_LEFT
  val pivotX = if (fromLeft) 0.8f else 0.2f
  fadeIn(
    spring(
      dampingRatio = 1.0f,
      stiffness = 1600.0f,
    ),
  ) togetherWith (
    scaleOut(
      targetScale = 0.85f,
      transformOrigin = TransformOrigin(pivotX, 0.5f),
    ) + slideOutHorizontally { if (fromLeft) it / 12 else -it / 12 }
    )
}
