package io.github.teoang.haltnow.guard

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.DndRules
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.diagnostics.DiagnosticPanel
import io.github.teoang.haltnow.ui.profile.ProfileIcons
import java.util.concurrent.ConcurrentHashMap

/**
 * Do Not Disturb through one AutomaticZenRule per profile (#52): Android's Do Not Disturb
 * settings list each one under the profile's name, and tapping it opens the profile. The rule
 * carries the profile's display effects and whether all notifications are allowed (#64, #66);
 * when notifications are filtered, Android's defaults apply.
 */
object ZenRules {

  private const val AUTHORITY = "io.github.teoang.haltnow"

  /** Last state sent per rule, so Android is told only about changes. */
  private val sent = ConcurrentHashMap<String, Boolean>()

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

  // The Modes keep their real names while Diagnostic mode is on: Android would make new ones.
  @OptIn(UsersOwn::class)
  fun sync(context: Context, state: AppState, c: Conditions, gray: Boolean = false, inCall: Boolean = false) {
    val nm = context.getSystemService(NotificationManager::class.java)
    val ours = nm.automaticZenRules
    val wanted = DndRules.wanted(state, c, context.getString(R.string.quick_block_title), context.getString(R.string.dnd_grayscale), gray, inCall)
    for (id in DndRules.stale(ours.mapValues { profileOf(it.value) }, wanted)) {
      DiagnosticLog.log("modes") { "remove the rule of ${ours[id]?.let(::profileOf)?.let { DiagnosticText.profile(state, it) }}, not needed anymore" }
      nm.removeAutomaticZenRule(id)
      sent.remove(id)
    }
    val byProfile = ours.entries.associateBy { profileOf(it.value) }
    var asked = false
    for (w in wanted) {
      val existing = byProfile[w.profileId]
      val id = when {
        existing == null -> {
          DiagnosticLog.log("modes") { "${DiagnosticText.profile(state, w.profileId)}: first rule, ${w.settings}" }
          nm.addAutomaticZenRule(build(context, w))
        }
        DndRules.needsNewRule(read(existing.value), existing.value.isEnabled, w) -> {
          DiagnosticLog.log("modes") { "${DiagnosticText.profile(state, w.profileId)}: new rule, ${read(existing.value)} to ${w.settings}" }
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
      val grayscale = w.profileId == DndRules.GRAYSCALE_ID
      for (on in DndRules.toSend(w, sent[id], ruleOn)) {
        val summary = context.getString(
          when {
            grayscale && on -> R.string.grayscale_rule_on
            grayscale -> R.string.grayscale_rule_off
            dumbphone && on -> R.string.dumbphone_dnd_rule_on
            dumbphone -> R.string.dumbphone_dnd_rule_off
            on -> R.string.dnd_rule_on
            else -> R.string.dnd_rule_off
          },
        )
        asked = true
        DiagnosticLog.log("modes") {
          "${DiagnosticText.profile(state, w.profileId)}: ask ${if (on) "on" else "off"} (it is ${if (ruleOn) "on" else "off"}, last asked ${sent[id]})"
        }
        nm.setAutomaticZenRuleState(id, Condition(rule.conditionId, summary, if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
        sent[id] = on
      }
    }
    left = rules(nm)
    if (asked) (context.applicationContext as? HaltNowApp)?.diagnostics?.checkModesSoon()
  }

  /** For the Diagnostic log: every rule of HaltNow Android has, more than one for a profile too. */
  fun states(context: Context, state: AppState): String =
    each(context, state).joinToString { "${it.name} ${it.now}${it.asked} ${read(it.rule).filterValues { on -> on == 1 }.keys}" }

  /** The same for the panel on the screen, in a few words. */
  fun short(context: Context, state: AppState): String =
    each(context, state).joinToString { "${it.name} ${it.now}" + if (it.isWrong) " ${DiagnosticPanel.ALERT}${it.asked}" else "" }.ifEmpty { "none" }

  /** The Modes that aren't as HaltNow last asked: Android, the phone's maker or the user changed them. */
  fun notObeying(context: Context, state: AppState): List<String> =
    each(context, state).filter { it.isWrong }.map { "${it.name} is ${it.now}${it.asked}" }

  /** The profile of the rule with this [id]. */
  fun nameInLog(context: Context, state: AppState, id: String?): String =
    context.getSystemService(NotificationManager::class.java).automaticZenRules[id]?.let(::profileOf)?.let { DiagnosticText.profile(state, it) } ?: "a rule"

  private class Seen(val name: String, val rule: AutomaticZenRule, state: Int, sent: Boolean?) {
    val isWrong = sent != null && sent != (state == Condition.STATE_TRUE)
    val asked = if (sent == null) "" else " (asked ${if (sent) "ON" else "off"})"
    val now = when (state) {
      Condition.STATE_TRUE -> "ON"
      Condition.STATE_FALSE -> "off"
      else -> "state $state"
    } + if (rule.isEnabled) "" else " and turned off in Settings"
  }

  private fun each(context: Context, state: AppState): List<Seen> =
    rules(context.getSystemService(NotificationManager::class.java)).map { (id, r) ->
      Seen(profileOf(r.first)?.let { DiagnosticText.profile(state, it) } ?: "another rule", r.first, r.second, sent[id])
    }

  @OptIn(UsersOwn::class)
  private fun build(context: Context, w: DndRules.Wanted) =
    AutomaticZenRule.Builder(w.name, conditionId(w.profileId, System.currentTimeMillis()))
      .setType(AutomaticZenRule.TYPE_OTHER)
      .setConfigurationActivity(ComponentName(context, MainActivity::class.java))
      .setInterruptionFilter(
        if (on(w.settings, DndKey.ALLOW_ALL_NOTIFICATIONS)) NotificationManager.INTERRUPTION_FILTER_ALL
        else NotificationManager.INTERRUPTION_FILTER_PRIORITY,
      )
      .setTriggerDescription(
        context.getString(
          when (w.profileId) {
            DndRules.DUMBPHONE_ID -> R.string.dumbphone_dnd_rule_trigger
            DndRules.GRAYSCALE_ID -> R.string.grayscale_rule_trigger
            else -> R.string.dnd_rule_trigger
          },
        ),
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
