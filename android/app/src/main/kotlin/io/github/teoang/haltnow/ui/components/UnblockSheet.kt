package io.github.teoang.haltnow.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.core.UsageFromEvents
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Unblocks one [UnblockTarget], over the block screen: the sheet that pauses a profile. */
@Composable
fun UnblockSheet(
  state: AppState,
  target: String,
  clock: () -> Long,
  appLabel: (String) -> String,
  onDismiss: () -> Unit,
  onUnblock: (Pause) -> Unit,
) {
  val now by produceState(clock()) {
    while (true) {
      delay(1_000L)
      value = clock()
    }
  }
  val lengths = profileLengths(now) { UsageFromEvents.nextDayStart(state, it, ZoneId.systemDefault()) }
  PauseSheet(
    title = stringResource(R.string.unblock_title, ChangeText.unblockName(LocalContext.current, target, appLabel)),
    body = stringResource(R.string.unblock_body),
    lead = {
      val app = UnblockTarget.appOf(target)
      if (app != null) AppIcon(app, 44.dp) else LeadIcon(Icons.Rounded.LockOpen)
    },
    lengths = lengths,
    defaultLength = lengths.lastIndex,
    now = now,
    onDismiss = onDismiss,
    onSave = onUnblock,
    confirm = stringResource(R.string.unblock),
  )
}
