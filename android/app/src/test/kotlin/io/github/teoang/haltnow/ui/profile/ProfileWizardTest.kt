package io.github.teoang.haltnow.ui.profile

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A new profile is saved, off, once it has a name: leaving halfway asks whether to keep it. */
@OptIn(UsersOwn::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class ProfileWizardTest {

  @get:Rule val compose = createComposeRule()

  private val store = ViewModelStore()
  private val app get() = ApplicationProvider.getApplicationContext<HaltNowApp>()
  private val profiles get() = app.repository.state.value.profiles
  private var done: String? = null
  private var cancelled = 0

  @Before fun open() {
    // With a delay on: an off profile must not wait for it.
    app.repository.replace(AppState(settings = Settings(delaySeconds = 3600, onboardingDone = true)))
    val vm = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
    compose.setContent { HaltNowTheme { ProfileWizard(vm, onDone = { done = it }, onCancel = { cancelled++ }) } }
  }

  @After fun tearDown() {
    store.clear()
    app.repository.replace(AppState())
  }

  private fun type(text: String) = compose.onNode(hasSetTextAction()).performTextInput(text)
  private fun tap(text: String) = compose.onNodeWithText(text).performClick()
  private fun close() = compose.onNodeWithContentDescription("Cancel").performClick()

  @Test fun `closing before Next leaves nothing and asks nothing`() {
    type("Work")
    close()
    assertEquals(1, cancelled)
    assertTrue(profiles.isEmpty())
  }

  @Test fun `Next saves the profile off, and Keep leaves it there`() {
    type("Work ")
    tap("Next")
    assertEquals("Work", profiles.single().name)
    assertFalse(profiles.single().enabled)
    close()
    tap("Keep")
    compose.waitForIdle()
    assertEquals(profiles.single().id, done)
  }

  @Test fun `a name changed later renames the same profile`() {
    type("Work")
    tap("Next")
    tap("Back")
    type("Home ")
    tap("Next")
    assertEquals(1, profiles.size)
    assertTrue(profiles.single().name.contains("Home"))
  }

  @Test fun `Delete removes it at once`() {
    type("Work")
    tap("Next")
    close()
    tap("Delete")
    compose.waitForIdle()
    assertTrue(profiles.isEmpty())
    assertTrue(app.repository.state.value.pending.isEmpty())
    assertEquals(1, cancelled)
  }
}
