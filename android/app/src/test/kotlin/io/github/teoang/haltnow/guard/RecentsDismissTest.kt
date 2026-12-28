package io.github.teoang.haltnow.guard

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import io.github.teoang.haltnow.data.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Only the cards of blocked apps are closed, one at a time and each only once. */
@RunWith(RobolectricTestRunner::class)
class RecentsDismissTest {
  private val matcher = RecentsDismiss.CloseMatcher(RecentsDismiss.DEFAULT_CLOSE_LABELS, setOf(REMOVE_TASK_ID))
  private val cards = RecentsCards(parentOf = { it.parent })
  private val snapshots = mutableListOf<AccessibilityNodeInfo>()

  /** The names on the cards the launcher was asked to close. */
  private val closed = mutableListOf<String>()

  /** Adds a card like the launcher's: the view with the app's name is inside the one that can be closed. */
  private fun card(
    name: String?,
    left: Int = 0,
    right: Int = 700,
    close: AccessibilityAction? = AccessibilityAction(REMOVE_TASK_ID, "Clear"),
  ): AccessibilityNodeInfo {
    val snapshot = AccessibilityNodeInfo().apply {
      contentDescription = name
      setBoundsInScreen(Rect(left, 0, right, 1500))
    }
    val content = AccessibilityNodeInfo().also { shadowOf(it).addChild(snapshot) }
    val card = AccessibilityNodeInfo().apply {
      addAction(AccessibilityAction(101, "App info"))
      close?.let(::addAction)
    }
    shadowOf(card).addChild(content)
    shadowOf(card).setOnPerformActionListener { action, _ ->
      assertEquals(close?.id, action)
      closed += snapshot.contentDescription.toString()
      true
    }
    snapshots += snapshot
    return snapshot
  }

  private fun look(now: Long = 0, vararg blocked: String = arrayOf("Clock", "Photos")): Long? =
    cards.look(now, reach = 1000, matcher, isBlocked = { it in blocked }, snapshots = { snapshots })

  @Test fun `allowed apps, partial names and cards without a name or a close action stay`() {
    card(null)
    card("Settings")
    card("Clock Widget")
    card("Photos", close = null)
    look()
    assertEquals(emptyList<String>(), closed)
  }

  @Test fun `finds the close action by its id in any language, or the standard one`() {
    card("Clock", close = AccessibilityAction(REMOVE_TASK_ID, "Cancella"))
    look()
    snapshots.clear()
    card("Photos", close = AccessibilityAction.ACTION_DISMISS)
    look(now = 10_000)
    assertEquals(listOf("Clock", "Photos"), closed)
  }

  @Test fun `closes the card that shows the most, and the next only when the first is gone`() {
    card("Photos", left = 0, right = 130)
    val clock = card("Clock")
    look(now = 0)
    look(now = 100)
    look(now = 200)
    assertEquals("the launcher is still moving it away", listOf("Clock"), closed)

    snapshots.removeAll { it === clock }
    shadowOf(clock).setRefreshReturnValue(false)
    look(now = 300)
    assertEquals(listOf("Clock", "Photos"), closed)
  }

  @Test fun `tries again when a card doesn't leave`() {
    card("Clock")
    look(now = 0)
    look(now = 5_000)
    assertEquals(listOf("Clock", "Clock"), closed)
  }

  @Test fun `a card far from the screen waits, as it may be of the last time in Recents`() {
    val far = card("Clock", left = 0, right = -3000)
    assertTrue("looks again later", look()!! > 0)
    assertEquals(emptyList<String>(), closed)

    far.setBoundsInScreen(Rect(0, 0, -600, 1500))
    look(now = 1000)
    assertEquals("closed before it is on screen", listOf("Clock"), closed)

    snapshots.clear()
    shadowOf(far).setRefreshReturnValue(false)
    assertNull("nothing left to do", look(now = 2000))
  }

  @Test fun `a name shared with an allowed app isn't blocked`() {
    val apps = listOf(
      AppEntry("com.blocked.notes", "Notes"),
      AppEntry("com.allowed.notes", "Notes"),
      AppEntry("com.instagram.android", "Instagram"),
      AppEntry("com.google", "Google"),
      AppEntry("com.google.wallet", "Google Wallet"),
    )
    val blocked = setOf("com.blocked.notes", "com.instagram.android", "com.google")
    val all = { apps.mapTo(HashSet()) { it.label } + "Google Play services" }
    fun isBlocked(name: String) = RecentsDismiss.isBlockedName(name, apps, all) { it in blocked }
    assertTrue(isBlocked("Instagram"))
    assertFalse(isBlocked("Notes"))
    assertFalse(isBlocked("Unknown"))
    // A part of an app with its own name.
    assertTrue(isBlocked("Google Gemini"))
    assertFalse(isBlocked("Googled"))
    assertFalse(isBlocked("Google Wallet"))
    assertFalse(isBlocked("Google Play services"))
    assertFalse(isBlocked("Notes Shopping"))
  }

  private companion object {
    const val REMOVE_TASK_ID = 0x7f1302a5
  }
}
