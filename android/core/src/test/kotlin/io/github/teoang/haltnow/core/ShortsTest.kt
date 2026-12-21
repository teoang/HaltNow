package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #27: YouTube Shorts. */
class ShortsTest {

  @Test fun `Shorts pages are recognized, other YouTube pages are not`() {
    assertTrue(Shorts.isShortsUrl("m.youtube.com/shorts/abc123"))
    assertTrue(Shorts.isShortsUrl("https://www.youtube.com/shorts/abc123?feature=share"))
    assertTrue(Shorts.isShortsUrl("youtube.com/shorts"))
    assertTrue(Shorts.isShortsUrl("youtube.com/shorts#x"))
    assertTrue(Shorts.isShortsUrl("https://youtube.com:443/shorts"))
    assertTrue(Shorts.isShortsUrl("youtube.com./shorts"))
    assertTrue(Shorts.isShortsUrl("user@youtube.com/shorts/abc123"))
    assertTrue(Shorts.isShortsUrl("https://m.youtube.com//shorts/abc123"))
    assertTrue(Shorts.isShortsUrl("https://www.youtube.com///shorts///abc123"))
    assertFalse(Shorts.isShortsUrl("youtube.com/shorts2"))
    assertFalse(Shorts.isShortsUrl("m.youtube.com/watch?v=abc123"))
    assertFalse(Shorts.isShortsUrl("m.youtube.com/@channel/shorts"))
    assertFalse(Shorts.isShortsUrl("example.com/shorts/abc"))
    assertFalse(Shorts.isShortsUrl("notyoutube.com/shorts/abc"))
    assertFalse(Shorts.isShortsUrl(null))
  }

  @Test fun `Shorts are blocked only while a profile with the option is active`() {
    val now = cond("2026-12-09T10:00") // Wednesday, inside work hours
    val on = strict(work().copy(options = ProfileOptions(blockShorts = true)))
    assertEquals(BlockReason.Kind.SHORTS, BlockEngine.decideShorts(on, now)?.kind)
    assertNull(BlockEngine.decideShorts(strict(work()), now))
    assertNull(BlockEngine.decideShorts(on, cond("2026-12-09T20:00")))
    assertNull(BlockEngine.decideShorts(strict(work(enabled = false).copy(options = ProfileOptions(blockShorts = true))), now))
  }

  @Test fun `turning the option off waits for the delay`() {
    val on = strict(work().copy(options = ProfileOptions(blockShorts = true)))
    assertNotNull(TimeDelay.submit(on, SetOption("work", ProfileOption.BLOCK_SHORTS, false), at("2026-12-09T10:00"), newId()).queued)
    assertNull(TimeDelay.submit(strict(work()), SetOption("work", ProfileOption.BLOCK_SHORTS, true), at("2026-12-09T10:00"), newId()).queued)
  }

  @Test fun `Reels pages are recognized, other Instagram pages are not`() {
    assertTrue(Reels.isReelsUrl("instagram.com/reels/abc123"))
    assertTrue(Reels.isReelsUrl("https://www.instagram.com/reel/abc123/?igsh=xyz"))
    assertTrue(Reels.isReelsUrl("m.instagram.com/reels"))
    assertTrue(Reels.isReelsUrl("https://www.instagram.com//reels/abc123"))
    assertTrue(Reels.isReelsUrl("https://www.instagram.com///reel///abc123"))
    assertFalse(Reels.isReelsUrl("instagram.com"))
    assertFalse(Reels.isReelsUrl("instagram.com/p/abc123"))
    assertFalse(Reels.isReelsUrl("instagram.com/someone/reels"))
    assertFalse(Reels.isReelsUrl("instagram.com/reelsfan"))
    assertFalse(Reels.isReelsUrl("example.com/reels/abc"))
    assertFalse(Reels.isReelsUrl(null))
  }

  @Test fun `Reels are blocked only while a profile with the option is active, apart from Shorts`() {
    val now = cond("2026-12-09T10:00")
    val reels = strict(work().copy(options = ProfileOptions(blockReels = true)))
    assertEquals(BlockReason.Kind.REELS, BlockEngine.decideReels(reels, now)?.kind)
    assertNull(BlockEngine.decideShorts(reels, now))
    assertNull(BlockEngine.decideReels(strict(work().copy(options = ProfileOptions(blockShorts = true))), now))
    assertNull(BlockEngine.decideReels(reels, cond("2026-12-09T20:00")))
  }

  @Test fun `turning Reels off waits for the delay, on is immediate`() {
    val on = strict(work().copy(options = ProfileOptions(blockReels = true)))
    val r = TimeDelay.submit(on, SetOption("work", ProfileOption.BLOCK_REELS, false), at("2026-12-09T10:00"), newId())
    assertNotNull(r.queued)
    assertTrue(r.state.profile("work")!!.options.blockReels)
    val add = TimeDelay.submit(strict(work()), SetOption("work", ProfileOption.BLOCK_REELS, true), at("2026-12-09T10:00"), newId())
    assertNull(add.queued)
    assertTrue(add.state.profile("work")!!.options.blockReels)
  }

  @Test fun `the App sections are YouTube's Shorts and Subscriptions, Reels, then WhatsApp's Updates and Communities`() {
    assertEquals(
      listOf(
        ProfileOption.BLOCK_SHORTS, ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS, ProfileOption.BLOCK_REELS,
        ProfileOption.BLOCK_WHATSAPP_UPDATES, ProfileOption.BLOCK_WHATSAPP_COMMUNITIES,
      ),
      ProfileOption.entries.filter { it.group == ProfileOption.Group.APP_SECTIONS },
    )
  }

  @Test fun `WhatsApp's Updates and Communities are blocked each by its own option, while the profile is active`() {
    val now = cond("2026-12-09T10:00")
    val updates = strict(work().copy(options = ProfileOptions(blockWhatsAppUpdates = true)))
    assertEquals(BlockReason.Kind.WHATSAPP_UPDATES, BlockEngine.decideWhatsAppUpdates(updates, now)?.kind)
    assertNull(BlockEngine.decideWhatsAppCommunities(updates, now))
    assertNull(BlockEngine.decideWhatsAppUpdates(updates, cond("2026-12-09T20:00")))
    val communities = strict(work().copy(options = ProfileOptions(blockWhatsAppCommunities = true)))
    assertEquals(BlockReason.Kind.WHATSAPP_COMMUNITIES, BlockEngine.decideWhatsAppCommunities(communities, now)?.kind)
    assertNull(BlockEngine.decideWhatsAppUpdates(communities, now))
    assertEquals(BlockGroup.SHORT_VIDEO, BlockGroup.of(BlockReason.Kind.WHATSAPP_UPDATES))
  }

  @Test fun `turning a WhatsApp option off waits for the delay, on is immediate`() {
    for (o in listOf(ProfileOption.BLOCK_WHATSAPP_UPDATES, ProfileOption.BLOCK_WHATSAPP_COMMUNITIES)) {
      val on = strict(work().copy(options = ProfileOptions().with(o, true)))
      assertNotNull(TimeDelay.submit(on, SetOption("work", o, false), at("2026-12-09T10:00"), newId()).queued)
      val add = TimeDelay.submit(strict(work()), SetOption("work", o, true), at("2026-12-09T10:00"), newId())
      assertNull(add.queued)
      assertTrue(add.state.profile("work")!!.options.get(o))
    }
  }

  @Test fun `the Subscriptions tab is told by the selected button of YouTube's bottom bar`() {
    assertTrue(Shorts.isSubscriptionsTab(listOf("Subscriptions")))
    assertFalse(Shorts.isSubscriptionsTab(listOf("Home")))
    assertFalse(Shorts.isSubscriptionsTab(emptyList()))
  }

  @Test fun `the Subscriptions page on the website`() {
    assertTrue(Shorts.isSubscriptionsUrl("youtube.com/feed/subscriptions"))
    assertTrue(Shorts.isSubscriptionsUrl("https://m.youtube.com/feed/subscriptions/"))
    assertTrue(Shorts.isSubscriptionsUrl("https://m.youtube.com//feed///subscriptions/"))
    assertFalse(Shorts.isSubscriptionsUrl("youtube.com/feed/history"))
    assertFalse(Shorts.isSubscriptionsUrl("youtube.com"))
    assertFalse(Shorts.isSubscriptionsUrl("example.com/feed/subscriptions"))
    assertFalse(Shorts.isSubscriptionsUrl(null))
  }

  @Test fun `YouTube Subscriptions are blocked by their own option, and turning it off waits`() {
    val now = cond("2026-12-09T10:00")
    val on = strict(work().copy(options = ProfileOptions(blockYouTubeSubscriptions = true)))
    assertEquals(BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS, BlockEngine.decideYouTubeSubscriptions(on, now)?.kind)
    assertNull(BlockEngine.decideShorts(on, now))
    assertNull(BlockEngine.decideYouTubeSubscriptions(strict(work().copy(options = ProfileOptions(blockShorts = true))), now))
    val o = ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS
    assertNotNull(TimeDelay.submit(on, SetOption("work", o, false), at("2026-12-09T10:00"), newId()).queued)
    assertNull(TimeDelay.submit(strict(work()), SetOption("work", o, true), at("2026-12-09T10:00"), newId()).queued)
  }
}
