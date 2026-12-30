package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.PlaceEffect.Ask
import io.github.teoang.haltnow.core.PlaceEffect.CancelAlarm
import io.github.teoang.haltnow.core.PlaceEffect.EndCheck
import io.github.teoang.haltnow.core.PlaceEffect.Learned
import io.github.teoang.haltnow.core.PlaceEffect.Listen
import io.github.teoang.haltnow.core.PlaceEffect.Lost
import io.github.teoang.haltnow.core.PlaceEffect.SetAlarm
import io.github.teoang.haltnow.core.PlaceEffect.StartCheck
import io.github.teoang.haltnow.core.PlaceEffect.StopListening
import io.github.teoang.haltnow.core.PlaceEffect.WatchMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceWatchTest {

  private val office = Place("Office", 45.46420, 9.18998, radiusMeters = 200)
  private val gym = Place("Gym", 45.60000, 9.18998, radiusMeters = 200)
  private val id = PlaceStates.key(office)
  private val gymId = PlaceStates.key(gym)
  private val places = mapOf(id to office)
  private val both = mapOf(id to office, gymId to gym)

  private val inside = PlaceKnowledge(inside = true, proven = true)
  private val outside = PlaceKnowledge(inside = false, proven = true)

  /** So many meters north of the office. */
  private fun away(meters: Double, at: Long, accuracy: Double = 10.0) =
    Reading(office.latitude + meters / 111_195.0, office.longitude, accuracy, at)
  private fun rough(at: Long) = away(600.0, at, accuracy = 800.0)

  private fun PlaceWatch.google(entered: Boolean, reading: Reading?, at: Long) = reported(listOf(id), entered, reading, emptyMap(), at, canLocate = true)
  private fun PlaceWatch.tick(at: Long, needed: Boolean = true) = checkIfDue(needed, at, canLocate = true)

  /** With Google, the phone surely [inside] or outside, and nothing left to check. */
  private fun settled(isInside: Boolean, at: Long = 1_000, all: Map<String, Place> = places, motion: Boolean = true): PlaceWatch {
    val s = PlaceWatch(hasMotionSensor = motion).start(PlaceSource.GOOGLE, all, at).state.track(all).state
    return s.google(entered = isInside, away(if (isInside) 20.0 else 1_000.0, at), at).state
  }

  /** Without Google. */
  private fun alone(at: Long = 1_000, motion: Boolean = true) = PlaceWatch(hasMotionSensor = motion).start(PlaceSource.SYSTEM, places, at).state

  // ---- Checks ----

  @Test fun `a new place is checked at once, and its check ends when it is proven`() {
    val s = PlaceWatch().start(PlaceSource.GOOGLE, places, 1_000).state.track(places).state.tick(1_000)
    assertEquals(listOf(StartCheck(31_000)), s.effects)
    val found = s.state.checked(away(20.0, 2_000), 2_000)
    assertEquals(listOf(Learned(id, null, inside), EndCheck(emptySet()), CancelAlarm), found.effects)
    assertFalse(found.state.isChecking)
  }

  @Test fun `a check goes on until every doubt is settled`() {
    val cafe = Place("Cafe", office.latitude + 1_000 / 111_195.0, office.longitude, radiusMeters = 200)
    val all = mapOf(id to office, PlaceStates.key(cafe) to cafe)
    val s = PlaceWatch().start(PlaceSource.GOOGLE, all, 0).state.track(all).state.tick(0).state
    // Surely in the office, but too rough to tell about the cafe.
    val one = s.checked(away(20.0, 1_000, accuracy = 170.0), 1_000).state
    assertEquals(inside, one.known[id])
    assertTrue(one.isChecking)
    assertFalse(one.checked(away(20.0, 2_000), 2_000).state.isChecking)
  }

  @Test fun `checks without an answer come after 1, 2, 5 and 10 minutes`() {
    var s = PlaceWatch().start(PlaceSource.GOOGLE, places, 0).state.track(places).state
    var at = 0L
    for (minutes in listOf(1, 2, 5, 10, 10)) {
      s = s.tick(at).state
      assertTrue(s.isChecking)
      assertTrue(s.tick(at + 29_999).state.isChecking)
      at += 30_000
      val end = s.tick(at)
      assertEquals(listOf(EndCheck(setOf(id)), SetAlarm(at + minutes * 60_000)), end.effects)
      s = end.state
      at += minutes * 60_000
      assertTrue("a moment before", s.tick(at - 1).effects.isEmpty())
      assertTrue("not needed", s.tick(at, needed = false).effects.isEmpty())
    }
  }

  @Test fun `without permission or location no check starts`() {
    val s = PlaceWatch().start(PlaceSource.GOOGLE, places, 0).state.track(places).state
    assertTrue(s.checkIfDue(needed = true, at = 0, canLocate = false).effects.isEmpty())
  }

  @Test fun `inside and still, GPS has nothing new to say`() {
    // Google believes the phone left: a doubt, but it was seen inside and hasn't moved since.
    var s = settled(isInside = true).google(entered = false, rough(2_000), 2_000).state
    s = s.checked(away(20.0, 3_000), 3_000).state
    assertFalse(s.isChecking)
    assertTrue(s.tick(3_600_000).effects.isEmpty())
    assertFalse(s.google(entered = false, away(20.0, 3_600_000), 3_600_000).state.isChecking)
    assertTrue(s.moved().state.tick(3_600_000).state.isChecking)
  }

  // A place whose edge is 10 m from a phone 20 m north of the office: too close for GPS to tell it is out.
  private val cafe = Place("Cafe", office.latitude + 230 / 111_195.0, office.longitude, radiusMeters = 200)
  private val cafeId = PlaceStates.key(cafe)
  private val near = mapOf(id to office, cafeId to cafe)

  private fun PlaceWatch.left(at: Long) = reported(listOf(id, cafeId), false, null, emptyMap(), at, canLocate = true).state
  private fun PlaceWatch.seen(at: Long, accuracy: Double = 10.0) = checked(away(20.0, at, accuracy), at).state

  /** Google sees it at the office again, as it does right after an exit that wasn't one. */
  private fun PlaceWatch.back(at: Long) = google(entered = true, away(20.0, at), at).state

  /** It came from the cafe, and a whole check at the office couldn't tell whether it is out of there. */
  private fun besideCafe(motion: Boolean = true): PlaceWatch {
    val s = PlaceWatch(hasMotionSensor = motion).start(PlaceSource.GOOGLE, near, 0).state.track(near).state
      .reported(listOf(id, cafeId), true, away(100.0, 1_000), emptyMap(), 1_000, canLocate = true).state.moved().state.left(2_000).seen(3_000).back(3_100)
    assertTrue("the first check takes all its time", s.isChecking)
    val end = s.seen(20_000).tick(32_000).state
    assertFalse(end.isChecking)
    assertEquals(true, end.known[cafeId]?.inside)
    return end
  }

  @Test fun `still, a check doesn't wait again for a place GPS couldn't tell about`() {
    var s = besideCafe()
    for (at in listOf(600_000L, 1_200_000L)) {
      s = s.left(at)
      assertTrue(s.isChecking)
      s = s.seen(at + 2_000)
      assertFalse(s.isChecking)
      assertEquals(inside, s.known[id])
      assertEquals(true, s.known[cafeId]?.inside)
      s = s.back(at + 2_100)
      assertFalse(s.isChecking)
    }
  }

  @Test fun `a check waits for every place again if the phone may have moved, or isn't seen where it was`() {
    assertTrue(besideCafe().moved().state.left(600_000).seen(602_000).isChecking)
    assertTrue("during the check", besideCafe().left(600_000).moved().state.seen(602_000).isChecking)
    assertTrue("no motion sensor", besideCafe(motion = false).left(600_000).seen(602_000).isChecking)
    assertTrue("too rough", besideCafe().left(600_000).seen(602_000, accuracy = 800.0).isChecking)
    val out = besideCafe().left(600_000).checked(away(-500.0, 602_000), 602_000).state
    assertEquals(outside, out.known[cafeId])
  }

  @Test fun `outside, checks go on even if it hasn't moved`() {
    val s = settled(isInside = false).geofencesStopped().state.tick(2_000).state.tick(32_000).state
    assertFalse(s.hasMoved)
    assertTrue(s.tick(92_000).state.isChecking)
  }

  // ---- Google's reports ----

  @Test fun `a report that agrees settles everything`() {
    val s = settled(isInside = true)
    assertEquals(inside, s.known[id])
    assertFalse(s.isChecking)
    assertTrue(s.tick(3_600_000).effects.isEmpty())
  }

  @Test fun `an entry without a location counts, and is checked`() {
    val s = settled(isInside = false).google(entered = true, null, 2_000)
    assertEquals(PlaceKnowledge(inside = true), s.state.known[id])
    assertTrue(s.state.isChecking)
  }

  @Test fun `an exit without a location changes nothing until it is checked, and is no news outside`() {
    val left = settled(isInside = true).google(entered = false, null, 2_000).state
    assertEquals(true, left.known[id]?.inside)
    assertTrue(left.isChecking)
    val again = settled(isInside = false).google(entered = false, null, 2_000).state
    assertEquals(outside, again.known[id])
    assertFalse(again.isChecking)
  }

  @Test fun `a report that settles the doubt ends the check`() {
    val s = settled(isInside = true).google(entered = false, rough(2_000), 2_000).state
    assertTrue(s.isChecking)
    val end = s.google(entered = true, away(20.0, 3_000), 3_000)
    assertEquals(EndCheck(emptySet()), end.effects.first { it is EndCheck })
    assertFalse(end.state.isChecking)
  }

  @Test fun `a report about a place nobody follows is ignored, one about a place not active now counts`() {
    val s = settled(isInside = true)
    assertTrue(s.reported(listOf("1,2,3"), true, null, places, 2_000, canLocate = true).effects.isEmpty())
    val other = s.reported(listOf(gymId), true, null, both, 2_000, canLocate = true).state
    assertEquals(true, other.known[gymId]?.inside)
  }

  @Test fun `news from Google doesn't wait for an older doubt`() {
    var s = PlaceWatch().start(PlaceSource.GOOGLE, places, 0).state.track(places).state.tick(0).state.tick(30_000).state
    assertTrue(s.tick(31_000).effects.isEmpty())
    s = s.google(entered = false, rough(31_000), 31_000).state
    assertTrue(s.isChecking)
    // The same report again is no news.
    val waiting = s.tick(61_000).state
    assertFalse(waiting.google(entered = false, rough(62_000), 62_000).state.isChecking)
  }

  @Test fun `a report during a check doesn't start another one`() {
    val s = PlaceWatch().start(PlaceSource.GOOGLE, places, 0).state.track(places).state.tick(0).state
    assertTrue(s.google(entered = false, rough(1_000), 1_000).effects.none { it is StartCheck })
  }

  @Test fun `a late report doesn't turn GPS on without Google`() {
    assertTrue(alone().google(entered = false, rough(2_000), 2_000).effects.none { it is StartCheck })
  }

  @Test fun `once geofences are registered again an old report doesn't count`() {
    val wrong = settled(isInside = true).google(entered = false, rough(2_000), 2_000).state
    for (s in listOf(wrong.registering(), wrong.geofencesStopped())) {
      val seen = s.state.checked(away(20.0, 3_000), 3_000).state.moved().state
      assertTrue(seen.tick(3_600_000).effects.isEmpty())
    }
    val disagrees = wrong.checked(away(20.0, 3_000), 3_000).state.moved().state
    assertTrue(disagrees.tick(3_600_000).state.isChecking)
  }

  @Test fun `when geofences stop everything followed is checked again`() {
    val s = settled(isInside = true).geofencesStopped().state
    assertEquals(inside, s.known[id])
    assertTrue(s.tick(2_000).state.isChecking)
  }

  // ---- Entries Google misses ----

  @Test fun `outside and maybe near, a location is asked at screen on and every 2 minutes`() {
    val s = settled(isInside = false)
    val asked = s.askIfNear(screenOn = true, locationOn = true, at = 2_000)
    assertEquals(listOf(Ask), asked.effects)
    assertTrue(asked.state.askIfNear(true, true, 121_999).effects.isEmpty())
    assertEquals(listOf(Ask), asked.state.askIfNear(true, true, 122_000).effects)
    val off = asked.state.askIfNear(screenOn = false, locationOn = true, at = 3_000)
    assertTrue(off.effects.isEmpty())
    assertEquals(listOf(Ask), off.state.askIfNear(true, true, 4_000).effects)
    assertTrue(s.askIfNear(true, locationOn = false, at = 2_000).effects.isEmpty())
    assertTrue("inside", settled(isInside = true).askIfNear(true, true, 2_000).effects.isEmpty())
  }

  @Test fun `nothing is asked during a check`() {
    val s = settled(isInside = false, all = both).geofencesStopped().state.tick(2_000).state
    assertTrue(s.isChecking)
    assertTrue(s.askIfNear(true, true, 2_000).effects.isEmpty())
  }

  @Test fun `a rough answer after moving turns GPS on, and without a clear one outside is lost`() {
    val s = settled(isInside = false)
    assertFalse("it hasn't moved", s.asked(rough(2_000), 2_000, canLocate = true).state.isChecking)
    for (answer in listOf(rough(2_000), null)) {
      val moved = s.moved().state.asked(answer, 2_000, canLocate = true).state
      assertTrue(moved.isChecking)
      assertEquals(false, moved.known[id]?.inside)
      val end = moved.tick(32_000)
      assertEquals(listOf(EndCheck(setOf(id)), Lost(setOf(id)), SetAlarm(92_000)), end.effects)
      assertNull(end.state.known[id]?.inside)
    }
  }

  @Test fun `an entry found by asking is checked, as Google still says outside`() {
    val s = settled(isInside = false).asked(away(20.0, 2_000), 2_000, canLocate = true).state
    assertEquals(inside, s.known[id])
    assertTrue(s.isChecking)
  }

  @Test fun `inside, a rough answer is no reason to look closer`() {
    assertFalse(settled(isInside = true).moved().state.asked(rough(2_000), 2_000, canLocate = true).state.isChecking)
    val s = alone().located(away(20.0, 2_000), 2_000).state.moved().state
    assertTrue(s.located(rough(3_000), 3_000).effects.none { it is Listen })
  }

  @Test fun `GPS that finds the phone away in time keeps it outside`() {
    val s = settled(isInside = false).moved().state.asked(null, 2_000, canLocate = true).state
    val end = s.checked(away(2_000.0, 3_000), 3_000)
    assertFalse(end.state.isChecking)
    assertEquals(outside, end.state.known[id])
    assertTrue(end.effects.none { it is Lost })
  }

  @Test fun `without an answer only places near enough are in question`() {
    val s = settled(isInside = false, all = both).let { it.copy(known = it.known + (gymId to outside)) }
    val end = s.moved().state.asked(null, 2_000, canLocate = true).state.tick(32_000)
    assertEquals(Lost(setOf(id)), end.effects.first { it is Lost })
  }

  // ---- Motion ----

  @Test fun `the sensor is asked once, after a location proves where the phone is`() {
    val s = PlaceWatch(hasMotionSensor = true).start(PlaceSource.GOOGLE, places, 0).state.track(places).state
    val first = s.google(entered = true, away(20.0, 1_000), 1_000)
    assertEquals(1, first.effects.count { it == WatchMotion })
    assertFalse(first.state.hasMoved)
    assertTrue(first.state.google(entered = true, away(20.0, 2_000), 2_000).effects.none { it == WatchMotion })
    val without = s.copy(hasMotionSensor = false).google(entered = true, away(20.0, 1_000), 1_000)
    assertTrue(without.state.hasMoved)
    assertTrue(without.effects.none { it == WatchMotion })
  }

  // ---- Starting, stopping, forgetting ----

  @Test fun `stopped, what is known stays and is checked at the next start`() {
    val s = settled(isInside = true).stop()
    assertEquals(listOf(CancelAlarm), s.effects)
    assertEquals(inside, s.state.known[id])
    assertNull(s.state.source)
    assertTrue(s.state.start(PlaceSource.GOOGLE, places, 2_000).state.track(places).state.tick(2_000).state.isChecking)
  }

  @Test fun `stopping cuts a check short`() {
    val s = PlaceWatch().start(PlaceSource.GOOGLE, places, 0).state.track(places).state.tick(0).state.stop()
    assertEquals(listOf(EndCheck(null), CancelAlarm), s.effects)
    assertFalse(s.state.isChecking)
  }

  @Test fun `once forgotten a place is unknown until a new check`() {
    val s = settled(isInside = false).forget()
    assertEquals(listOf(PlaceEffect.AllForgotten, CancelAlarm), s.effects)
    assertTrue(s.state.known.isEmpty())
    assertTrue(s.state.track(places).state.tick(2_000).state.isChecking)
    assertTrue(PlaceWatch().forget().effects.isEmpty())
  }

  @Test fun `only places the user removed are dropped`() {
    val s = settled(isInside = true)
    assertTrue(s.prune(setOf(id, gymId)).effects.isEmpty())
    val gone = s.prune(setOf(gymId))
    assertEquals(listOf(PlaceEffect.Removed(setOf(id))), gone.effects)
    assertTrue(gone.state.known.isEmpty())
  }

  @Test fun `a place not followed anymore is no longer in doubt`() {
    val s = PlaceWatch().start(PlaceSource.GOOGLE, both, 0).state.track(both).state.track(emptyMap()).state
    assertTrue(s.tick(0).effects.isEmpty())
  }

  // ---- Without Google ----

  @Test fun `Android's locations start slow, and come every minute when maybe near`() {
    assertEquals(listOf(Listen(180_000, starting = true)), PlaceWatch().start(PlaceSource.SYSTEM, places, 0).effects)
    val near = alone().located(away(450.0, 2_000), 2_000)
    assertEquals(Listen(60_000, starting = false), near.effects.last())
    val far = near.state.located(away(20_000.0, 3_000), 3_000)
    assertEquals(Listen(180_000, starting = false), far.effects.last())
    assertTrue(far.state.located(away(20_000.0, 4_000), 4_000).effects.none { it is Listen })
  }

  @Test fun `a rough location outside, after moving, brings a closer look for 30 seconds`() {
    val out = alone().located(away(450.0, 2_000), 2_000).state
    assertTrue("it hasn't moved", out.located(rough(3_000), 3_000).effects.none { it is Listen })
    val closer = out.moved().state.located(rough(3_000), 3_000)
    assertEquals(listOf(Listen(10_000, starting = false), SetAlarm(33_000)), closer.effects.takeLast(2))
    assertTrue("still 30 seconds", closer.state.located(rough(13_000), 13_000).effects.none { it is Listen })
    assertTrue(closer.state.wake(32_999).effects.isEmpty())
    val end = closer.state.wake(33_000)
    assertEquals(listOf(Lost(setOf(id)), Listen(60_000, starting = false)), end.effects)
    assertNull(end.state.known[id]?.inside)
    assertTrue("silent from now, not from before", end.state.wake(33_000 + 120_000).effects.isEmpty())
    // A location that comes right at the end finds the same.
    assertTrue(Lost(setOf(id)) in closer.state.located(rough(33_000), 33_000).effects)
    assertTrue(closer.state.located(rough(32_999), 32_999).effects.none { it is Lost })
  }

  @Test fun `locations that stop coming bring a closer look, only after moving`() {
    val s = alone().located(away(20.0, 2_000), 2_000).state
    assertTrue(s.wake(10_000_000).effects.isEmpty())
    val moved = s.moved().state
    assertTrue(moved.wake(2_000 + 360_000).effects.isEmpty())
    assertEquals(Listen(10_000, starting = false), moved.wake(2_000 + 360_001).effects.first())
    // Outside, that silence can hide an entry.
    val out = alone().located(away(450.0, 2_000), 2_000).state.moved().state.wake(122_001).state
    assertTrue(Lost(setOf(id)) in out.wake(152_001).effects)
  }

  @Test fun `without geofences Android's locations fill in, and don't start checks`() {
    val s = settled(isInside = true).startFallback(2_000)
    assertEquals(listOf(Listen(180_000, starting = true)), s.effects)
    assertTrue(s.state.startFallback(3_000).effects.isEmpty())
    assertFalse(s.state.located(rough(3_000), 3_000).state.tick(3_000).state.isChecking)
    val back = s.state.stopFallback()
    assertEquals(listOf(StopListening), back.effects)
    assertTrue(back.state.stopFallback().effects.isEmpty())
    assertEquals(listOf(StopListening, CancelAlarm), s.state.stop().effects)
    assertTrue("only with Google", alone().startFallback(2_000).effects.isEmpty())
  }

  @Test fun `a closer look of the fallback needs no alarm, and what it loses is checked`() {
    val s = settled(isInside = false).startFallback(2_000).state.moved().state.located(rough(3_000), 3_000)
    assertTrue(s.effects.none { it is SetAlarm })
    assertTrue(s.state.wake(33_000).state.tick(33_000).state.isChecking)
  }
}
