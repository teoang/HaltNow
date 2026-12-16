package io.github.teoang.haltnow.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

  @Test fun `minor bump with lower patch is newer than previous minor`() {
    val current = AppVersion.parse("0.1.42")!!
    val next = AppVersion.parse("v0.2.0")!!
    assertTrue("0.2.0 must be newer than 0.1.42", next > current)
  }

  @Test fun `major, minor, and patch compare in semantic order`() {
    val versions = listOf("v0.1.9", "v0.1.40", "v0.1.42", "v0.2.0", "v0.2.1", "v0.10.0", "v1.0.0")
      .map { AppVersion.parse(it)!! }
    assertEquals(versions, versions.reversed().sorted())
  }

  @Test fun `parses dev suffix and rejects invalid strings`() {
    assertEquals(AppVersion(0, 2, 0), AppVersion.parse("0.2.0-dev"))
    assertEquals(AppVersion(0, 2, 0), AppVersion.parse("V0.2.0"))
    assertNull(AppVersion.parse("v0.2"))
    assertNull(AppVersion.parse("not-a-version"))
    assertNull(AppVersion.parse("0.-1.0"))
  }
}
