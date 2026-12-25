package io.github.teoang.haltnow.guard

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.util.Log
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.components.Format

/**
 * Dynamic app-icon shortcuts for Dumbphone mode (#51), kept in sync with the 4 durations shown on
 * Home so long-pressing the launcher icon always offers the same durations.
 */
object DumbphoneShortcuts {

  fun sync(context: Context, durations: List<Int>) {
    val sm = context.getSystemService(ShortcutManager::class.java) ?: return
    val shortcuts = durations.mapIndexed { index, minutes ->
      val label = context.getString(R.string.shortcut_dumbphone, Format.duration(context, minutes * 60_000L))
      val intent = Intent(Intent.ACTION_VIEW, null, context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_DUMBPHONE_MINUTES, minutes)
      ShortcutInfo.Builder(context, "dumbphone_$minutes")
        .setShortLabel(label)
        .setLongLabel(label)
        .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher_round))
        .setRank(index)
        .setIntent(intent)
        .build()
    }
    runCatching { sm.dynamicShortcuts = shortcuts }
      .onFailure { Log.w("HaltNow", "Failed to update Dumbphone shortcuts", it) }
  }
}
