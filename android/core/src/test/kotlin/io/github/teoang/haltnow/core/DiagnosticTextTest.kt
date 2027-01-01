package io.github.teoang.haltnow.core

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DiagnosticTextTest {

  @Before fun forget() = Aliases.clear()

  private val now = 1_766_900_000_000L
  private val home = Place("Casa di Anna", 45.123456, 9.654321, 150, id = "place-id")
  private val profile = Profile(
    id = "secret-id",
    name = "Therapy",
    enabled = true,
    alwaysOn = true,
    emoji = "secret-emoji",
    reason = "secret reason",
    sites = setOf("private.example", "forum.example/topic"),
    appRules = mapOf("com.instagram.android" to AppRule.BLOCKED),
    places = listOf(home),
    options = ProfileOptions(doNotDisturb = true, dndSettings = mapOf(DndKey.GRAYSCALE to 1)),
  )
  private val private = listOf("Casa", "Anna", "45.1", "9.6", "Therapy", "secret", "private.example", "forum", "place-id")

  private fun assertPrivate(text: String) = private.forEach { assertFalse("\"$it\" in: $text", it in text) }

  @Test fun `rules never name websites, places or profiles`() {
    val site = UnblockTarget.site("private.example")
    val state = AppState(
      profiles = listOf(profile),
      pending = listOf(
        PendingChange("1", SetSite("secret-id", "private.example", listed = false), now, now + 1000),
        PendingChange("2", RenameProfile("secret-id", "Therapy 2"), now, now + 1000),
        PendingChange("4", SetReason("secret-id", "secret words"), now, now + 1000),
        PendingChange("3", SetPlace("secret-id", home, on = false), now, now + 1000),
      ),
      unblocked = mapOf(site to Pause(now, now + 60_000)),
    )
    val text = DiagnosticText.rules(state, now).joinToString("\n")
    assertPrivate(text)
    // What finds a bug is there.
    assertTrue("profile 1: on, always, BLOCK_HERE [place 1]" in text)
    assertTrue("com.instagram.android BLOCKED" in text)
    assertTrue("GRAYSCALE" in text)
  }

  @Test fun `a blocked website is only its kind and its profile`() {
    val state = AppState(profiles = listOf(profile))
    val text = DiagnosticText.reason(
      state,
      BlockReason(
        BlockReason.Kind.LISTED_SITE,
        profileId = "secret-id",
        profileName = "Therapy",
        link = "forum.example/topic",
        target = UnblockTarget.site("private.example"),
      ),
    )
    assertEquals("LISTED_SITE, profile 1, website 1", text)
  }

  @Test fun `what starts and stops blocking, without names`() {
    val state = AppState(profiles = listOf(profile))
    val on = BlockingNow(state, setOf("secret-id"), mapOf("secret-id" to setOf("secret-id/com.app")), false, false, emptySet(), emptyMap())
    val emergency = on.copy(active = emptySet(), spent = emptyMap(), emergency = true, unblocked = setOf(UnblockTarget.site("private.example")))
    assertEquals(listOf("profile 1 starts blocking", "profile 1 limit reached: break/com.app"), DiagnosticText.blocking(null, on))
    assertEquals(
      listOf("profile 1 stops blocking", "Emergency mode on", "unblocked: website 1"),
      DiagnosticText.blocking(on, emergency),
    )
  }

  @Test fun `numbers stay the same when something is deleted`() {
    val other = profile.copy(id = "other", places = listOf(home.copy(id = "work", latitude = 1.0)), sites = setOf("last.example"))
    val both = AppState(profiles = listOf(profile, other))
    Aliases.learn(both)
    val left = AppState(profiles = listOf(other))
    assertEquals("profile 2", DiagnosticText.profile(left, "other"))
    assertEquals("profile 1 (deleted)", DiagnosticText.profile(left, "secret-id"))
    assertEquals("place 2", DiagnosticText.place(PlaceStates.key(other.places.single())))
    assertEquals("website 3", DiagnosticText.site(left, "last.example"))
    // Moved, or with another radius, it's still the same place.
    val moved = other.places.single().copy(latitude = 2.0)
    Aliases.learn(AppState(profiles = listOf(other.copy(places = listOf(moved)))))
    assertEquals("place 2", DiagnosticText.place(PlaceStates.key(moved)))
    // Also after a restart.
    val saved = Aliases.saved()
    Aliases.restore(saved)
    assertEquals("profile 2", DiagnosticText.profile(left, "other"))
    // One only visited has no number: it would tell how many there were.
    assertEquals("a website not in the rules", DiagnosticText.site(left, "private.example"))
  }

  @Test fun `a location is only a distance from the places`() {
    val place = Place("Secret home", 45.123456, 9.654321, 100, id = "h")
    val state = AppState(profiles = listOf(profile.copy(places = listOf(place))))
    Aliases.learn(state)
    fun text(meters: Double, error: Double) = DiagnosticText.location(
      state, Reading(45.123456 + meters / 111_195, 9.654321, error, 10_000), Reading(45.123456, 9.654321, 5.0, 4_000), now = 12_000,
    ) { true }
    assertEquals("within 10 m, 2 s old, 500 m from the one 6 s before; place 1 is 500 m away, radius 100 m: inside, this says outside", text(500.2, 10.0))
    assertTrue(text(500.2, 200.0).endsWith("inside, this isn't precise enough to tell"))
    assertFalse(listOf("45", "9.65", "Secret").any { it in text(500.2, 10.0) })
  }

  @Test fun `why an app opens`() {
    val c = Conditions(now, places = mapOf("secret-id" to PlaceStatus.OUTSIDE), zone = ZoneOffset.UTC)
    val state = AppState(profiles = listOf(profile))
    assertEquals("allowed, profile 1 BLOCKED not in its places", DiagnosticText.allowed(state, "com.instagram.android", c))
    assertEquals("allowed, no rule for it", DiagnosticText.allowed(state, "com.other", c))
    val off = AppState(profiles = listOf(profile.copy(enabled = false)))
    assertEquals("allowed, profile 1 BLOCKED off", DiagnosticText.allowed(off, "com.instagram.android", c))
  }

  @Test fun `a card in Recents keeps only the names of apps`() {
    val labels = listOf("Google", "Gemini", "Chrome", "YouTube Morphe")
    assertEquals("\"Chrome\"", DiagnosticText.cardName("Chrome", labels))
    assertEquals("\"Google\" + \"Gemini\"", DiagnosticText.cardName("Google Gemini", labels))
    assertEquals("\"YouTube Morphe\" + \"YouTube\"", DiagnosticText.cardName("YouTube Morphe YouTube", labels))
    assertEquals("\"Chrome\" + more", DiagnosticText.cardName("Chrome private.example", labels))
    assertEquals("(not an app's name)", DiagnosticText.cardName("private.example", labels))
  }
}
