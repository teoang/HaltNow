package io.github.teoang.haltnow.guard

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import android.service.notification.ZenPolicy
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Conversations
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.DndRules
import io.github.teoang.haltnow.core.Senders

/**
 * Do Not Disturb through one AutomaticZenRule per profile (#52): Android's Do Not Disturb
 * settings list each one under the profile's name, and tapping it opens the profile. The rule
 * carries the profile's own Do Not Disturb settings (#64): who can interrupt and display effects.
 */
object ZenRules {

  private const val AUTHORITY = "io.github.teoang.haltnow"

  /** Last state sent per rule, so Android is told only about changes. */
  private val sent = HashMap<String, Boolean>()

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
    val wanted = DndRules.wanted(state, c)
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
          if (existing.value.name != w.name) nm.updateAutomaticZenRule(existing.key, existing.value.apply { name = w.name })
          existing.key
        }
      }
      val rule = nm.getAutomaticZenRule(id) ?: continue
      val dndOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
      for (on in DndRules.toSend(w, sent[id], dndOn)) {
        val summary = context.getString(if (on) R.string.dnd_rule_on else R.string.dnd_rule_off)
        nm.setAutomaticZenRuleState(id, Condition(rule.conditionId, summary, if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
        sent[id] = on
      }
    }
  }

  private fun build(context: Context, w: DndRules.Wanted) =
    AutomaticZenRule.Builder(w.name, conditionId(w.profileId, System.currentTimeMillis()))
      .setType(AutomaticZenRule.TYPE_OTHER)
      .setConfigurationActivity(ComponentName(context, MainActivity::class.java))
      .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
      .setTriggerDescription(context.getString(R.string.dnd_rule_trigger))
      .setIconResId(R.drawable.ic_stat_haltnow)
      .setZenPolicy(policy(w.settings))
      .setDeviceEffects(effects(w.settings))
      .build()

  private fun on(s: Map<DndKey, Int>, k: DndKey) = s.getValue(k) == 1

  private fun effects(s: Map<DndKey, Int>) = ZenDeviceEffects.Builder()
    .setShouldDisplayGrayscale(on(s, DndKey.GRAYSCALE))
    .setShouldSuppressAmbientDisplay(on(s, DndKey.KEEP_SCREEN_DARK))
    .setShouldDimWallpaper(on(s, DndKey.DIM_WALLPAPER))
    .setShouldUseNightMode(on(s, DndKey.DARK_THEME))
    .build()

  private fun policy(s: Map<DndKey, Int>) = ZenPolicy.Builder()
    .allowCalls(people(s.getValue(DndKey.CALLS)))
    .allowMessages(people(s.getValue(DndKey.MESSAGES)))
    .allowConversations(conversations(s.getValue(DndKey.CONVERSATIONS)))
    .allowRepeatCallers(on(s, DndKey.REPEAT_CALLERS))
    .allowAlarms(on(s, DndKey.ALARMS))
    .allowMedia(on(s, DndKey.MEDIA))
    .allowSystem(on(s, DndKey.TOUCH_SOUNDS))
    .allowReminders(on(s, DndKey.REMINDERS))
    .allowEvents(on(s, DndKey.EVENTS))
    .allowPriorityChannels(on(s, DndKey.PRIORITY_APPS))
    .showPeeking(!on(s, DndKey.HIDE_PEEK))
    .showStatusBarIcons(!on(s, DndKey.HIDE_STATUS_BAR))
    .showBadges(!on(s, DndKey.HIDE_BADGES))
    .showInNotificationList(!on(s, DndKey.HIDE_NOTIFICATION_LIST))
    .showInAmbientDisplay(!on(s, DndKey.HIDE_AMBIENT))
    .showFullScreenIntent(!on(s, DndKey.HIDE_FULL_SCREEN))
    .build()

  private fun people(v: Int) = when (v) {
    Senders.ANYONE -> ZenPolicy.PEOPLE_TYPE_ANYONE
    Senders.CONTACTS -> ZenPolicy.PEOPLE_TYPE_CONTACTS
    Senders.STARRED -> ZenPolicy.PEOPLE_TYPE_STARRED
    else -> ZenPolicy.PEOPLE_TYPE_NONE
  }

  private fun conversations(v: Int) = when (v) {
    Conversations.ALL -> ZenPolicy.CONVERSATION_SENDERS_ANYONE
    Conversations.PRIORITY -> ZenPolicy.CONVERSATION_SENDERS_IMPORTANT
    else -> ZenPolicy.CONVERSATION_SENDERS_NONE
  }

  /** What Android's rule does now, in the profile's terms, to compare with what it should do. */
  private fun read(rule: AutomaticZenRule): Map<DndKey, Int> {
    val e = rule.deviceEffects
    val p = rule.zenPolicy
    fun b(v: Boolean) = if (v) 1 else 0
    fun allowed(state: Int?) = b(state == ZenPolicy.STATE_ALLOW)
    fun hidden(state: Int?) = b(state != ZenPolicy.STATE_ALLOW)
    fun senders(category: Int?, type: Int?) = when {
      category != ZenPolicy.STATE_ALLOW -> Senders.NOBODY
      type == ZenPolicy.PEOPLE_TYPE_ANYONE -> Senders.ANYONE
      type == ZenPolicy.PEOPLE_TYPE_CONTACTS -> Senders.CONTACTS
      type == ZenPolicy.PEOPLE_TYPE_STARRED -> Senders.STARRED
      else -> Senders.NOBODY
    }
    return mapOf(
      DndKey.GRAYSCALE to b(e?.shouldDisplayGrayscale() == true),
      DndKey.KEEP_SCREEN_DARK to b(e?.shouldSuppressAmbientDisplay() == true),
      DndKey.DIM_WALLPAPER to b(e?.shouldDimWallpaper() == true),
      DndKey.DARK_THEME to b(e?.shouldUseNightMode() == true),
      DndKey.HIDE_PEEK to hidden(p?.visualEffectPeek),
      DndKey.HIDE_STATUS_BAR to hidden(p?.visualEffectStatusBar),
      DndKey.HIDE_BADGES to hidden(p?.visualEffectBadge),
      DndKey.HIDE_NOTIFICATION_LIST to hidden(p?.visualEffectNotificationList),
      DndKey.HIDE_AMBIENT to hidden(p?.visualEffectAmbient),
      DndKey.HIDE_FULL_SCREEN to hidden(p?.visualEffectFullScreenIntent),
      DndKey.CONVERSATIONS to when {
        p?.priorityCategoryConversations != ZenPolicy.STATE_ALLOW -> Conversations.NONE
        p.priorityConversationSenders == ZenPolicy.CONVERSATION_SENDERS_ANYONE -> Conversations.ALL
        p.priorityConversationSenders == ZenPolicy.CONVERSATION_SENDERS_IMPORTANT -> Conversations.PRIORITY
        else -> Conversations.NONE
      },
      DndKey.CALLS to senders(p?.priorityCategoryCalls, p?.priorityCallSenders),
      DndKey.REPEAT_CALLERS to allowed(p?.priorityCategoryRepeatCallers),
      DndKey.MESSAGES to senders(p?.priorityCategoryMessages, p?.priorityMessageSenders),
      DndKey.PRIORITY_APPS to allowed(p?.priorityChannelsAllowed),
      DndKey.ALARMS to allowed(p?.priorityCategoryAlarms),
      DndKey.MEDIA to allowed(p?.priorityCategoryMedia),
      DndKey.TOUCH_SOUNDS to allowed(p?.priorityCategorySystem),
      DndKey.REMINDERS to allowed(p?.priorityCategoryReminders),
      DndKey.EVENTS to allowed(p?.priorityCategoryEvents),
    )
  }
}
