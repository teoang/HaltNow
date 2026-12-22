package io.github.teoang.haltnow.guard

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState

/**
 * Device Admin: while active, HaltNow can't be uninstalled. It requests no policies; it only
 * exists so uninstalling first needs the admin to be removed, which the guard watches.
 */
class AdminReceiver : DeviceAdminReceiver() {

  companion object {
    fun component(context: Context) = ComponentName(context, AdminReceiver::class.java)

    fun isActive(context: Context): Boolean =
      context.getSystemService(DevicePolicyManager::class.java)?.isAdminActive(component(context)) == true

    fun requestIntent(context: Context): Intent =
      Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(context))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.admin_explanation))

    /**
     * Removes our own admin (allowed for the app itself), used when uninstall is unlocked. Android
     * throws if it is already gone, as after Prevent bypasses mode turns off.
     */
    fun remove(context: Context) {
      if (!isActive(context)) return
      context.getSystemService(DevicePolicyManager::class.java)?.removeActiveAdmin(component(context))
    }

    /**
     * Removes Device Admin whenever onboarding is done and Prevent bypasses mode is off, so a
     * delayed turn-off or backup restore in the background doesn't leave HaltNow non-uninstallable.
     */
    fun sync(context: Context, state: AppState) {
      if (state.settings.onboardingDone && !state.settings.preventBypasses) {
        remove(context)
      }
    }
  }
}
