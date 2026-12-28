package io.github.teoang.haltnow.guard

import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import io.github.teoang.haltnow.data.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Verifies Recents snapshot matching targets only unambiguously blocked apps. */
@RunWith(RobolectricTestRunner::class)
class RecentsDismissTest {

  private val matcher = RecentsDismiss.CloseMatcher(
    labels = RecentsDismiss.DEFAULT_CLOSE_LABELS,
    ids = setOf(REMOVE_TASK_ID),
  )

  private fun node(
    text: String? = null,
    contentDescription: String? = null,
    viewId: String? = null,
    actions: List<AccessibilityAction> = emptyList(),
    children: List<AccessibilityNodeInfo> = emptyList(),
  ): AccessibilityNodeInfo {
    val n = AccessibilityNodeInfo()
    n.text = text
    n.contentDescription = contentDescription
    if (viewId != null) n.viewIdResourceName = viewId
    for (a in actions) n.addAction(a)
    val shadow = shadowOf(n)
    for (c in children) shadow.addChild(c)
    return n
  }

  private fun snapshotInCard(
    cardId: String,
    label: String?,
    action: AccessibilityAction? = AccessibilityAction(REMOVE_TASK_ID, "Clear"),
  ): AccessibilityNodeInfo {
    val snap = node(contentDescription = label, viewId = "snapshot")
    node(
      viewId = cardId,
      actions = listOfNotNull(
        AccessibilityAction(101, "App info"),
        AccessibilityAction(102, "Split screen"),
        action,
      ),
      children = listOf(node(viewId = "task_content_view", children = listOf(snap))),
    )
    return snap
  }

  @Test fun `finds the newest blocked card from snapshot hits and ignores allowed or partial names`() {
    val snaps = listOf(
      snapshotInCard("card_placeholder", null, action = null),
      snapshotInCard("card_clock", "Clock"),
      snapshotInCard("card_clock_widget", "Clock Widget"),
      snapshotInCard("card_youtube", "YouTube"),
      snapshotInCard("card_settings", "Settings"),
    )

    val match = RecentsDismiss.findBlockedCardFromHits(snaps, setOf("Clock", "YouTube"), matcher)
    assertEquals("card_youtube", match?.first?.viewIdResourceName)
    assertEquals(REMOVE_TASK_ID, match?.second)
  }

  @Test fun `matches localized action by resource id even when label differs`() {
    val localized = AccessibilityAction(REMOVE_TASK_ID, "Cancella")
    val snap = snapshotInCard("card_instagram", "Instagram", action = localized)

    val match = RecentsDismiss.findBlockedCardFromHits(listOf(snap), setOf("Instagram"), matcher)
    assertEquals("card_instagram", match?.first?.viewIdResourceName)
    assertEquals(REMOVE_TASK_ID, match?.second)
  }

  @Test fun `matches standard ACTION_DISMISS`() {
    val snap = snapshotInCard("card_instagram", "Instagram", action = AccessibilityAction.ACTION_DISMISS)

    val match = RecentsDismiss.findBlockedCardFromHits(listOf(snap), setOf("Instagram"), matcher)
    assertEquals("card_instagram", match?.first?.viewIdResourceName)
    assertEquals(AccessibilityNodeInfo.ACTION_DISMISS, match?.second)
  }

  @Test fun `returns null when matching card has no close action`() {
    val snap = snapshotInCard("card_clock", "Clock", action = null)

    assertNull(RecentsDismiss.findBlockedCardFromHits(listOf(snap), setOf("Clock"), matcher))
  }

  @Test fun `returns null when only allowed apps are in Recents`() {
    val snaps = listOf(
      snapshotInCard("card_settings", "Settings"),
      snapshotInCard("card_maps", "Maps"),
    )

    assertNull(RecentsDismiss.findBlockedCardFromHits(snaps, setOf("Instagram"), matcher))
  }

  @Test fun `unambiguousBlockedLabels excludes labels shared with an allowed app`() {
    val entries = listOf(
      AppEntry("com.blocked.notes", "Notes"),
      AppEntry("com.allowed.notes", "Notes"),
      AppEntry("com.instagram.android", "Instagram"),
      AppEntry("com.google.android.youtube", "YouTube"),
    )
    val blocked = setOf("com.blocked.notes", "com.instagram.android")

    val labels = RecentsDismiss.unambiguousBlockedLabels(entries) { it in blocked }
    assertEquals(setOf("Instagram"), labels)
  }

  private companion object {
    const val REMOVE_TASK_ID = 0x7f1302a5
  }
}
