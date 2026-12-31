package io.github.teoang.haltnow.ui.settings

import io.github.teoang.haltnow.ui.SettingsPage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class RestoreBackupStatusTest {

  @get:Rule val compose = createComposeRule()

  private val store = ViewModelStore()
  private val app get() = ApplicationProvider.getApplicationContext<HaltNowApp>()

  @After fun tearDown() {
    store.clear()
    app.repository.replace(AppState())
  }

  @Test fun `pending backup restore shows waiting status bar under Restore a backup and can be cancelled`() {
    val now = app.repository.now()
    val state = AppState(
      settings = Settings(delaySeconds = 3600, onboardingDone = true),
      pending = listOf(
        PendingChange(
          id = "restore-1",
          change = RestoreBackup(Backup(profiles = emptyList())),
          createdAt = now,
          appliesAt = now + 3_600_000L,
        ),
      ),
    )
    app.repository.replace(state)
    val vm = ViewModelProvider(
      store,
      ViewModelProvider.AndroidViewModelFactory(app),
    )[MainViewModel::class.java]

    compose.setContent {
      HaltNowTheme {
        SettingsPageScreen(vm, SettingsPage.BACKUP, onBack = {})
      }
    }

    compose.onNodeWithText("Restore a backup").performScrollTo()
    compose.onNodeWithText("Restores in ", substring = true).assertExists()
    compose.onNodeWithText("Cancel").performScrollTo().performClick()
    compose.waitForIdle()

    assertTrue("Pending restore should be cancelled", app.repository.state.value.pending.isEmpty())
  }

  @Test fun `a backup being confirmed survives the screen being recreated`() {
    val restore = RestoreBackup(Backup(profiles = listOf(Profile("work", "Work")), settings = Settings(delaySeconds = 60)))
    assertEquals(restore, decodeFromSavedState<RestoreBackup>(encodeToSavedState(restore)))
  }
}
