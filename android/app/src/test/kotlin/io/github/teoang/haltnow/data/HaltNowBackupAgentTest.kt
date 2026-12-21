package io.github.teoang.haltnow.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.QuickBlock
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HaltNowBackupAgentTest {

  private val app: Application get() = ApplicationProvider.getApplicationContext()

  private fun stateFile(): File =
    File(app.createDeviceProtectedStorageContext().filesDir, "state.json")

  @Test fun `sanitizeRestoredState forces zero delay and disables Prevent bypasses while keeping profiles`() {
    val work = Profile(
      id = "work",
      name = "Work",
      enabled = true,
      appRules = mapOf("com.instagram.android" to AppRule.BLOCKED),
    )
    val original = AppState(
      profiles = listOf(work),
      settings = Settings(
        delaySeconds = 1800L,
        onboardingDone = true,
        preventBypasses = true,
        theme = ThemeMode.DARK,
        updateApproved = true,
      ),
      quickBlock = QuickBlock(endsAt = 9_999_999L),
      pending = listOf(PendingChange("p1", SetDelay(0), 100L, 200L)),
    )
    stateFile().apply {
      parentFile?.mkdirs()
      writeText(StateCodec.encode(original))
    }

    HaltNowBackupAgent.sanitizeRestoredState(app)

    val after = StateCodec.decode(stateFile().readText())
    assertEquals(listOf(work.copy(enabled = false, pause = null)), after.profiles)
    assertEquals(0L, after.settings.delaySeconds)
    assertFalse(after.settings.preventBypasses)
    assertFalse(after.settings.updateApproved)
    assertTrue(after.settings.onboardingDone)
    assertEquals(ThemeMode.DARK, after.settings.theme)
    assertNull(after.quickBlock)
    assertTrue(after.pending.isEmpty())
  }

  @Test fun `sanitizeRestoredState removes corrupt restored file`() {
    stateFile().apply {
      parentFile?.mkdirs()
      writeText("{not valid json")
    }

    HaltNowBackupAgent.sanitizeRestoredState(app)

    assertFalse(stateFile().exists())
  }
}
