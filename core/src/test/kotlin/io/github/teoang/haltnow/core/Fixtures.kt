package io.github.teoang.haltnow.core

import java.time.LocalDateTime
import java.time.ZoneId

val ROME: ZoneId = ZoneId.of("Europe/Rome")

/** Epoch millis for a local time in Rome. */
fun at(iso: String): Long = LocalDateTime.parse(iso).atZone(ROME).toInstant().toEpochMilli()

fun cond(iso: String, usage: UsageLedger = UsageLedger(), places: Map<String, PlaceStatus> = emptyMap()) =
  Conditions(at(iso), ROME, usage, places)

fun strict(vararg profiles: Profile, delaySeconds: Long = 3600) = AppState(
  settings = Settings(delaySeconds = delaySeconds, strictMode = true, onboardingDone = true),
  profiles = profiles.toList(),
)

fun work(enabled: Boolean = true) = Profile(
  id = "work",
  name = "Work",
  enabled = enabled,
  apps = setOf("com.instagram.android", "com.google.android.youtube"),
  days = (1..5).toSet(),
  startMinute = 9 * 60,
  endMinute = 18 * 60,
)

fun night(enabled: Boolean = true) = Profile(
  id = "night",
  name = "Night",
  enabled = enabled,
  appMode = BlockMode.ALL_EXCEPT,
  apps = setOf("com.google.android.apps.maps"),
  days = (1..7).toSet(),
  startMinute = 23 * 60,
  endMinute = 7 * 60,
)

private var ids = 0
fun newId(): () -> String = { "id${ids++}" }
