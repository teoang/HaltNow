package io.github.teoang.haltnow.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent

/**
 * Tries each [Intent] in order, returning `true` on the first one that launches and swallowing
 * `ActivityNotFoundException` or OEM-specific launch failures so a missing browser or Settings
 * page never crashes HaltNow.
 *
 * Adds [Intent.FLAG_ACTIVITY_NEW_TASK] only when [this] is not backed by an [Activity], so pages
 * opened from HaltNow's UI stay in HaltNow's task and Back returns straight to HaltNow.
 */
fun Context.startActivitySafely(vararg intents: Intent): Boolean {
  val needsNewTask = findActivityOrNull() == null
  for (intent in intents) {
    val target = if (needsNewTask) Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else intent
    if (runCatching { startActivity(target) }.isSuccess) return true
  }
  return false
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivityOrNull()
  else -> null
}
