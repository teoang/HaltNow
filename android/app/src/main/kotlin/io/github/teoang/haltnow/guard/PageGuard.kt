package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.Backs
import io.github.teoang.haltnow.core.Banner
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.Leave
import io.github.teoang.haltnow.core.Reopen
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.diagnostics.PanelRow
import io.github.teoang.haltnow.guard.sections.Screen
import io.github.teoang.haltnow.guard.sections.SectionRules
import io.github.teoang.haltnow.ui.sections.SectionTexts

/**
 * Finds what is blocked inside an app that can itself be used: a website in a supported browser, or a
 * section that can only be left. It leaves the page, while [block] covers it.
 */
class PageGuard(
  private val service: AccessibilityService,
  private val app: HaltNowApp,
  private val block: (pkg: String, banner: Banner.Blocked, leave: Leave, reopen: Reopen?) -> Unit,
  /** Asks for another check a little later: the page may still be there. */
  private val lookAgain: () -> Unit,
) {
  private val repo = app.repository
  private val installed = app.installedApps

  /** Asked to leave a section or a preview, since there was last none. */
  private var backs = Backs()

  fun watches(pkg: String) = Browsers.isSupported(pkg) || SectionCatalog.inApp(pkg).isNotEmpty()

  /** Another app came to the front. */
  fun onSwitched() { backs = Backs() }

  private fun conditions() = app.blocking.conditions()

  fun check(pkg: String, root: AccessibilityNodeInfo? = null, isFocused: Boolean = true) {
    if (!Browsers.isSupported(pkg)) {
      checkSections(pkg, root, isFocused)
      return
    }
    val window = root ?: rootOf(pkg) ?: return
    val bar = readBar(pkg, window)
    val page = bar?.let { siteBanner(it.address, it.node.isFocused) }
    logSite(pkg, bar, page)
    if (page != null) {
      val address = bar.address?.toString()
      // The blocked page is replaced by the browser's new tab page, in the same tab: Back or Home
      // left the tab in place, and reopening the browser blocked it again (#58).
      block(pkg, page, Leave.NONE, Reopen.Page(pkg, address))
      if (!replaceWithNeutralPage(pkg, bar.node)) {
        DiagnosticLog.log("site") { "$pkg: another page can't be opened, ask HOME" }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
      }
      lookAgain()
      return
    }
    // A link previewed over an allowed page: Back closes the preview and leaves the page.
    val previewNode = Browsers.previewId(pkg)
      ?.let { id -> window.findAccessibilityNodeInfosByViewId(id).firstOrNull { it.isVisibleToUser } }
    val previewAddress = Browsers.addressFromBar(previewNode?.text)
    val preview = previewAddress?.let { siteBanner(it, focused = false) }
    if (preview == null) {
      backs = Backs()
      return
    }
    backs = backs.next()
    block(pkg, preview, backs.leave(isFocused), Reopen.Page(pkg, previewAddress))
    lookAgain()
  }

  private var siteLogged = ""

  /** Whether the address could be read, never which one it is. */
  private fun logSite(pkg: String, bar: AddressBar?, page: Banner.Blocked?) {
    if (!DiagnosticLog.isOn) return
    val text = "$pkg: " + when {
      bar == null -> "address bar not found"
      page != null -> "website BLOCKED, ${DiagnosticText.reason(repo.state.value, page.reason)}"
      bar.address.isNullOrEmpty() -> "address bar without an address"
      bar.node.isFocused -> "address being typed"
      Browsers.hostFromBar(bar.address, false) == null -> "address bar not understood"
      else -> "website allowed"
    }
    if (text != siteLogged) DiagnosticLog.log("site") { text }
    siteLogged = text
    DiagnosticLog.panel(PanelRow.RULE) { "${installed.label(pkg)}: ${text.substringAfter(": ")}" }
  }

  /** What to show if the website at [address] is blocked now, or null if it isn't. */
  @OptIn(UsersOwn::class)
  private fun siteBanner(address: CharSequence?, focused: Boolean): Banner.Blocked? {
    val host = Browsers.hostFromBar(address, focused) ?: return null
    val state = repo.state.value
    val c = conditions()
    val reason = SectionCatalog.atAddress(address)?.let { BlockEngine.decideSection(state, c, it) }
      ?: BlockEngine.decideSite(state, address.toString(), c) ?: return null
    val section = reason.section?.let { SectionTexts.label(service, it) }
    return Banner.Blocked(section ?: reason.link ?: host.removePrefix("www."), reason, isSite = section == null)
  }

  private class AddressBar(val node: AccessibilityNodeInfo, val address: CharSequence?)

  private fun readBar(pkg: String, root: AccessibilityNodeInfo? = null): AddressBar? {
    val window = root ?: rootOf(pkg) ?: return null
    for (id in Browsers.urlBarIds(pkg)) {
      window.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.let {
        return AddressBar(it, Browsers.addressFromBar(it.text))
      }
    }
    val tag = Browsers.composeBarTag(pkg) ?: return null
    return findByTag(window, tag)?.let { AddressBar(it, Browsers.addressInDescription(it.contentDescription)) }
  }

  /** Looks for a Compose test tag, level by level. Web pages are skipped: they can be huge. */
  private fun findByTag(root: AccessibilityNodeInfo, tag: String): AccessibilityNodeInfo? {
    val queue = ArrayDeque(listOf(root))
    var seen = 0
    while (queue.isNotEmpty() && seen++ < MAX_TAG_NODES) {
      val node = queue.removeFirst()
      if (node.viewIdResourceName == tag) return node
      if (node.className == "android.webkit.WebView") continue
      for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
    }
    return null
  }

  /**
   * The sections of [pkg] that can only be left: Back leaves one, the rest of the app stays usable.
   * Back is counted across them, so after a few tries in any of them the app is left. When the
   * window is not focused (e.g. split screen), Back would go to the other window, so Home is used
   * instead.
   */
  private fun checkSections(pkg: String, root: AccessibilityNodeInfo?, isFocused: Boolean) {
    val state = repo.state.value
    val c = conditions()
    val blocked = SectionRules(state, c).inApp(pkg).filter { it.leaves != null }
    if (blocked.isEmpty()) {
      backs = Backs()
      return
    }
    val screen = Screen(root ?: rootOf(pkg) ?: return)
    val reason = blocked.firstNotNullOfOrNull { d ->
      if (d.leaves?.invoke(screen) == true) BlockEngine.decideSection(state, c, d.section, d.open(screen)) else null
    }
    if (reason == null) {
      backs = Backs()
      return
    }
    backs = backs.next()
    val leave = backs.leave(isFocused)
    block(
      pkg,
      Banner.Blocked(SectionTexts.label(service, reason.section.orEmpty()), reason),
      leave,
      if (leave == Leave.HOME) Reopen.App(pkg) else null,
    )
    lookAgain()
  }

  /** When one was last opened: long ago at first, as the time starts from 0 with the phone. */
  private var lastNeutralPage = -NEW_TAB_MS

  /**
   * Types the browser's neutral page into its address bar and confirms it. At most once every
   * 2 s, while the browser is still loading the last one.
   */
  private fun replaceWithNeutralPage(pkg: String, bar: AccessibilityNodeInfo): Boolean {
    val now = SystemClock.elapsedRealtime()
    if (now - lastNeutralPage < 2_000) return true
    if (Browsers.composeBarTag(pkg) != null) {
      // This bar can't be typed in. If a new tab was opened and the page is still there, leave.
      if (now - lastNeutralPage < NEW_TAB_MS || !openFirefoxTab(pkg)) return false
      lastNeutralPage = now
      return true
    }
    bar.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    bar.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    val args = android.os.Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, Browsers.neutralPage(pkg))
    }
    // The focused bar can be a new node: look it up again.
    val edit = readBar(pkg)?.node?.takeIf { it.isFocused } ?: bar
    if (!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
      DiagnosticLog.log("site") { "$pkg: the address bar can't be written in" }
      return false
    }
    if (!edit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
      DiagnosticLog.log("site") { "$pkg: the address bar can't be confirmed" }
      return false
    }
    lastNeutralPage = now
    return true
  }

  /** Opens a new tab like the shortcut of Firefox's icon, so the browser stays usable (#58). */
  private fun openFirefoxTab(pkg: String): Boolean = runCatching {
    service.startActivity(
      Intent(Browsers.openTabAction(pkg))
        .setClassName(pkg, "org.mozilla.fenix.IntentReceiverActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
  }.isSuccess

  private fun rootOf(pkg: String): AccessibilityNodeInfo? =
    service.windows.firstNotNullOfOrNull { w ->
      if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) null
      else w.root?.takeIf { it.packageName?.toString() == pkg }
    }

  private companion object {
    /** Far more than a browser's own controls. */
    const val MAX_TAG_NODES = 500
    const val NEW_TAB_MS = 10_000L
  }
}
