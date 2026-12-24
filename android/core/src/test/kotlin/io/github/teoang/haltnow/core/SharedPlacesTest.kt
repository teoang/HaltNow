package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #79: saved Places are shared across profiles: one name, center and radius. */
class SharedPlacesTest {

  private val viaRoma = Place("Via Roma", 45.4642, 9.1900, radiusMeters = 100, id = "place-via-roma")
  private val gym = Place("Gym", 45.4700, 9.2000, radiusMeters = 150, id = "place-gym")

  private fun strictState(vararg profiles: Profile): AppState = AppState(
    settings = Settings(delaySeconds = 300),
    profiles = profiles.toList(),
  )

  private fun applyAll(state: AppState, changes: List<Change>, now: Long = 1_000L): AppState {
    var i = 0
    return TimeDelay.submitAll(state, changes, now) { "id-${i++}" }.first
  }

  @Test fun `selecting a saved place in a new profile reuses its identity without duplicating savedPlaces`() {
    val lavoro = Profile("lavoro", "Lavoro", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 40)))
    val initial = strictState(lavoro)

    val tempoLibero = Profile("tempo", "Tempo libero", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 40)))
    val after = applyAll(initial, ProfileDiff.changes(null, tempoLibero, initial.savedPlaces()))

    assertEquals(1, after.savedPlaces().size)
    assertEquals("place-via-roma", after.profile("lavoro")!!.places.single().identity())
    assertEquals("place-via-roma", after.profile("tempo")!!.places.single().identity())
    assertEquals(40, after.profile("lavoro")!!.places.single().radiusMeters)
    assertEquals(40, after.profile("tempo")!!.places.single().radiusMeters)
  }

  @Test fun `renaming a shared place during creation updates every referencing profile immediately`() {
    val lavoro = Profile("lavoro", "Lavoro", enabled = true, places = listOf(viaRoma.copy(radiusMeters = 40)))
    val initial = strictState(lavoro)

    val tempoLibero = Profile(
      "tempo",
      "Tempo libero",
      enabled = true,
      places = listOf(viaRoma.copy(label = "Ufficio", radiusMeters = 40)),
    )
    val after = applyAll(initial, ProfileDiff.changes(null, tempoLibero, initial.savedPlaces()))

    assertEquals("Ufficio", after.profile("lavoro")!!.places.single().label)
    assertEquals(40, after.profile("lavoro")!!.places.single().radiusMeters)
    assertEquals("Ufficio", after.profile("tempo")!!.places.single().label)
    assertEquals(40, after.profile("tempo")!!.places.single().radiusMeters)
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

  // ---- Moving and resizing ------------------------------------------------------------------

  private val but = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE
  private fun user(id: String, place: Place = viaRoma, mode: PlaceMode = PlaceMode.BLOCK_HERE, enabled: Boolean = true) =
    Profile(id, id, enabled = enabled, places = listOf(place), placeMode = mode)

  /** What the editor of [profileId] submits when its only place becomes [place]. */
  private fun edit(state: AppState, profileId: String, place: Place): List<Change> {
    val old = state.profile(profileId)!!
    return ProfileDiff.changes(old, old.copy(places = listOf(place)), state.savedPlaces())
  }
  private fun AppState.shapes() = profiles.map { it.places.single() }

  @Test fun `editing a shared place from one profile changes it in all of them`() {
    val initial = strictState(user("a"), user("b"))
    val bigger = viaRoma.copy(radiusMeters = 200)
    val after = applyAll(initial, edit(initial, "a", bigger))
    assertTrue(after.pending.isEmpty())
    assertEquals(listOf(bigger, bigger), after.shapes())
  }

  @Test fun `an edit that loosens another profile waits as a whole`() {
    // Bigger blocks more in "a", but less in "b", which blocks everywhere else.
    val initial = strictState(user("a"), user("b", mode = but))
    val bigger = viaRoma.copy(radiusMeters = 200)
    val waiting = applyAll(initial, edit(initial, "a", bigger))
    assertEquals(listOf(viaRoma, viaRoma), waiting.shapes())
    // One field, whichever profile it is looked up from.
    assertEquals(listOf(FieldKeys.editPlace(viaRoma.identity())), waiting.pending.map { it.change.field })
    assertEquals(listOf(bigger, bigger), TimeDelay.applyDue(waiting, 1_000L + 300_000L).shapes())
  }

  @Test fun `profiles that are off don't make an edit wait, wherever it is made from`() {
    val smaller = viaRoma.copy(radiusMeters = 50)
    val allOff = strictState(user("a", enabled = false), user("b", enabled = false))
    assertTrue(applyAll(allOff, edit(allOff, "a", smaller)).pending.isEmpty())
    // Made from a profile that is off, it still waits for the one that is on.
    val oneOn = strictState(user("a", enabled = false), user("b"))
    assertEquals(1, applyAll(oneOn, edit(oneOn, "a", smaller)).pending.size)
  }

  @Test fun `a place edited while creating a profile waits for the profiles already using it`() {
    val initial = strictState(user("a"))
    val smaller = viaRoma.copy(radiusMeters = 50)
    val after = applyAll(initial, ProfileDiff.changes(null, user("new", smaller), initial.savedPlaces()))
    assertEquals(1, after.pending.size)
    assertEquals(listOf(viaRoma, viaRoma), after.shapes())
  }

  @Test fun `an edit can't loosen a place change that is already waiting`() {
    // "a" waits to stop blocking at the place; "b", which is off, is free to edit it.
    val initial = strictState(user("a", gym, but), user("b", enabled = false))
    val waiting = applyAll(initial, listOf(SetPlaces("a", listOf(gym, viaRoma), but)))
    assertEquals(1, waiting.pending.size)
    val after = applyAll(waiting, edit(waiting, "b", viaRoma.copy(radiusMeters = 5_000)), now = 200_000L)
    val due = TimeDelay.applyDue(after, 1_000L + 300_000L)
    assertEquals(100, due.profile("a")!!.places.last().radiusMeters)
    // A smaller one is stricter there: it applies at once, also to the waiting change.
    val stricter = applyAll(waiting, edit(waiting, "b", viaRoma.copy(radiusMeters = 50)), now = 200_000L)
    assertEquals(50, TimeDelay.applyDue(stricter, 1_000L + 300_000L).profile("a")!!.places.last().radiusMeters)
  }

  @Test fun `copies with different radii stay as they are until the place is edited`() {
    val initial = strictState(user("a", viaRoma.copy(radiusMeters = 40)), user("b"))
    assertTrue(edit(initial, "a", initial.profile("a")!!.places.single()).isEmpty())
    // 60 m tightens "a" but loosens "b": it waits, then both get it.
    val waiting = applyAll(initial, edit(initial, "a", viaRoma.copy(radiusMeters = 60)))
    assertEquals(listOf(40, 100), waiting.shapes().map { it.radiusMeters })
    assertEquals(listOf(60, 60), TimeDelay.applyDue(waiting, 1_000L + 300_000L).shapes().map { it.radiusMeters })
  }

  @Test fun `a legacy place that is moved stays the same place in every profile`() {
    val legacy = Place("Home", 45.1, 9.1, 100)
    val initial = AppState(settings = Settings(delaySeconds = 0), profiles = listOf(user("a", legacy), user("b", legacy)))
    val after = applyAll(initial, edit(initial, "a", legacy.copy(latitude = 45.2, id = legacy.identity())))
    assertEquals(listOf(45.2, 45.2), after.shapes().map { it.latitude })
    assertEquals(1, after.savedPlaces().size)
  }

  @Test fun `new places stop at the limit, counting shared ones once and waiting ones too`() {
    fun places(n: Int) = List(n) { Place("P$it", 45.0, 9.0 + it * 0.01, 100, id = "p$it") }
    val shared = strictState(user("a").copy(places = places(99)), user("b").copy(places = places(99)))
    assertTrue(shared.canAddPlace(shared.profile("a")!!))
    assertFalse("The draft's own new place counts", shared.canAddPlace(Profile("new", "New", places = listOf(gym))))

    val waiting = applyAll(shared, listOf(SetPlaces("a", places(99) + gym, but)))
    assertEquals(1, waiting.pending.size)
    assertFalse(waiting.canAddPlace(waiting.profile("b")!!))

    assertFalse(Backup.of(strictState(user("a").copy(places = places(100)), user("b").copy(places = places(100)))).hasTooManyPlaces)
    assertTrue(Backup.of(strictState(user("a").copy(places = places(101)))).hasTooManyPlaces)
  }
}
