package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.SectionCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Websites in supported browsers; other browsers blocked while a site rule is on. */
class BrowsersTest {

  private val browsers = setOf("com.android.chrome", "com.example.oddbrowser")
  private fun sites(mode: BlockMode = BlockMode.ONLY_THESE, vararg d: String) =
    work().copy(appRules = emptyMap(), siteMode = mode, sites = d.toSet())

  @Test fun `address bar host is read only when the bar isn't being edited`() {
    assertEquals("www.reddit.com", Browsers.hostFromBar("https://www.reddit.com/r/x", focused = false))
    assertEquals("reddit.com", Browsers.hostFromBar("reddit.com/r/x", focused = false))
    assertEquals("google.com", Browsers.hostFromBar("\u200Egoogle.com", focused = false))
    assertEquals("en.wikipedia.org", Browsers.hostFromBar("\u200Een.wikipedia.org", focused = false))
    assertEquals("example.com", Browsers.hostFromBar("example.com. Connection is not secure", focused = false))
    assertEquals(
      "en.wikipedia.org",
      Browsers.hostFromBar("en.wikipedia.org/wiki/Android. Connection is not secure", focused = false),
    )
    assertNull(Browsers.hostFromBar("reddit.com", focused = true))
    assertNull(Browsers.hostFromBar("how to bake bread", focused = false))
    assertNull(Browsers.hostFromBar("how to leave reddit.com. really", focused = false))
    assertNull(Browsers.hostFromBar("", focused = false))
  }

  @Test fun `trailing accessibility status in address bar is stripped for path and Shorts rules`() {
    assertEquals("en.wikipedia.org/wiki/Android", Browsers.addressFromBar("en.wikipedia.org/wiki/Android. Connection is not secure"))
    assertEquals("youtube.com/shorts/abc", Browsers.addressFromBar("youtube.com/shorts/abc. Connessione sicura"))
    assertEquals(SectionCatalog.YOUTUBE_SHORTS, SectionCatalog.atAddress(Browsers.addressFromBar("youtube.com/shorts/abc. Connection is not secure")))
    val s = strict(sites(BlockMode.ONLY_THESE, "wikipedia.org/wiki/android"))
    val c = cond("2026-12-09T10:00")
    assertNotNull(BlockEngine.decideSite(s, Browsers.addressFromBar("en.wikipedia.org/wiki/Android. Connection is not secure")!!, c))
  }

  @Test fun `invisible formatting marks in the address bar do not bypass site blocks`() {
    val s = strict(sites(BlockMode.ONLY_THESE, "reddit.com", "en.wikipedia.org"))
    val c = cond("2026-12-09T10:00")
    assertNotNull(BlockEngine.decideSite(s, "\u200Ereddit.com", c))
    assertNotNull(BlockEngine.decideSite(s, "\u200Een.wikipedia.org", c))
    assertEquals("https://en.wikipedia.org/wiki/Android", Sites.clean("\u200Ehttps://en.wikipedia.org/wiki/Android\u200B"))
  }

  @Test fun `listed site and its subdomains are blocked`() {
    val s = strict(sites(BlockMode.ONLY_THESE, "reddit.com"))
    val c = cond("2026-12-09T10:00")
    assertNotNull(BlockEngine.decideSite(s, "old.reddit.com", c))
    assertNotNull(BlockEngine.decideSite(s, "reddit.com", c))
    assertNull(BlockEngine.decideSite(s, "notreddit.com", c))
    assertNull(BlockEngine.decideSite(s, "reddit.com", cond("2026-12-09T19:00")))
  }

  @Test fun `repeated slashes in URL paths cannot bypass path rules`() {
    val s = strict(sites(BlockMode.ONLY_THESE, "wikipedia.org/wiki/android"))
    val c = cond("2026-12-09T10:00")
    assertNotNull(BlockEngine.decideSite(s, "https://en.wikipedia.org//wiki/Android", c))
    assertNotNull(BlockEngine.decideSite(s, "https://en.wikipedia.org///wiki///Android/", c))
    assertNull(BlockEngine.decideSite(s, "https://en.wikipedia.org//wiki/Linux", c))
    assertEquals("wikipedia.org/wiki/android", Sites.normalizeEntry("https://www.wikipedia.org//wiki///Android/"))
  }

  @Test fun `nothing written after the host can hide it`() {
    val c = cond("2026-12-09T10:00")
    val block = strict(sites(BlockMode.ONLY_THESE, "reddit.com"))
    val allow = strict(sites(BlockMode.ALL_EXCEPT, "wikipedia.org"))
    for (address in listOf(
      "reddit.com/#://", "reddit.com/?a=://", "reddit.com?a=://", "reddit.com/#://wikipedia.org", "reddit.com/login?next=https://wikipedia.org/x",
      "reddit.com\\@wikipedia.org", "wikipedia.org@reddit.com", "reddit.com./x", "reddit.com:443/x", "HTTPS://REDDIT.COM/", "reddit.com/a b", "reddit.com/%20", "reddit.com/%zz",
      "reddit.com/?q={a}|b", "view-source:https://reddit.com/x", "view-source:reddit.com/x", "blob:https://reddit.com/1-2",
    )) {
      assertNotNull(address, BlockEngine.decideSite(block, address, c))
      assertNotNull(address, BlockEngine.decideSite(allow, address, c))
    }
    // The other way round: only named, not open.
    for (address in listOf("wikipedia.org/#://reddit.com", "wikipedia.org\\@reddit.com", "reddit.com@wikipedia.org")) {
      assertNull(address, BlockEngine.decideSite(block, address, c))
      assertNull(address, BlockEngine.decideSite(allow, address, c))
    }
  }

  @Test fun `a page is the same however its link is written`() {
    val c = cond("2026-12-09T10:00")
    val s = strict(sites(BlockMode.ONLY_THESE, "reddit.com/r/popular"))
    for (address in listOf("reddit.com/r/%70opular", "reddit.com/a/../r/popular", "reddit.com/r/popular#://")) assertNotNull(address, BlockEngine.decideSite(s, address, c))
    // Saved by an older version, as it was pasted.
    val old = strict(sites(BlockMode.ONLY_THESE, "wikipedia.org/wiki/caff%c3%a8"))
    for (address in listOf("it.wikipedia.org/wiki/Caff%C3%A8", "it.wikipedia.org/wiki/Caffè")) assertNotNull(address, BlockEngine.decideSite(old, address, c))
  }

  @Test fun `a site with letters of its language is the same in both its forms`() {
    val c = cond("2026-12-09T10:00")
    assertEquals("münchen.de", Sites.normalizeEntry("https://www.München.de/"))
    for (entry in listOf("münchen.de", "xn--mnchen-3ya.de")) for (address in listOf("münchen.de/x", "xn--mnchen-3ya.de"))
      assertNotNull("$entry $address", BlockEngine.decideSite(strict(sites(BlockMode.ONLY_THESE, entry)), address, c))
  }

  @Test fun `allow-list sites block everything else`() {
    val s = strict(sites(BlockMode.ALL_EXCEPT, "wikipedia.org"))
    val c = cond("2026-12-09T10:00")
    assertNull(BlockEngine.decideSite(s, "en.wikipedia.org", c))
    assertEquals(BlockReason.Kind.NOT_IN_ALLOWED_SITES, BlockEngine.decideSite(s, "news.com", c)?.kind)
  }

  @Test fun `unsupported browsers are blocked only while a site rule is active`() {
    val s = strict(sites(BlockMode.ONLY_THESE, "reddit.com"))
    val c = cond("2026-12-09T10:00")
    assertEquals(
      BlockReason.Kind.UNSUPPORTED_BROWSER,
      BlockEngine.decideBrowser(s, "com.example.oddbrowser", browsers, c)?.kind,
    )
    assertNull(BlockEngine.decideBrowser(s, "com.android.chrome", browsers, c))
    assertNull(BlockEngine.decideBrowser(s, "com.whatsapp", browsers, c))
    assertNull(BlockEngine.decideBrowser(s, "com.example.oddbrowser", browsers, cond("2026-12-09T19:00")))
    assertNull(BlockEngine.decideBrowser(strict(work()), "com.example.oddbrowser", browsers, c))
  }

  @Test fun `url bar ids are fully qualified`() {
    assertEquals(listOf("com.android.chrome:id/url_bar"), Browsers.urlBarIds("com.android.chrome"))
    assertEquals(
      listOf(
        "org.mozilla.focus:id/mozac_browser_toolbar_edit_url_view",
        "org.mozilla.focus:id/mozac_browser_toolbar_url_view",
      ),
      Browsers.urlBarIds("org.mozilla.focus"),
    )
    assertEquals(
      listOf(
        "com.opera.browser:id/editable_url_field",
        "com.opera.browser:id/url_field",
      ),
      Browsers.urlBarIds("com.opera.browser"),
    )
    for (dropped in listOf(
      "com.sec.android.app.sbrowser",
      "com.duckduckgo.mobile.android",
      "com.microsoft.emmx",
      "com.kiwibrowser.browser",
    )) {
      assertFalse(dropped, Browsers.isSupported(dropped))
      assertEquals(emptyList<String>(), Browsers.urlBarIds(dropped))
    }
    assertEquals(emptyList<String>(), Browsers.urlBarIds("com.whatsapp"))
  }

  @Test fun `Firefox's Compose toolbar names the address in its description`() {
    val hint = "Search or enter address"
    assertEquals("reddit.com/r/x", Browsers.addressInDescription(" reddit.com/r/x. $hint"))
    assertEquals("localhost.test:8000", Browsers.addressInDescription(" localhost.test:8000. Cerca o inserisci un indirizzo"))
    assertEquals("reddit.com", Browsers.addressInDescription(" Cached page | reddit.com. $hint"))
    // Custom tabs show the page's title first: it can't pass for the address.
    assertEquals("reddit.com", Browsers.addressInDescription("See wikipedia.org. Now reddit.com. $hint"))
    // Home, search terms and nothing at all aren't addresses.
    assertNull(Browsers.addressInDescription(hint))
    assertNull(Browsers.addressInDescription(" how to leave reddit.com. $hint"))
    assertNull(Browsers.addressInDescription(""))
    assertNull(Browsers.addressInDescription(null))
  }

  @Test fun `only Firefox family has a Compose toolbar and only Chromium a page preview`() {
    for (pkg in listOf(
      "org.mozilla.firefox",
      "org.mozilla.firefox_beta",
      "org.mozilla.fenix",
      "org.mozilla.fennec_fdroid",
      "io.github.forkmaintainers.iceraven",
      "org.ironfoxoss.ironfox",
      "net.waterfox.android.release",
    )) {
      assertTrue(pkg, Browsers.isSupported(pkg))
      assertEquals(pkg, "ADDRESSBAR_URL_BOX", Browsers.composeBarTag(pkg))
      assertEquals(pkg, emptyList<String>(), Browsers.urlBarIds(pkg))
    }
    assertEquals("org.mozilla.fenix.OPEN_TAB", Browsers.openTabAction("org.mozilla.firefox"))
    assertEquals("org.mozilla.fenix.OPEN_TAB", Browsers.openTabAction("org.mozilla.fennec_fdroid"))
    assertEquals("net.waterfox.android.OPEN_TAB", Browsers.openTabAction("net.waterfox.android.release"))
    for (pkg in listOf("com.android.chrome", "org.cromite.cromite", "io.github.jqssun.helium")) {
      assertTrue(pkg, Browsers.isSupported(pkg))
      assertNull(pkg, Browsers.composeBarTag(pkg))
      assertEquals(pkg, "$pkg:id/origin", Browsers.previewId(pkg))
    }
    // Focus still has the toolbar Firefox had before.
    assertNull(Browsers.composeBarTag("org.mozilla.focus"))
    assertEquals(
      listOf(
        "org.mozilla.focus:id/mozac_browser_toolbar_edit_url_view",
        "org.mozilla.focus:id/mozac_browser_toolbar_url_view",
      ),
      Browsers.urlBarIds("org.mozilla.focus"),
    )
    assertNull(Browsers.previewId("org.mozilla.firefox"))
  }

  @Test fun `the neutral page opened after a blocked site is never blocked (#58)`() {
    // Even "Block all websites except these" can't block it: otherwise the new tab would be
    // blocked again and the browser would loop.
    assertEquals("chrome://newtab", Browsers.neutralPage("com.android.chrome"))
    assertEquals("chrome://newtab", Browsers.neutralPage("com.brave.browser"))
    assertEquals("about:home", Browsers.neutralPage("org.mozilla.focus"))
    assertEquals("about:blank", Browsers.neutralPage("com.opera.browser"))
    for (pkg in Browsers.supported.keys) {
      assertEquals(pkg, null, Browsers.hostFromBar(Browsers.neutralPage(pkg), focused = false))
    }
  }
}
