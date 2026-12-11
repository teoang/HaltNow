package io.github.teoang.haltnow.guard

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.service.notification.Condition
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.DndRules

/**
 * Do Not Disturb through one AutomaticZenRule per profile (#52): Android's Do Not Disturb
 * settings list each one under the profile's name, and tapping it opens the profile. Priority
 * only, with the user's own Do Not Disturb exceptions, as before.
 */
object ZenRules {

  private const val AUTHORITY = "io.github.teoang.haltnow"

  /** Last state sent per rule, so Android is told only about changes. */
  private val sent = HashMap<String, Boolean>()

  private fun conditionId(profileId: String): Uri =
    Uri.Builder().scheme(Condition.SCHEME).authority(AUTHORITY).appendPath("profile").appendPath(profileId).build()

  /** The profile a HaltNow rule is for, or null if it isn't one of HaltNow's. */
  fun profileOf(rule: AutomaticZenRule): String? =
    rule.conditionId?.takeIf { it.authority == AUTHORITY }?.lastPathSegment

  /** Whether HaltNow can manage its rules (notification access grants it). */
  fun available(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

  fun sync(context: Context, state: AppState, c: Conditions) {
    val nm = context.getSystemService(NotificationManager::class.java)
    val ours = nm.automaticZenRules
    val wanted = DndRules.wanted(state, c)
    for (id in DndRules.stale(ours.mapValues { profileOf(it.value) }, wanted)) {
      nm.removeAutomaticZenRule(id)
      sent.remove(id)
    }
    val byProfile = ours.entries.associateBy { profileOf(it.value) }
    for (w in wanted) {
      val existing = byProfile[w.profileId]
      val id = if (existing == null) {
        nm.addAutomaticZenRule(build(context, w.profileId, w.name))
      } else {
        if (existing.value.name != w.name) nm.updateAutomaticZenRule(existing.key, existing.value.apply { name = w.name })
        existing.key
      }
      val dndOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
      for (on in DndRules.toSend(w, sent[id], dndOn)) {
        val summary = context.getString(if (on) R.string.dnd_rule_on else R.string.dnd_rule_off)
        nm.setAutomaticZenRuleState(id, Condition(conditionId(w.profileId), summary, if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
        sent[id] = on
      }
    }
  }

  private fun build(context: Context, profileId: String, name: String) =
    AutomaticZenRule.Builder(name, conditionId(profileId))
      .setType(AutomaticZenRule.TYPE_OTHER)
      .setConfigurationActivity(ComponentName(context, MainActivity::class.java))
      .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
      .setTriggerDescription(context.getString(R.string.dnd_rule_trigger))
      .setIconResId(R.drawable.ic_stat_haltnow)
      .build()
}
