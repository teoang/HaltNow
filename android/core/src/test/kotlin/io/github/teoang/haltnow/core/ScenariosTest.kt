package io.github.teoang.haltnow.core

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps the dev/agent JSON scenarios in `scripts/scenarios/` in sync with [AppState] and
 * [StateCodec]: unknown keys, renamed fields, or broken polymorphism fail here immediately.
 */
class ScenariosTest {

  private val strictJson = Json(StateCodec.json) { ignoreUnknownKeys = false }
  private val now = 1_800_000_000_000L

  private fun scenariosDir(): File {
    var dir: File? = File(System.getProperty("user.dir")).canonicalFile
    repeat(4) {
      val candidate = dir?.resolve("scripts/scenarios")
      if (candidate != null && candidate.isDirectory) return candidate
      dir = dir?.parentFile
    }
    error("Could not locate scripts/scenarios from ${System.getProperty("user.dir")}")
  }

  private fun resolvePlaceholders(raw: String): String =
    PLACEHOLDER.replace(raw) { match ->
      val sign = match.groupValues[1]
      if (sign.isEmpty()) {
        now.toString()
      } else {
        val amount = match.groupValues[2].toLong()
        val unitMs = when (match.groupValues[3]) {
          "S" -> SECOND_MS
          "M" -> MINUTE_MS
          "H" -> HOUR_MS
          else -> error("Unsupported unit: ${match.groupValues[3]}")
        }
        val delta = if (sign == "PLUS") amount * unitMs else -amount * unitMs
        (now + delta).toString()
      }
    }

  private fun loadScenario(file: File): AppState {
    val resolved = resolvePlaceholders(file.readText())
    // Strict decode catches typos or renamed fields that StateCodec's ignoreUnknownKeys would hide.
    strictJson.decodeFromString(AppState.serializer(), resolved)
    return StateCodec.decode(resolved)
  }

  @Test fun allScenarioFilesDecodeStrictlyAndRoundTrip() {
    val files = scenariosDir().listFiles { f -> f.isFile && f.extension == "json" }.orEmpty().sortedBy { it.name }
    assertTrue("Expected at least one scenario in scripts/scenarios/", files.isNotEmpty())

    for (file in files) {
      val decoded = loadScenario(file)
      val roundTripped = StateCodec.decode(StateCodec.encode(decoded))
      assertEquals("Round-trip mismatch in ${file.name}", decoded, roundTripped)
    }
  }

  @Test fun builtInScenariosMatchTheirIntent() {
    val dir = scenariosDir()

    val onboarding = loadScenario(dir.resolve("onboarding.json"))
    assertFalse(onboarding.settings.onboardingDone)
    assertTrue(onboarding.profiles.isEmpty())

    val strict = loadScenario(dir.resolve("strict-delay.json"))
    assertTrue(strict.settings.onboardingDone)
    assertTrue(strict.settings.preventBypasses)
    assertEquals(120L, strict.settings.delaySeconds)
    assertEquals(1, strict.pending.size)
    assertEquals(now + 120 * SECOND_MS, strict.pending.single().appliesAt)

    val limitsAndPlaces = loadScenario(dir.resolve("limits-and-places.json"))
    assertTrue(limitsAndPlaces.savedPlaces().isNotEmpty())
    assertTrue(limitsAndPlaces.profiles.any { it.hasLimits() })

    val dumbphone = loadScenario(dir.resolve("dumbphone.json"))
    assertNotNull(dumbphone.activeQuickBlock(now))
    assertEquals(now + 30 * MINUTE_MS, dumbphone.quickBlock!!.endsAt)
  }

  companion object {
    private val PLACEHOLDER = Regex(""""__NOW_(?:MS|(PLUS|MINUS)_(\d+)([SMH]))__"""")
  }
}
