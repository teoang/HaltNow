package io.github.teoang.haltnow.guard

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.DndRules
import io.github.teoang.haltnow.ui.profile.ProfileIcons

/**
 * Do Not Disturb through one AutomaticZenRule per profile (#52): Android's Do Not Disturb
 * settings list each one under the profile's name, and tapping it opens the profile. The rule
 * carries the profile's display effects and whether all notifications are allowed (#64, #66);
 * when notifications are filtered, Android's defaults apply.
 */
object ZenRules {

  private const val AUTHORITY = "io.github.teoang.haltnow"

  /** Last state sent per rule, so Android is told only about changes. */
  private val sent = HashMap<String, Boolean>()

  /** The rules as the last [sync] left them, to tell its own changes from the user's. */
  private var left: Map<String, Pair<AutomaticZenRule, Int>>? = null

  private fun rules(nm: NotificationManager) = nm.automaticZenRules.mapValues { (id, rule) -> rule to nm.getAutomaticZenRuleState(id) }

  fun changedByOthers(context: Context): Boolean =
    rules(context.getSystemService(NotificationManager::class.java)) != left

  /**
   * condition://…/profile/<id>/<version>. A new version makes a new rule for Android, without
   * the changes made by hand to the old one (#64).
   */
  private fun conditionId(profileId: String, version: Long): Uri =
    Uri.Builder().scheme(Condition.SCHEME).authority(AUTHORITY)
      .appendPath("profile").appendPath(profileId).appendPath(version.toString()).build()

  /** The profile a HaltNow rule is for, or null if it isn't one of HaltNow's. */
  fun profileOf(rule: AutomaticZenRule): String? {
    val id = rule.conditionId?.takeIf { it.authority == AUTHORITY } ?: return null
    return id.pathSegments.takeIf { it.firstOrNull() == "profile" }?.getOrNull(1)
  }

  /** Whether HaltNow can manage its rules (notification access grants it). */
  fun available(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

  fun sync(context: Context, state: AppState, c: Conditions) {
    val nm = context.getSystemService(NotificationManager::class.java)
    val ours = nm.automaticZenRules
    val wanted = DndRules.wanted(state, c, context.getString(R.string.quick_block_title))
    for (id in DndRules.stale(ours.mapValues { profileOf(it.value) }, wanted)) {
      nm.removeAutomaticZenRule(id)
      sent.remove(id)
    }
    val byProfile = ours.entries.associateBy { profileOf(it.value) }
    for (w in wanted) {
      val existing = byProfile[w.profileId]
      val id = when {
        existing == null -> nm.addAutomaticZenRule(build(context, w))
        DndRules.needsNewRule(read(existing.value), w) -> {
          nm.removeAutomaticZenRule(existing.key)
          sent.remove(existing.key)
          nm.addAutomaticZenRule(build(context, w))
        }
        else -> {
          val icon = iconRes(w)
          if (existing.value.name != w.name || existing.value.iconResId != icon) {
            nm.updateAutomaticZenRule(existing.key, AutomaticZenRule.Builder(existing.value).setName(w.name).setIconResId(icon).build())
          }
          existing.key
        }
      }
      val rule = nm.getAutomaticZenRule(id) ?: continue
      val ruleOn = nm.getAutomaticZenRuleState(id) == Condition.STATE_TRUE
      val dumbphone = w.profileId == DndRules.DUMBPHONE_ID
      for (on in DndRules.toSend(w, sent[id], ruleOn)) {
        val summary = context.getString(
          when {
            dumbphone && on -> R.string.dumbphone_dnd_rule_on
            dumbphone -> R.string.dumbphone_dnd_rule_off
            on -> R.string.dnd_rule_on
            else -> R.string.dnd_rule_off
          },
        )
        nm.setAutomaticZenRuleState(id, Condition(rule.conditionId, summary, if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
        sent[id] = on
      }
    }
    left = rules(nm)
  }

  private fun build(context: Context, w: DndRules.Wanted) =
    AutomaticZenRule.Builder(w.name, conditionId(w.profileId, System.currentTimeMillis()))
      .setType(AutomaticZenRule.TYPE_OTHER)
      .setConfigurationActivity(ComponentName(context, MainActivity::class.java))
      .setInterruptionFilter(
        if (on(w.settings, DndKey.ALLOW_ALL_NOTIFICATIONS)) NotificationManager.INTERRUPTION_FILTER_ALL
        else NotificationManager.INTERRUPTION_FILTER_PRIORITY,
      )
      .setTriggerDescription(
        context.getString(if (w.profileId == DndRules.DUMBPHONE_ID) R.string.dumbphone_dnd_rule_trigger else R.string.dnd_rule_trigger),
      )
      .setIconResId(iconRes(w))
      .setDeviceEffects(effects(w.settings))
      .build()

  private fun iconRes(w: DndRules.Wanted): Int =
    if (w.profileId == DndRules.DUMBPHONE_ID) R.drawable.ic_mode_dumbphone else ProfileIcons.modeIconRes(w.icon)

  private fun on(s: Map<DndKey, Int>, k: DndKey) = s.getValue(k) == 1

  private fun effects(s: Map<DndKey, Int>) = ZenDeviceEffects.Builder()
    .setShouldDisplayGrayscale(on(s, DndKey.GRAYSCALE))
    .setShouldSuppressAmbientDisplay(on(s, DndKey.KEEP_SCREEN_DARK))
    .setShouldDimWallpaper(on(s, DndKey.DIM_WALLPAPER))
    .setShouldUseNightMode(on(s, DndKey.DARK_THEME))
    .build()

  /** What Android's rule does now, in the profile's terms, to compare with what it should do. */
  private fun read(rule: AutomaticZenRule): Map<DndKey, Int> {
    val e = rule.deviceEffects
    fun b(v: Boolean) = if (v) 1 else 0
    return mapOf(
      DndKey.ALLOW_ALL_NOTIFICATIONS to b(rule.interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL),
      DndKey.GRAYSCALE to b(e?.shouldDisplayGrayscale() == true),
      DndKey.KEEP_SCREEN_DARK to b(e?.shouldSuppressAmbientDisplay() == true),
      DndKey.DIM_WALLPAPER to b(e?.shouldDimWallpaper() == true),
      DndKey.DARK_THEME to b(e?.shouldUseNightMode() == true),
    )
  }
}
