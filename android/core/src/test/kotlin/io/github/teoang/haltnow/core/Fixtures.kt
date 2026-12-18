package io.github.teoang.haltnow.core

import java.time.LocalDateTime
import java.time.ZoneId

val ROME: ZoneId = ZoneId.of("Europe/Rome")

/** Epoch millis for a local time in Rome. */
fun at(iso: String): Long = LocalDateTime.parse(iso).atZone(ROME).toInstant().toEpochMilli()

fun cond(iso: String, usage: UsageLedger = UsageLedger(), places: Map<String, PlaceStatus> = emptyMap()) =
  Conditions(at(iso), ROME, usage, places)

fun strict(vararg profiles: Profile, delaySeconds: Long = 3600) = AppState(
  settings = Settings(delaySeconds = delaySeconds, onboardingDone = true),
  profiles = profiles.toList(),
)

fun work(enabled: Boolean = true) = Profile(
  id = "work",
  name = "Work",
  enabled = enabled,
  appRules = blocked("com.instagram.android", "com.google.android.youtube"),
  days = (1..5).toSet(),
  windows = listOf(TimeWindow(9 * 60, 18 * 60)),
)

fun night(enabled: Boolean = true) = Profile(
  id = "night",
  name = "Night",
  enabled = enabled,
  otherApps = AppAccess.BLOCKED,
  appRules = mapOf("com.google.android.apps.maps" to AppRule.ALLOWED),
  days = (1..7).toSet(),
  windows = listOf(TimeWindow(23 * 60, 7 * 60)),
)

fun blocked(vararg pkgs: String): Map<String, AppRule> = pkgs.associateWith { AppRule.BLOCKED }

private var ids = 0
fun newId(): () -> String = { "id${ids++}" }
