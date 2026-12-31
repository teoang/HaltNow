package io.github.teoang.haltnow.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.SetEmoji
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.StateCodec
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StateRepositoryTest {

  private val app: Application get() = ApplicationProvider.getApplicationContext()
  private val dir get() = app.createDeviceProtectedStorageContext().filesDir
  private val file get() = File(dir, "state.json")

  private val state = AppState(
    settings = Settings(delaySeconds = 3600, onboardingDone = true, preventBypasses = true),
    profiles = listOf(Profile("work", "Work", appRules = mapOf("com.tiktok" to AppRule.BLOCKED))),
  )

  @Before fun noFiles() {
    dir.mkdirs()
    dir.listFiles { f -> f.name.startsWith("state") }.orEmpty().forEach(File::deleteRecursively)
  }

  private fun start() = StateRepository(app)

  @Test fun `a new installation has nothing to say`() {
    val repo = start()
    assertEquals(Settings.NEW_INSTALL, repo.state.value.settings)
    assertFalse(repo.rulesLost.value)
  }

  @Test fun `a damaged file is replaced by the last good one, and the user is told until they close it`() {
    file.writeText(StateCodec.encode(state))
    assertFalse(start().rulesLost.value)
    file.writeText("{not valid")

    val repo = start()
    assertEquals(state, repo.state.value)
    assertTrue(repo.rulesLost.value)
    assertEquals("{not valid", File(dir, "state-damaged.json").readText())

    // Whole again on disk, but not yet seen.
    val again = start()
    assertEquals(state, again.state.value)
    assertTrue(again.rulesLost.value)
    again.rulesLostSeen()
    assertFalse(start().rulesLost.value)
  }

  @Test fun `rules that can't be written stay in force and are written with the next change`() {
    file.writeText(StateCodec.encode(state))
    val repo = start()
    // Where the new file would be written.
    val blocker = File(dir, "state.json.new").apply { mkdirs() }
    File(blocker, "x").writeText("")

    repo.submit(SetEnabled("work", true))
    assertTrue(repo.state.value.profile("work")!!.enabled)
    assertEquals(state, StateCodec.decode(file.readText()))

    blocker.deleteRecursively()
    repo.submit(SetEmoji("work", "x"))
    assertEquals(repo.state.value, StateCodec.decode(file.readText()))
  }
}
