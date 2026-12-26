package io.github.teoang.haltnow.core

/**
 * Browsers whose address bar HaltNow can read. While a website rule is active,
 * every other browser is blocked as a whole.
 */
object Browsers {

  private val firefox = setOf(
    "org.mozilla.firefox",
    "org.mozilla.firefox_beta",
    "org.mozilla.fenix",
    "org.mozilla.fennec_fdroid",
    "io.github.forkmaintainers.iceraven",
    "org.ironfoxoss.ironfox",
    "net.waterfox.android.release",
  )

  /** Package → view ids of its address bar, most specific first. */
  val supported: Map<String, List<String>> = buildMap {
    val chromium = listOf("url_bar")
    for (p in listOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary")) put(p, chromium)
    put("com.brave.browser", chromium)
    put("com.brave.browser_beta", chromium)
    put("com.vivaldi.browser", chromium)
    put("org.cromite.cromite", chromium)
    put("io.github.jqssun.helium", chromium)
    // No view id: see [composeBarTag].
    for (p in firefox) put(p, emptyList())
    put("org.mozilla.focus", listOf("mozac_browser_toolbar_edit_url_view", "mozac_browser_toolbar_url_view"))
    put("com.opera.browser", listOf("editable_url_field", "url_field"))
  }

  fun isSupported(pkg: String) = pkg in supported

  /**
   * Typed into the address bar in place of a blocked website (#58), so the browser leaves the
   * blocked page and stays usable: the browser's own new tab page. It has no domain, so no
   * website rule ever blocks it. Firefox's own bar can't be typed in: it gets a new tab instead.
   */
  fun neutralPage(pkg: String): String = when {
    supported[pkg] == listOf("url_bar") -> "chrome://newtab"
    pkg == "org.mozilla.focus" -> "about:home"
    else -> "about:blank"
  }

  /** Fully qualified view ids ("pkg:id/name") to look up in [pkg]'s window. */
  fun urlBarIds(pkg: String): List<String> = supported[pkg].orEmpty().map { "$pkg:id/$it" }

  /**
   * The test tag of the address in Firefox's toolbar, drawn with Compose. It's shown as a
   * view id without a package, which Android can't look up: the window has to be walked. The
   * address is in its description, see [addressInDescription].
   */
  fun composeBarTag(pkg: String): String? = if (pkg in firefox) "ADDRESSBAR_URL_BOX" else null

  /** The shortcut action that opens a new tab in a Firefox-family browser (#58). */
  fun openTabAction(pkg: String): String =
    if (pkg == "net.waterfox.android.release") "net.waterfox.android.OPEN_TAB"
    else "org.mozilla.fenix.OPEN_TAB"

  /** The address of a link opened with "Preview page", in a sheet over the page of the address bar. */
  fun previewId(pkg: String): String? = if (supported[pkg] == listOf("url_bar")) "$pkg:id/origin" else null

  /**
   * The address in the description of Firefox's Compose toolbar, "<title> <address>. <hint>", with
   * the hint in the phone's language. Null for search terms and for the hint alone.
   */
  fun addressInDescription(description: CharSequence?): String? {
    val words = description?.toString().orEmpty().split(' ')
    fun address(word: String?) =
      word?.takeIf { it.endsWith('.') }?.removeSuffix(".")?.takeIf { Sites.parse(it) != null }
    // With a title (custom tabs) the address is the last one: the title could name a website too.
    if (words.first().isNotEmpty()) return words.asReversed().firstNotNullOfOrNull(::address)
    // Without one it starts with a space. A page kept from before is marked "Cached page | ".
    val shown = words.drop(1)
    return address(shown.getOrNull(shown.indexOf("|") + 1))
  }

  /**
   * The address shown in a view-based address bar. Strips invisible formatting marks and any
   * trailing accessibility status appended after ". " (e.g. Brave's
   * "example.com. Connection is not secure").
   */
  fun addressFromBar(text: CharSequence?): String? {
    val clean = Sites.clean(text?.toString().orEmpty())
    if (clean.isEmpty()) return null
    val cut = clean.indexOf(". ")
    if (cut > 0) {
      val head = clean.substring(0, cut)
      if (Sites.parse(head) != null) return head
    }
    return clean
  }

  /**
   * The host shown in an address bar, or null while the user is typing (focused bar) or
   * the text isn't an address (search terms, empty tab).
   */
  fun hostFromBar(text: CharSequence?, focused: Boolean): String? {
    if (focused) return null
    return Sites.normalizeHost(addressFromBar(text) ?: return null)
  }
}
