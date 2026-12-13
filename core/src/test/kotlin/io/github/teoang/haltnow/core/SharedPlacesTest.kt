package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #79: saved Places are shared entities across profiles with per-profile radius. */
class SharedPlacesTest {

  private val viaRoma = Place("Via Roma", 45.4642, 9.1900, radiusMeters = 100, id = "place-via-roma")
  private val gym = Place("Gym", 45.4700, 9.2000, radiusMeters = 150, id = "place-gym")

  private fun strictState(vararg profiles: Profile): AppState = AppState(
    settings = Settings(strictMode = true, delaySeconds = 300),
    profiles = profiles.toList(),
  )

  private fun applyAll(state: AppState, changes: List<Change>, now: Long = 1_000L): AppState {
    var i = 0
    return TimeDelay.submitAll(state, changes, now) { "id-${i++}" }.first
  }

  @Test fun `selecting a saved place in a new profile reuses its identity without duplicating savedPlaces`() {
    val lavoro = Profile("lavoro", "Lavoro", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 40)))
    val initial = strictState(lavoro)

    val tempoLibero = Profile("tempo", "Tempo libero", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 50)))
    val after = applyAll(initial, ProfileDiff.changes(null, tempoLibero, initial.savedPlaces()))

    assertEquals(1, after.savedPlaces().size)
    assertEquals("place-via-roma", after.profile("lavoro")!!.places.single().identity())
    assertEquals("place-via-roma", after.profile("tempo")!!.places.single().identity())
    assertEquals(40, after.profile("lavoro")!!.places.single().radiusMeters)
    assertEquals(50, after.profile("tempo")!!.places.single().radiusMeters)
  }

  @Test fun `renaming a shared place during creation updates every referencing profile immediately`() {
    val lavoro = Profile("lavoro", "Lavoro", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 40)))
    val initial = strictState(lavoro)

    val tempoLibero = Profile(
      "tempo",
      "Tempo libero",
      enabled = true,
      places = listOf(viaRoma.copy(label = "Ufficio", radiusMeters = 50)),
    )
    val after = applyAll(initial, ProfileDiff.changes(null, tempoLibero, initial.savedPlaces()))

    assertEquals("Ufficio", after.profile("lavoro")!!.places.single().label)
    assertEquals(40, after.profile("lavoro")!!.places.single().radiusMeters)
    assertEquals("Ufficio", after.profile("tempo")!!.places.single().label)
    assertEquals(50, after.profile("tempo")!!.places.single().radiusMeters)
    assertEquals(1, after.savedPlaces().size)
    assertEquals("Ufficio", after.savedPlaces().single().label)
    assertTrue("Renaming a place must never wait for Time Delay", after.pending.isEmpty())
  }

  @Test fun `renaming a shared place from an existing profile updates all profiles and does not emit SetPlaces`() {
    val lavoro = Profile("lavoro", "Lavoro", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 40)))
    val tempo = Profile("tempo", "Tempo libero", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 50)))
    val initial = strictState(lavoro, tempo)

    val edited = tempo.copy(places = listOf(viaRoma.copy(label = "Centro", radiusMeters = 50)))
    val changes = ProfileDiff.changes(tempo, edited, initial.savedPlaces())
    assertEquals(listOf(RenamePlace("place-via-roma", "Centro")), changes)

    val after = applyAll(initial, changes)
    assertEquals("Centro", after.profile("lavoro")!!.places.single().label)
    assertEquals(40, after.profile("lavoro")!!.places.single().radiusMeters)
    assertEquals("Centro", after.profile("tempo")!!.places.single().label)
    assertEquals(50, after.profile("tempo")!!.places.single().radiusMeters)
    assertEquals(1, after.savedPlaces().size)
  }

  @Test fun `different places cannot have the same name`() {
    val p = Profile("p", "P", enabled = true, places = listOf(viaRoma, gym))
    val state = strictState(p)

    assertTrue(state.isPlaceNameTaken("via roma"))
    assertTrue(state.isPlaceNameTaken("  Via Roma  ", excludeIdentity = gym.identity()))
    assertFalse(state.isPlaceNameTaken("Via Roma", excludeIdentity = viaRoma.identity()))
    assertFalse(state.isPlaceNameTaken("Casa"))

    // Attempting to rename Gym to Via Roma is rejected.
    val after = RenamePlace(gym.identity(), "via roma").apply(state)
    assertEquals("Gym", after.profile("p")!!.places.first { it.identity() == gym.identity() }.label)
  }

  @Test fun `removing a place from one profile keeps it in other profiles and in savedPlaces until unreferenced`() {
    val lavoro = Profile("lavoro", "Lavoro", places = listOf(viaRoma.copy(radiusMeters = 40)))
    val tempo = Profile("tempo", "Tempo libero", places = listOf(viaRoma.copy(radiusMeters = 50)))
    val initial = AppState(profiles = listOf(lavoro, tempo))

    val afterFirst = SetPlaces("lavoro", emptyList(), PlaceMode.BLOCK_HERE).apply(initial)
    assertTrue(afterFirst.profile("lavoro")!!.places.isEmpty())
    assertEquals(1, afterFirst.profile("tempo")!!.places.size)
    assertEquals(50, afterFirst.profile("tempo")!!.places.single().radiusMeters)
    assertEquals(1, afterFirst.savedPlaces().size)

    val afterSecond = SetPlaces("tempo", emptyList(), PlaceMode.BLOCK_HERE).apply(afterFirst)
    assertTrue(afterSecond.savedPlaces().isEmpty())
  }

  @Test fun `renaming a shared place also updates pending SetPlaces changes`() {
    val lavoro = Profile("lavoro", "Lavoro", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 40)))
    val tempo = Profile("tempo", "Tempo libero", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 50)))
    val initial = strictState(lavoro, tempo)

    // Queue a loosening radius change on tempo.
    val withPending = TimeDelay.submit(
      initial,
      SetPlaces("tempo", listOf(viaRoma.copy(radiusMeters = 10)), PlaceMode.BLOCK_HERE),
      now = 1_000L,
      newId = { "p1" },
    ).state
    assertEquals(1, withPending.pending.size)

    val renamed = RenamePlace(viaRoma.identity(), "Duomo").apply(withPending)
    val settled = TimeDelay.applyDue(renamed, now = 1_000L + 300_000L)
    assertEquals("Duomo", settled.profile("lavoro")!!.places.single().label)
    assertEquals("Duomo", settled.profile("tempo")!!.places.single().label)
    assertEquals(10, settled.profile("tempo")!!.places.single().radiusMeters)
  }

  @Test fun `legacy places without id share identity by coordinates`() {
    val legacyA = Place("Old Name", 45.1, 9.1, 100)
    val legacyB = Place("Old Name", 45.1, 9.1, 250)
    val state = AppState(
      profiles = listOf(
        Profile("a", "A", places = listOf(legacyA)),
        Profile("b", "B", places = listOf(legacyB)),
      ),
    )

    assertEquals(1, state.savedPlaces().size)
    val renamed = RenamePlace(legacyA.identity(), "New Name").apply(state)
    assertEquals("New Name", renamed.profile("a")!!.places.single().label)
    assertEquals("New Name", renamed.profile("b")!!.places.single().label)
    assertEquals(250, renamed.profile("b")!!.places.single().radiusMeters)
  }
}
