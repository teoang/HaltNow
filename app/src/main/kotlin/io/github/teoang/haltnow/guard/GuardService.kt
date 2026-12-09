package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

/**
 * The accessibility service: sees which app is in front, blocks it, and guards the system
 * surfaces that could switch HaltNow off (see local-only/ANTI-TAMPERING.md).
 */
class GuardService : AccessibilityService() {

  override fun onServiceConnected() {
    super.onServiceConnected()
    running = this
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

  override fun onInterrupt() {}

  override fun onDestroy() {
    if (running === this) running = null
    super.onDestroy()
  }

  companion object {
    @Volatile var running: GuardService? = null
      private set

    fun component(context: Context) = ComponentName(context, GuardService::class.java)

    /** Whether the user has turned HaltNow on in Accessibility settings. */
    fun isEnabled(context: Context): Boolean {
      val am = context.getSystemService(AccessibilityManager::class.java)
      val me = component(context)
      if (am != null && am.getEnabledAccessibilityServiceList(-1).any {
          it.resolveInfo.serviceInfo.let { s -> s.packageName == me.packageName && s.name == me.className }
        }) return true
      val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
      return list?.split(':')?.any { ComponentName.unflattenFromString(it) == me } == true
    }
  }
}
