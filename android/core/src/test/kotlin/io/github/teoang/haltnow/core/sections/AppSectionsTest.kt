package io.github.teoang.haltnow.core.sections

import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockGroup
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileDiff
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetSection
import io.github.teoang.haltnow.core.SetSectionException
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.TimeDelay
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.core.cond
import io.github.teoang.haltnow.core.newId
import io.github.teoang.haltnow.core.strict
import io.github.teoang.haltnow.core.work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules for [sections], without exceptions. */
fun blocking(vararg sections: AppSection): Map<String, SectionRule> = sections.associate { it.id to SectionRule() }

class AppSectionsTest {
  private val now = cond("2026-12-09T10:00") // Wednesday, inside work hours
  private val evening = cond("2026-12-09T20:00")
  private val shorts = SectionCatalog.YOUTUBE_SHORTS
  private val home = SectionCatalog.INSTAGRAM_HOME
  private val reels = SectionCatalog.INSTAGRAM_REELS

  /** Saved profiles hold these: changing one would silently stop blocking what the user chose. */
  @Test fun `the saved names never change`() {
    assertEquals(
      setOf(
        "youtube.home", "youtube.shorts", "youtube.subscriptions", "youtube.comments", "youtube.watch_feed",
        "instagram.home[following]", "instagram.stories", "instagram.explore", "instagram.reels[messages]",
        "whatsapp.updates", "whatsapp.communities",
        "facebook.reels", "tiktok.videos", "snapchat.stories", "snapchat.spotlight", "x.for_you", "pinterest.home",
      ),
      SectionCatalog.all.map { s -> s.id + s.exceptions.map { it.id }.ifEmpty { "" } }.toSet(),
    )
  }

  @Test fun `each page of a website belongs to its section only`() {
    val pages = mapOf(
      SectionCatalog.YOUTUBE_HOME to listOf("youtube.com", "https://m.youtube.com/", "https://www.youtube.com/?app=desktop"),
      shorts to listOf(
        "m.youtube.com/shorts/abc123", "https://www.youtube.com/shorts/abc123?feature=share", "youtube.com/shorts",
        "youtube.com/shorts#x", "https://youtube.com:443/shorts", "youtube.com./shorts", "user@youtube.com/shorts/abc123",
        "https://www.youtube.com///shorts///abc123",
      ),
      SectionCatalog.YOUTUBE_SUBSCRIPTIONS to
        listOf("youtube.com/feed/subscriptions", "https://m.youtube.com//feed///subscriptions/"),
      home to listOf("instagram.com", "https://www.instagram.com/"),
      SectionCatalog.INSTAGRAM_STORIES to listOf("instagram.com/stories/user/123", "https://www.instagram.com/stories/"),
      SectionCatalog.INSTAGRAM_EXPLORE to listOf("instagram.com/explore", "https://www.instagram.com/explore/tags/art/"),
      reels to listOf(
        "instagram.com/reels/abc123", "https://www.instagram.com/reel/abc123/?igsh=xyz", "m.instagram.com/reels",
        "https://www.instagram.com///reel///abc123",
      ),
      SectionCatalog.FACEBOOK_REELS to listOf("facebook.com/reel/123", "https://m.facebook.com/reels/"),
      SectionCatalog.SNAPCHAT_SPOTLIGHT to listOf("https://www.snapchat.com/spotlight/abc"),
      SectionCatalog.PINTEREST_HOME to listOf("https://it.pinterest.com/"),
      null to listOf(
        "facebook.com/", "snapchat.com/add/someone", "pinterest.com/pin/123", "x.com/home", "tiktok.com/",
        "youtube.com/shorts2", "m.youtube.com/watch?v=abc123", "m.youtube.com/@channel/shorts", "youtube.com/feed/history",
        "youtube.com/results?search_query=kotlin", "example.com/", "example.com/shorts/abc", "notyoutube.com/shorts/abc",
        "instagram.com/p/abc123", "instagram.com/someone/reels", "instagram.com/reelsfan", "instagram.com/storiesfan",
        "instagram.com/explorer", "instagram.com/direct/inbox/", "example.com/reels/abc", null,
      ),
    )
    for ((section, addresses) in pages) for (a in addresses) assertEquals(a, section, SectionCatalog.atAddress(a))
  }

  @Test fun `every section is blocked on its own, only while its profile is active`() {
    for (s in SectionCatalog.all) {
      val state = strict(work().copy(sections = blocking(s)))
      val reason = BlockEngine.decideSection(state, now, s)!!
      assertEquals(BlockReason.Kind.APP_SECTION, reason.kind)
      assertEquals(s.id, reason.section)
      assertEquals(BlockGroup.SHORT_VIDEO, BlockGroup.of(reason.kind))
      assertEquals("work", BlockEngine.sectionBlocker(state, now, s)?.id)
      for (other in SectionCatalog.all - s) assertNull("$s blocks $other", BlockEngine.decideSection(state, now, other))

      assertNull(BlockEngine.decideSection(state, evening, s))
      assertNull(BlockEngine.sectionBlocker(state, evening, s))
      assertNull(BlockEngine.decideSection(strict(work(enabled = false).copy(sections = blocking(s))), now, s))

      val unblocked = SetUnblock(reason.target!!, Pause(0, now.now + 1)).apply(state)
      assertNull(BlockEngine.decideSection(unblocked, now, s))
      assertNull(BlockEngine.sectionBlocker(unblocked, now, s))
    }
  }

  @Test fun `blocking a section is immediate, unblocking it waits`() {
    for (s in SectionCatalog.all) {
      val on = TimeDelay.submit(strict(work()), SetSection("work", s.id, true), now.now, newId())
      assertNull(on.queued)
      assertEquals(blocking(s), on.state.profile("work")!!.sections)
      val off = TimeDelay.submit(on.state, SetSection("work", s.id, false), now.now, newId())
      assertNotNull(off.queued)
      assertEquals(blocking(s), off.state.profile("work")!!.sections)
      // The switch keeps showing what is in force while it waits.
      assertEquals(blocking(s), TimeDelay.projectedProfile(off.state, "work")!!.sections)
    }
  }

  @Test fun `an exception waits to be allowed, goes at once, and needs every blocking profile to allow it`() {
    for ((s, e) in listOf(home to SectionCatalog.FOLLOWING, reels to SectionCatalog.IN_MESSAGES)) {
      val open = setOf(e)
      val allowing = mapOf(s.id to SectionRule(setOf(e.id)))
      val strictState = strict(work().copy(sections = blocking(s)))
      assertNotNull(TimeDelay.submit(strictState, SetSectionException("work", s.id, e.id, true), now.now, newId()).queued)

      val allowed = strict(work().copy(sections = allowing))
      val back = TimeDelay.submit(allowed, SetSectionException("work", s.id, e.id, false), now.now, newId())
      assertNull(back.queued)
      assertEquals(blocking(s), back.state.profile("work")!!.sections)

      assertNull(BlockEngine.decideSection(allowed, now, s, open))
      assertNotNull(BlockEngine.decideSection(allowed, now, s))

      val both = strict(work().copy(sections = allowing), work().copy(id = "focus", sections = blocking(s)))
      assertEquals("focus", BlockEngine.decideSection(both, now, s, open)?.profileId)
      assertEquals("focus", BlockEngine.sectionBlocker(both, now, s, open)?.id)

      // Turned off, the section takes its exceptions with it, and one still waiting has no effect.
      val off = SetSection("work", s.id, false).apply(allowed)
      assertTrue(off.profile("work")!!.sections.isEmpty())
      assertEquals(off, SetSectionException("work", s.id, e.id, true).apply(off))
    }
  }

  @Test fun `edits become one change per section, and unknown sections stay`() {
    val old = work().copy(sections = blocking(shorts, reels) + ("other.new" to SectionRule(setOf("x"))))
    val new = old.copy(sections = old.sections - shorts.id + (reels.id to SectionRule(setOf("messages"))) + blocking(home))
    val changes = ProfileDiff.changes(old, new)
    assertEquals(
      listOf(
        SetSection("work", home.id, true),
        SetSectionException("work", reels.id, "messages", true),
        SetSection("work", shorts.id, false),
      ),
      changes,
    )
    assertEquals(new, changes.fold(strict(old)) { s, c -> c.apply(s) }.profile("work"))
    assertEquals(strict(old), StateCodec.decode(StateCodec.encode(strict(old))))
  }

  /** The files are what 0.2.19's code wrote (with the sections added since), not a guess of it. */
  @Test fun `what older versions saved is converted, everywhere it can be`() {
    val state = StateCodec.decode(saved("state-before-sections.json"))
    val work = state.profile("work")!!
    val expected = blocking(
      SectionCatalog.YOUTUBE_HOME, shorts, SectionCatalog.YOUTUBE_SUBSCRIPTIONS,
      SectionCatalog.WHATSAPP_UPDATES, SectionCatalog.WHATSAPP_COMMUNITIES,
    ) + mapOf(home.id to SectionRule(setOf("following")), reels.id to SectionRule(setOf("messages")))
    assertEquals(expected, work.sections)
    assertTrue(work.options.hideNotifications)
    assertTrue(state.profile("free")!!.sections.isEmpty())
    assertEquals(
      setOf(UnblockTarget.section(shorts.id), UnblockTarget.section(reels.id), "app/com.instagram.android"),
      state.unblocked.keys,
    )
    val pending = state.pending.map { it.change }
    assertEquals(
      listOf(
        SetSection("work", shorts.id, false),
        SetOption("work", ProfileOption.HIDE_NOTIFICATIONS, false),
        SetSectionException("work", reels.id, "messages", true),
      ),
      pending.take(3),
    )
    assertEquals(UnblockTarget.section(SectionCatalog.WHATSAPP_UPDATES.id), (pending[3] as SetUnblock).target)
    assertEquals(blocking(reels), (pending[4] as CreateProfile).profile.sections)

    assertEquals(expected, StateCodec.decodeBackup(saved("backup-before-sections.json")).profiles.first().sections)

    // Saved again, there is nothing left to convert.
    val again = StateCodec.encode(state)
    assertFalse(SectionMigration.isNeeded(again))
    assertEquals(state, StateCodec.decode(again))
  }

  @Test fun `a file from before some sections existed is converted too`() {
    val state: AppState = StateCodec.decode(
      """{"profiles":[{"id":"a","name":"A","options":{"blockShorts":true}},{"id":"b","name":"B"}]}""",
    )
    assertEquals(listOf(Profile("a", "A", sections = blocking(shorts)), Profile("b", "B")), state.profiles)
  }

  private fun saved(name: String) = javaClass.getResource("/$name")!!.readText()
}
