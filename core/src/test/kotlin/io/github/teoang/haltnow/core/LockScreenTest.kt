package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #57: on the lock screen only an app shown on top of it is blocked, and without a loop. */
class LockScreenTest {

  private val podcasts = "au.com.shiftyjelly.pocketcasts"
  private val gemini = "com.google.android.googlequicksearchbox"

  @Test fun `the app used before locking isn't blocked on the lock screen`() {
    // Listening to a podcast with the phone locked when a profile starts.
    assertNull(LockScreen.appToCheck(locked = true, lastForeground = podcasts, shownOnTop = null))
  }

  @Test fun `an app opened on top of the lock screen is checked`() {
    assertEquals(gemini, LockScreen.appToCheck(locked = true, lastForeground = podcasts, shownOnTop = gemini))
  }

  @Test fun `once closed, it isn't checked again while locked`() {
    assertNull(LockScreen.appToCheck(locked = true, lastForeground = gemini, shownOnTop = null))
  }

  @Test fun `unlocked, the app in front is checked as before`() {
    assertEquals(podcasts, LockScreen.appToCheck(locked = false, lastForeground = podcasts, shownOnTop = null))
  }

  @Test fun `apps on the lock screen are closed with Back, Home does nothing there`() {
    assertTrue(LockScreen.closeWithBack(locked = true))
    assertFalse(LockScreen.closeWithBack(locked = false))
  }
}
