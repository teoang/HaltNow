package io.github.teoang.haltnow.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SafeIntentsTest {

  private class StubContext(private val failActions: Set<String> = emptySet()) :
    ContextWrapper(ApplicationProvider.getApplicationContext()) {
    val launched = mutableListOf<Intent>()

    override fun startActivity(intent: Intent) {
      if (intent.action in failActions) throw ActivityNotFoundException("missing ${intent.action}")
      launched += intent
    }
  }

  private class RecordingActivity : Activity() {
    val launched = mutableListOf<Intent>()
    override fun startActivity(intent: Intent) {
      launched += intent
    }
  }

  @Test fun `falls back to next intent when first throws ActivityNotFoundException`() {
    val ctx = StubContext(failActions = setOf("first"))
    assertTrue(ctx.startActivitySafely(Intent("first"), Intent("second"), Intent("third")))
    assertEquals(listOf("second"), ctx.launched.map { it.action })
  }

  @Test fun `returns false without crashing when all intents fail`() {
    val ctx = StubContext(failActions = setOf("first", "second"))
    assertFalse(ctx.startActivitySafely(Intent("first"), Intent("second")))
    assertTrue(ctx.launched.isEmpty())
  }

  @Test fun `adds FLAG_ACTIVITY_NEW_TASK only for non-Activity contexts`() {
    val appCtx = StubContext()
    assertTrue(appCtx.startActivitySafely(Intent("from_app")))
    assertTrue((appCtx.launched.single().flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

    val activity = Robolectric.buildActivity(RecordingActivity::class.java).create().get()
    assertTrue(activity.startActivitySafely(Intent("from_activity")))
    assertEquals(0, activity.launched.single().flags and Intent.FLAG_ACTIVITY_NEW_TASK)
  }
}
