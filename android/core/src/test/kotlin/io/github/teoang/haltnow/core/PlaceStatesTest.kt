package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** #56: place status from geofence reports and on-demand fixes. */
class PlaceStatesTest {

  private val duomo = Place("Duomo", 45.46420, 9.18998, radiusMeters = 200)
  private val east = Place("East", 45.46420, 9.19380, radiusMeters = 50)
  private val near = Fix(45.46425, 9.19100, time = 0)

  private fun state(vararg p: Profile) = AppState(profiles = p.toList())

  @Test fun `only the places of profiles that are on and in their schedule are watched`() {
    val on = work().copy(enabled = true, windows = listOf(TimeWindow(10 * 60, 13 * 60)), places = listOf(duomo))
    val off = work().copy(id = "off", enabled = false, alwaysOn = true, places = listOf(east))
    val s = state(on, off)
    // Monday inside 10:00-13:00.
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(s, at("2026-03-02T10:00"), ROME).keys)
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(s, at("2026-03-02T12:59"), ROME).keys)
    // Outside 10:00-13:00 (before start, at end, later, or on a weekend): no location needed.
    assertEquals(emptySet<String>(), PlaceStates.wanted(s, at("2026-03-02T09:59"), ROME).keys)
    assertEquals(emptySet<String>(), PlaceStates.wanted(s, at("2026-03-02T13:00"), ROME).keys)
    assertEquals(emptySet<String>(), PlaceStates.wanted(s, at("2026-03-02T14:00"), ROME).keys)
    assertEquals(emptySet<String>(), PlaceStates.wanted(s, at("2026-03-07T11:00"), ROME).keys)
  }

  @Test fun `always-on profiles watch their places at any time except during vacation`() {
    val p = work().copy(enabled = true, alwaysOn = true, places = listOf(duomo))
    val base = state(p)
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(base, at("2026-03-07T03:00"), ROME).keys)

    val vacation = base.copy(
      settings = Settings(vacation = Vacation(at("2026-03-02T10:00"), at("2026-03-05T10:00"))),
    )
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(vacation, at("2026-03-02T09:59"), ROME).keys)
    assertEquals(emptySet<String>(), PlaceStates.wanted(vacation, at("2026-03-02T12:00"), ROME).keys)
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(vacation, at("2026-03-05T10:00"), ROME).keys)
  }

  @Test fun `short emergency mode keeps watching places so geofences do not cold-restart`() {
    val p = work().copy(enabled = true, alwaysOn = true, places = listOf(duomo))
    val start = at("2026-03-02T11:00")
    val s = state(p).copy(emergency = EmergencySession(start, start + 30_000L, start + 12 * HOUR_MS))
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(s, start + 10_000L, ROME).keys)
  }

  @Test fun `empty profiles without rules or options do not watch places`() {
    val empty = Profile(id = "empty", name = "Empty", enabled = true, alwaysOn = true, places = listOf(duomo))
    val now = at("2026-03-02T11:00")
    assertEquals(emptySet<String>(), PlaceStates.wanted(state(empty), now, ROME).keys)
    // Only blockNewApps on with no caught apps yet doesn't block anything yet.
    val newAppsOnly = empty.copy(options = ProfileOptions(blockNewApps = true))
    assertEquals(emptySet<String>(), PlaceStates.wanted(state(newAppsOnly), now, ROME).keys)
    // Once a new app is caught, or any rule/option is added, places are watched.
    val caught = newAppsOnly.copy(appRules = blocked("com.example.game"))
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(state(caught), now, ROME).keys)
    val withShorts = empty.copy(options = ProfileOptions(blockShorts = true))
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(state(withShorts), now, ROME).keys)
    val allowlistApps = empty.copy(otherApps = AppAccess.BLOCKED)
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(state(allowlistApps), now, ROME).keys)
    val withDnd = empty.copy(options = ProfileOptions(doNotDisturb = true))
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(state(withDnd), now, ROME).keys)
  }

  @Test fun `screen-off polling only watches profiles with screen-off effects`() {
    val appsOnly = work().copy(enabled = true, alwaysOn = true, places = listOf(duomo))
    val dndProfile = Profile(
      id = "dnd",
      name = "DND",
      enabled = true,
      alwaysOn = true,
      places = listOf(east),
      options = ProfileOptions(doNotDisturb = true),
    )
    val now = at("2026-03-02T11:00")
    // With screen on, both are watched.
    assertEquals(
      setOf(PlaceStates.key(duomo), PlaceStates.key(east)),
      PlaceStates.wanted(state(appsOnly, dndProfile), now, ROME, screenOn = true, onlyScreenOffEffects = true).keys,
    )
    // With screen off (polling mode), only the DND profile needs location updates.
    assertEquals(
      setOf(PlaceStates.key(east)),
      PlaceStates.wanted(state(appsOnly, dndProfile), now, ROME, screenOn = false, onlyScreenOffEffects = true).keys,
    )
    assertEquals(
      emptySet<String>(),
      PlaceStates.wanted(state(appsOnly), now, ROME, screenOn = false, onlyScreenOffEffects = true).keys,
    )
    // Geofence mode (onlyScreenOffEffects = false) keeps watching with screen off.
    assertEquals(
      setOf(PlaceStates.key(duomo)),
      PlaceStates.wanted(state(appsOnly), now, ROME, screenOn = false, onlyScreenOffEffects = false).keys,
    )
  }

  @Test fun `a fix tells inside or outside for every place`() {
    assertEquals(
      mapOf(PlaceStates.key(duomo) to true, PlaceStates.key(east) to false),
      PlaceStates.fromFix(listOf(duomo, east), near),
    )
  }

  @Test fun `a place with no report is unknown, inside any is inside, outside all is outside`() {
    val s = state(work().copy(places = listOf(duomo, east)))
    val d = PlaceStates.key(duomo)
    val e = PlaceStates.key(east)
    assertEquals(PlaceStatus.UNKNOWN, PlaceStates.statuses(s, emptyMap())["work"])
    assertEquals(PlaceStatus.UNKNOWN, PlaceStates.statuses(s, mapOf(d to true))["work"])
    assertEquals(PlaceStatus.INSIDE, PlaceStates.statuses(s, mapOf(d to false, e to true))["work"])
    assertEquals(PlaceStatus.OUTSIDE, PlaceStates.statuses(s, mapOf(d to false, e to false))["work"])
    assertEquals(null, PlaceStates.statuses(state(work()), emptyMap())["work"])
  }

  @Test fun `a geofence exit makes a place-only profile stop blocking, unknown blocks`() {
    val p = work().copy(alwaysOn = true, places = listOf(duomo))
    val s = strict(p)
    fun blocks(inside: Map<String, Boolean>) = BlockEngine.decideApp(
      s, "com.instagram.android", Conditions(0, ROME, places = PlaceStates.statuses(s, inside)), emptySet(),
    ) != null
    assertEquals(true, blocks(mapOf(PlaceStates.key(duomo) to true)))
    assertEquals(false, blocks(mapOf(PlaceStates.key(duomo) to false)))
    assertEquals(true, blocks(emptyMap()))
  }
}
