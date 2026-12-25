package io.github.teoang.haltnow.ui.components

import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.window.DialogProperties

/** The type of the windows that sheets and dialogs open in: the block screen, not an activity, has its own. */
val LocalWindowType = staticCompositionLocalOf { WindowManager.LayoutParams.TYPE_APPLICATION }

/** The properties for a dialog that can also open on the block screen. */
@Composable
fun dialogProperties(
  usePlatformDefaultWidth: Boolean = true,
  decorFitsSystemWindows: Boolean = true,
  scrimAlpha: Float = Float.NaN,
) = DialogProperties(
  usePlatformDefaultWidth = usePlatformDefaultWidth,
  decorFitsSystemWindows = decorFitsSystemWindows,
  windowType = LocalWindowType.current,
  scrimAlpha = scrimAlpha,
)
