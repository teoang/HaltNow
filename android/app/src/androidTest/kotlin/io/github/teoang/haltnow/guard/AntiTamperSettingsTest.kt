package io.github.teoang.haltnow.guard

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.CriticalPoint
import io.github.teoang.haltnow.core.TamperAction
import io.github.teoang.haltnow.core.TamperDetector
import io.github.teoang.haltnow.core.WindowSnap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented checks for the anti-tampering critical points against real Android Settings
 * resources and screens (#65, #69, #71).
 */
@RunWith(AndroidJUnit4::class)
class AntiTamperSettingsTest {

  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val context: Context = instrumentation.targetContext
  private val device: UiDevice = UiDevice.getInstance(instrumentation)

  @After fun tearDown() {
    device.pressHome()
  }

  private fun visibleSettingsTexts(): List<String> {
    val root = instrumentation.uiAutomation.rootInActiveWindow ?: return emptyList()
    if (root.packageName?.toString() != TamperDetector.SETTINGS) return emptyList()
    val out = ArrayList<String>()
    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    var visited = 0
    while (queue.isNotEmpty() && visited < 1500) {
      val n = queue.removeFirst()
      visited++
      n.text?.let { if (it.isNotEmpty()) out += it.toString() }
      n.contentDescription?.let { if (it.isNotEmpty()) out += it.toString() }
      for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
    }
    return out
  }

  /**
   * #65: opening one of HaltNow's own notification category pages (the screen reached from
   * Modes → Priority apps → HaltNow → category) is detected as CP23_NOTIFICATION_SETTINGS.
   */
  @Test fun notificationCategoryPageIsDetected() {
    val vocab = Vocabulary.load(context)
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
      .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      .putExtra(Settings.EXTRA_CHANNEL_ID, HaltNowApp.CHANNEL_PROTECTION)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(intent)
    assertTrue(
      "Settings did not open the notification category page",
      device.wait(Until.hasObject(By.pkg(TamperDetector.SETTINGS)), 5_000L),
    )
    Thread.sleep(750)
    val texts = visibleSettingsTexts()
    val hit = TamperDetector.detect(listOf(WindowSnap(TamperDetector.SETTINGS, texts)), vocab)
    assertEquals(
      "Expected CP23_NOTIFICATION_SETTINGS for texts=$texts",
      CriticalPoint.CP23_NOTIFICATION_SETTINGS,
      hit?.point,
    )
  }

  /**
   * #69 & #71: real system vocabulary loaded on the device resolves External display and
   * USB debugging confirmation strings, and USB debugging uses CancelDialog rather than Back.
   */
  @Test fun deviceVocabularyDetectsExternalDisplayAndUsbDebugging() {
    val vocab = Vocabulary.load(context)
    assertTrue(vocab.externalDisplay.isNotEmpty())
    assertTrue(vocab.externalDisplaySettings.isNotEmpty())
    assertTrue(vocab.usbDebuggingDialog.isNotEmpty())
    assertTrue(vocab.cancel.isNotEmpty())

    val externalSnap = WindowSnap(
      TamperDetector.SETTINGS,
      listOf(vocab.externalDisplay.first(), vocab.externalDisplaySettings.first()),
    )
    assertEquals(
      CriticalPoint.CP27_EXTERNAL_DISPLAY,
      TamperDetector.detect(listOf(externalSnap), vocab)?.point,
    )

    val usbSnap = WindowSnap(
      TamperDetector.SETTINGS,
      listOf(vocab.usbDebuggingDialog.first(), vocab.cancel.first(), "OK"),
    )
    val usbHit = TamperDetector.detect(listOf(usbSnap), vocab)
    assertEquals(CriticalPoint.CP28_USB_DEBUGGING, usbHit?.point)
    assertTrue(TamperDetector.action(usbHit!!, vocab) is TamperAction.CancelDialog)

    val runningAppSnap = WindowSnap(
      TamperDetector.SETTINGS,
      listOf(vocab.runningApp.first(), vocab.label, "Stop"),
    )
    assertEquals(CriticalPoint.CP06_APP_INFO, TamperDetector.detect(listOf(runningAppSnap), vocab)?.point)

    val wirelessSnap = WindowSnap(
      TamperDetector.SETTINGS,
      listOf(vocab.wirelessDebugging.first(), vocab.wirelessDebuggingSettings.first()),
    )
    assertEquals(
      CriticalPoint.CP29_WIRELESS_DEBUGGING,
      TamperDetector.detect(listOf(wirelessSnap), vocab)?.point,
    )

    val playProtectSnap = WindowSnap(
      TamperDetector.PERMISSION_CONTROLLERS.first(),
      listOf(
        "Security and privacy",
        "App security",
        vocab.playProtectCard.first(),
        vocab.label,
        "Review settings",
        "Uninstall",
        vocab.dismissCard.first(),
      ),
    )
    val playProtectHit = TamperDetector.detect(listOf(playProtectSnap), vocab)
    assertEquals(CriticalPoint.CP30_PLAY_PROTECT_CARD, playProtectHit?.point)
    assertTrue(TamperDetector.action(playProtectHit!!, vocab) is TamperAction.Dismiss)

    // Settings home itself is never flagged.
    val homeIntent = Intent(Settings.ACTION_SETTINGS)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(homeIntent)
    assertTrue(device.wait(Until.hasObject(By.pkg(TamperDetector.SETTINGS)), 5_000L))
    Thread.sleep(500)
    val homeTexts = visibleSettingsTexts()
    assertNull(TamperDetector.detect(listOf(WindowSnap(TamperDetector.SETTINGS, homeTexts)), vocab))
  }
}
