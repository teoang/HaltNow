package io.github.teoang.haltnow.guard

import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.TamperVocab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Verifies card-level X dismissal targets only HaltNow's card on Security and privacy. */
@RunWith(RobolectricTestRunner::class)
class AntiTamperCardDismissTest {

  private val vocab = TamperVocab(label = "HaltNow")

  private fun node(
    text: String? = null,
    contentDescription: String? = null,
    clickable: Boolean = false,
    viewId: String? = null,
    children: List<AccessibilityNodeInfo> = emptyList(),
  ): AccessibilityNodeInfo {
    val n = AccessibilityNodeInfo()
    n.text = text
    n.contentDescription = contentDescription
    n.isClickable = clickable
    if (viewId != null) n.viewIdResourceName = viewId
    val shadow = shadowOf(n)
    for (c in children) shadow.addChild(c)
    return n
  }

  @Test fun `finds the Dismiss X inside HaltNow's Play Protect card and ignores other cards`() {
    val haltNowDismiss = node(contentDescription = "Dismiss", clickable = true, viewId = "haltnow_dismiss")
    val otherDismiss = node(contentDescription = "Dismiss", clickable = true, viewId = "other_dismiss")

    val root = node(
      children = listOf(
        node(text = "Security and privacy"),
        node(
          children = listOf(
            node(text = "App security"),
            otherDismiss,
            node(text = "App displays over other apps"),
            node(text = "Maps"),
            node(text = "Play Protect’s live threat detection found unusual behaviour from 'Maps'."),
            node(text = "Review settings", clickable = true),
            node(text = "Uninstall", clickable = true),
          ),
        ),
        node(
          children = listOf(
            node(text = "App security"),
            haltNowDismiss,
            node(text = "App displays over other apps"),
            node(text = "HaltNow"),
            node(text = "Play Protect’s live threat detection found unusual behaviour from 'HaltNow'."),
            node(text = "Review settings", clickable = true),
            node(text = "Uninstall", clickable = true),
          ),
        ),
      ),
    )

    val found = AntiTamper.findCardDismissButton(root, vocab, vocab.dismissCard)
    assertEquals("haltnow_dismiss", found?.viewIdResourceName)
  }

  @Test fun `returns null when only another app's Play Protect card is visible`() {
    val root = node(
      children = listOf(
        node(text = "Security and privacy"),
        node(
          children = listOf(
            node(text = "App security"),
            node(contentDescription = "Dismiss", clickable = true, viewId = "other_dismiss"),
            node(text = "App displays over other apps"),
            node(text = "Maps"),
            node(text = "Play Protect’s live threat detection found unusual behaviour from 'Maps'."),
          ),
        ),
      ),
    )

    assertNull(AntiTamper.findCardDismissButton(root, vocab, vocab.dismissCard))
  }
}
