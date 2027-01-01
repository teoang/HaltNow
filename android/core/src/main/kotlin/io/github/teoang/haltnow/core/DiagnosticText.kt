package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.SectionTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The words of the Diagnostic log. Everything in it that comes from the user's rules goes through
 * here, because the log can be shared: it may name apps, never websites, places or profiles, whose
 * names are the user's own. Those are only numbers ("profile 1", "place 2").
 */
object DiagnosticText {

  private val TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

  fun time(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String = TIME.format(Instant.ofEpochMilli(ms).atZone(zone))

  /** By its number in [Aliases], like on the screen. */
  fun profile(state: AppState, id: String?): String = when (id) {
    null -> "no profile"
    DndRules.DUMBPHONE_ID -> "Dumbphone mode"
    DndRules.GRAYSCALE_ID -> "Grayscale"
    else -> "profile ${Aliases.profile(id)}" + if (state.profile(id) == null) " (deleted)" else ""
  }

  /** [key]: see [PlaceStates.key]. */
  fun place(key: String): String = "place ${Aliases.placeAt(key)}"

  /**
   * One location: how good it is, how far the phone went since [before], and for each place how far
   * it is and what [PlaceCheck] makes of it. Only distances: with coordinates, also moved all by the
   * same amount, the shape of a walk would still fit only one place on the map. [inside]: what
   * HaltNow believed until now, by [PlaceStates.key].
   */
  fun location(state: AppState, r: Reading, before: Reading?, now: Long, inside: (String) -> Boolean?): String {
    val how = listOfNotNull(
      if (r.accuracyMeters.isInfinite()) "precision not known" else "within ${r.accuracyMeters.toInt()} m",
      "${(now - r.time) / 1_000} s old",
      before?.let { "${Geo.distanceMeters(it.latitude, it.longitude, r.latitude, r.longitude).toInt()} m from the one ${(r.time - it.time) / 1_000} s before" },
    )
    val places = state.profiles.flatMap { it.places }.associateBy(PlaceStates::key).map { (key, p) ->
      val known = inside(key)
      val now = PlaceCheck.check(p, PlaceKnowledge(known), r)
      "${place(key)} is ${PlaceCheck.distance(p, r).toInt()} m away, radius ${p.radiusMeters} m: ${side(known)}, " +
        if (now.proven) "this says ${side(now.inside)}" else "this isn't precise enough to tell"
    }
    return (listOf(how.joinToString(", ")) + places).joinToString("; ")
  }

  fun side(inside: Boolean?) = when (inside) {
    true -> "inside"
    false -> "outside"
    null -> "unknown"
  }

  /** A website or link of the rules, never one that was only visited. */
  fun site(state: AppState, entry: String): String =
    if (state.profiles.any { entry in it.sites } || state.unblocked.keys.any { UnblockTarget.siteOf(it) == entry }) "website ${Aliases.site(entry)}"
    else "a website not in the rules"

  fun reason(state: AppState, r: BlockReason): String = buildList {
    add(r.kind.name)
    add(if (r.kind == BlockReason.Kind.QUICK_BLOCK) "Dumbphone mode" else profile(state, r.profileId))
    r.limit?.let { add("limit ${it.kind.name} ${it.amount}") }
    r.section?.let { add(it) }
    r.target?.let(UnblockTarget::siteOf)?.let { add(site(state, it)) }
    r.until?.let { add("until ${time(it)}") }
  }.joinToString(", ")

  /** What was submitted, not its values: only the kind of change and the profile. */
  fun change(state: AppState, c: Change): String =
    listOfNotNull(kind(c), c.profileId?.let { profile(state, it) }).joinToString(", ")

  private fun kind(c: Change): String =
    StateCodec.json.encodeToJsonElement(Change.serializer(), c).jsonObject["type"]?.jsonPrimitive?.content ?: "change"

  private fun target(state: AppState, target: String): String =
    UnblockTarget.appOf(target) ?: UnblockTarget.sectionOf(target) ?: UnblockTarget.siteOf(target)?.let { site(state, it) } ?: "something"

  /** What started or stopped between [old] and [new], one line each. */
  fun blocking(old: BlockingNow?, new: BlockingNow): List<String> = buildList {
    val before = old?.active.orEmpty()
    for (id in new.active - before) add("${profile(new.state, id)} starts blocking")
    for (id in before - new.active) add("${profile(new.state, id)} stops blocking")
    for ((id, spent) in new.spent) for (s in spent - old?.spent?.get(id).orEmpty()) {
      add("${profile(new.state, id)} limit reached: ${s.replace(id, "break")}")
    }
    if (new.emergency != (old?.emergency ?: false)) add("Emergency mode ${onOff(new.emergency)}")
    if (new.quickBlock != (old?.quickBlock ?: false)) add("Dumbphone mode ${onOff(new.quickBlock)}")
    for (t in new.unblocked - old?.unblocked.orEmpty()) add("unblocked: ${target(new.state, t)}")
    for (t in old?.unblocked.orEmpty() - new.unblocked) add("no longer unblocked: ${target(new.state, t)}")
  }

  /** Why [pkg] opens: what would block it, and why it doesn't now. */
  fun allowed(state: AppState, pkg: String, c: Conditions): String {
    val why = buildList {
      if (state.inEmergency(c.now)) add("Emergency mode")
      if (state.isUnblocked(UnblockTarget.app(pkg), c.now)) add("unblocked for now")
      for (p in state.profiles) {
        val rule = p.appRules[pkg] ?: p.categoryFor(pkg)?.let { p.categoryRules[it]?.rule } ?: p.otherRule
        if (rule.access == AppRule.Access.ALLOWED && p.screenTimeMinutes == null) continue
        val now = when (BlockEngine.status(p, state, c)) {
          BlockEngine.Status.OFF -> "off"
          BlockEngine.Status.ON_OUTSIDE_AREA -> "not in its places"
          BlockEngine.Status.ON_OUTSIDE_SCHEDULE -> if (state.isPaused(p, c.now)) "paused" else "not in its hours"
          BlockEngine.Status.BLOCKING -> {
            val used = c.usage.usage(p.id, Schedule.dayKey(c.time, state.settings.dayStartMinute).toString())
            "blocking, used ${(used.msByApp[pkg] ?: 0) / MINUTE_MS} min and ${used.opensByApp[pkg] ?: 0} opens, ${used.totalMs / MINUTE_MS} min in all"
          }
        }
        add("${profile(state, p.id)} ${rule(rule)} $now")
      }
    }
    return "allowed, " + why.joinToString("; ").ifEmpty { "no rule for it" }
  }

  /**
   * The name a card has in Recents. It can go on with the title of what is open, like a web page's:
   * only the names of apps are kept.
   */
  fun cardName(name: String, labels: Collection<String>): String {
    val label = labels.filter { name == it || name.startsWith("$it ") }.maxByOrNull { it.length } ?: return "(not an app's name)"
    val rest = name.removePrefix(label).trim()
    return when {
      rest.isEmpty() -> "\"$label\""
      rest in labels || rest in label -> "\"$label\" + \"$rest\""
      else -> "\"$label\" + more"
    }
  }

  /** The rules as they are now. */
  fun rules(state: AppState, now: Long): List<String> = buildList {
    val s = state.settings
    add(
      "delay ${s.delaySeconds} s, Strict mode ${onOff(s.preventBypasses)}, Emergency mode ${onOff(s.emergencyModeEnabled)} " +
        "${s.emergencyDurationSeconds} s / ${s.emergencyCooldownHours} h, clear Recents ${onOff(s.clearFromRecents)}, " +
        "own location ${onOff(s.lessPreciseLocation)}, day starts ${clock(s.dayStartMinute)}, theme ${s.theme}",
    )
    add(
      "screen time leaves out ${s.excludedFromScreenTime.sorted()}, time left pill always for ${s.persistentPill}, time used pill ${onOff(s.usedPill)}, updates wait ${onOff(s.updatesWaitForDelay)}, " +
        "Dumbphone mode starts at once ${onOff(s.skipDumbphoneCountdown)}, Help improve ${onOff(s.analytics)}, set up ${s.onboardingDone}, mascot ${s.mascot}",
    )
    s.vacation?.takeIf { it.isSet(now) }?.let { add("Vacation mode ${period(it)}") }
    state.emergency?.let { add("last Emergency mode ${time(it.startedAt)} - ${time(it.endsAt)}, next from ${time(it.cooldownEndsAt)}") }
    state.activeQuickBlock(now)?.let { add("Dumbphone mode until ${time(it.endsAt)}, allows ${it.allowed.sorted()}") }
    val d = s.dumbphone
    add("Dumbphone mode options ${options(DUMBPHONE_OPTIONS.filter(d::get), d.allDnd())}, lasts ${d.durations} min, allows ${d.allowedApps?.sorted() ?: "calls, messages and maps"}")
    for (p in state.profiles) addAll(profileLines(state, p, now))
    for (p in state.profiles.flatMap { it.places }.distinctBy { it.identity() }) add("place ${Aliases.place(p)}: radius ${p.radiusMeters} m")
    for (c in state.pending) add("waiting: ${change(state, c.change)}, applies ${time(c.appliesAt)}")
    for ((t, p) in state.unblocked) if (p.isSet(now)) add("unblocked: ${target(state, t)} ${period(p)}")
  }

  /** What limits count today, for the apps with a rule of their own. */
  fun usage(state: AppState, c: Conditions): List<String> = state.profiles.mapNotNull { p ->
    val used = c.usage.usage(p.id, Schedule.dayKey(c.time, state.settings.dayStartMinute).toString())
    val apps = used.msByApp.filterKeys { it in p.appRules }.entries.sortedBy { it.key }
    if (used.totalMs == 0L) null
    else "${profile(state, p.id)} counted today: ${used.totalMs / MINUTE_MS} min in all" + apps.joinToString("") { ", ${it.key} ${it.value / MINUTE_MS} min ${used.opensByApp[it.key] ?: 0} opens" }
  }

  private fun profileLines(state: AppState, p: Profile, now: Long): List<String> = buildList {
    val name = profile(state, p.id)
    val on = listOfNotNull(
      onOff(p.enabled),
      if (p.alwaysOn) "always" else "days ${p.days.sorted()} ${p.windows.joinToString { "${clock(it.startMinute)}-${clock(it.endMinute)}" }}",
      if (p.places.isEmpty()) null else "${p.placeMode} ${p.places.map { "place ${Aliases.place(it)}" }}",
      p.pause?.takeIf { it.isSet(now) }?.let { "paused ${period(it)}" },
    )
    add("$name: ${on.joinToString(", ")}")
    add("$name options: ${options(ProfileOption.entries.filter(p.options::get), p.options.allDnd())}")
    add(
      "$name apps: others ${p.otherApps}, screen time ${p.screenTimeMinutes ?: "no limit"}, " +
        (p.appRules.entries.sortedBy { it.key }.map { "${it.key} ${rule(it.value)}" } +
          p.categoryRules.entries.map { "category ${it.key} ${rule(it.value.rule)}" }).joinToString(", "),
    )
    if (p.openInstead.isNotEmpty() || p.reason != null || p.checkInMinutes != null) {
      add("$name nudges: open instead ${p.openInstead}, own reason ${onOff(p.reason != null)}, check in ${p.checkInMinutes?.let { "after $it min" } ?: "off"}")
    }
    if (p.sections.isNotEmpty()) add("$name sections: ${p.sections.entries.joinToString { "${it.key} except ${it.value.exceptions}" }}")
    if (p.customSections.isNotEmpty()) add("$name own sections: ${p.customSections.joinToString(transform = ::customSection)}")
    if (p.sites.isNotEmpty() || p.siteMode != BlockMode.ONLY_THESE) add("$name websites: ${p.siteMode} ${p.sites.map { site(state, it) + if ('/' in it) " (a link)" else "" }}")
  }

  /** The app and the way it is found, never the words: they come from the screen, or from the user. */
  fun customSection(s: CustomSection): String {
    val how = when (val t = s.target) {
      is SectionTarget.OneView -> "one view by " + listOfNotNull(t.mark.id?.let { "id" }, t.mark.label?.let { "label" }, t.mark.path?.let { "path of ${it.size}" }).joinToString("+")
      is SectionTarget.Page -> "page by ${t.signs.map { it.kind }}"
      is SectionTarget.Words -> "${t.words.size} words, whole page ${onOff(t.wholePage)}"
    }
    return "${s.packageName} $how" + if (s.isTest) " (test)" else ""
  }

  private fun rule(r: AppRule): String = when (r.access) {
    AppRule.Access.LIMITED -> "LIMITED(" + listOfNotNull(
      r.minutes?.let { "$it min" },
      r.opens?.let { "$it opens" },
      r.pauseSeconds?.let { "pause $it s" + if (r.longerPause) " longer each open" else "" },
      r.breakMinutes?.let { "break $it min after ${r.fixedStayMinutes ?: "asked"} min" },
      "grayscale".takeIf { r.grayscale },
      "playback counts".takeIf { LimitOption.COUNT_PLAYBACK.isOn(r) },
    ).joinToString() + ")"
    else -> r.access.name
  }

  private fun options(on: List<ProfileOption>, dnd: Map<DndKey, Int>): String {
    val mode = if (ProfileOption.DO_NOT_DISTURB in on) " ${dnd.filterValues { it == 1 }.keys}" else ""
    return "$on$mode"
  }

  private fun period(p: Pause) = "${time(p.startsAt)} - ${time(p.endsAt)}"

  private fun onOff(on: Boolean) = if (on) "on" else "off"

  private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)
}
