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
    assertFalse(Shorts.isShortsUrl("m.youtube.com/watch?v=abc123"))
    assertFalse(Shorts.isShortsUrl("m.youtube.com/@channel/shorts"))
    assertFalse(Shorts.isShortsUrl("example.com/shorts/abc"))
    assertFalse(Shorts.isShortsUrl("notyoutube.com/shorts/abc"))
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

  @Test fun `options are grouped General, YouTube, Instagram in that order`() {
    assertEquals(
      listOf(ProfileOption.Group.GENERAL, ProfileOption.Group.YOUTUBE, ProfileOption.Group.INSTAGRAM),
      ProfileOption.entries.map { it.group }.distinct(),
    )
    assertEquals(ProfileOption.Group.INSTAGRAM, ProfileOption.BLOCK_REELS.group)
  }
}
