package io.github.teoang.haltnow.core

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What phones have saved must still be read after an update. */
class SavedStateTest {

  /** The files are what the code of those versions wrote. */
  @Test fun `the rules and the waiting changes of older versions are all read`() {
    // One that held a whole list becomes one for each part: never fewer.
    val waiting = mapOf("0.2.10" to 11, "0.2.16" to 12, "0.2.22" to 15, "0.2.27" to 15)
    for ((version, count) in waiting) {
      val s = StateCodec.decode(resource("state-$version.json"))
      assertEquals(version, 3600L, s.settings.delaySeconds)
      assertTrue(version, s.settings.preventBypasses)
      val p = s.profile("work")!!
      assertEquals(version, AppRule.BLOCKED, p.ruleFor("com.tiktok"))
      assertEquals(version, 30 to 5, p.ruleFor("com.instagram.android").let { it.minutes to it.opens })
      assertEquals(version, setOf("reddit.com"), p.sites)
      assertEquals(version, 2, p.windows.size)
      assertEquals(version, AppAccess.BLOCKED, s.profile("focus")!!.otherApps)
      assertTrue("$version: ${s.pending.size}", s.pending.size >= count)
      val later = TimeDelay.applyDue(s, Long.MAX_VALUE)
      assertEquals(version, 60L, later.settings.delaySeconds)
      assertEquals(version, listOf(TimeWindow(540, 780)), later.profile("work")!!.windows)
      assertEquals(version, PlaceMode.BLOCK_EVERYWHERE_BUT_HERE, later.profile("work")!!.placeMode)
    }
  }

  /**
   * Phones can have any of these waiting when they update. When this fails because a kind of change
   * is gone, convert the ones that wait or accept that they are dropped, then take it out of the
   * file. A new kind goes in the file too.
   */
  @Test fun `every kind of change that can be waiting is read`() {
    val saved = StateCodec.json.parseToJsonElement(resource("every-waiting-change.json")).jsonObject["pending"]!!.jsonArray
    val inFile = saved.map { it.jsonObject["change"]!!.jsonObject["type"]!!.jsonPrimitive.content }.toSet()
    val kinds = Change.serializer().descriptor.getElementDescriptor(1).let { d -> (0 until d.elementsCount).map(d::getElementName) }.toSet()
    assertEquals(kinds, inFile)
    saved.forEach { StateCodec.json.decodeFromJsonElement(PendingChange.serializer(), it) }
  }

  @Test fun `a waiting change of a kind that is gone is dropped alone`() {
    val gone = """{"id":"a","change":{"type":"app_mode","profileId":"work"},"createdAt":1,"appliesAt":2}"""
    val state = AppState(
      settings = Settings(delaySeconds = 3600, onboardingDone = true),
      profiles = listOf(Profile("work", "Work", enabled = true)),
      pending = listOf(PendingChange("b", SetDelay(0), 1, 2)),
    )
    assertEquals(state, StateCodec.decode(StateCodec.encode(state).replace("\"pending\":[", "\"pending\":[$gone,")))
  }

  private fun resource(name: String) = javaClass.getResource("/$name")!!.readText()
}
