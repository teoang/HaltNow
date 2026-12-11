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
}
