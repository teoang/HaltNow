package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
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
    assertNull(Browsers.hostFromBar("reddit.com", focused = true))
    assertNull(Browsers.hostFromBar("how to bake bread", focused = false))
    assertNull(Browsers.hostFromBar("", focused = false))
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

  @Test fun `only Firefox has a Compose toolbar and only Chromium a page preview`() {
    for (pkg in listOf("org.mozilla.firefox", "org.mozilla.firefox_beta")) {
      assertTrue(Browsers.isSupported(pkg))
      assertEquals("ADDRESSBAR_URL_BOX", Browsers.composeBarTag(pkg))
      assertEquals(emptyList<String>(), Browsers.urlBarIds(pkg))
    }
    // Focus still has the toolbar Firefox had before.
    assertNull(Browsers.composeBarTag("org.mozilla.focus"))
    assertEquals(listOf("org.mozilla.focus:id/mozac_browser_toolbar_url_view"), Browsers.urlBarIds("org.mozilla.focus"))
    assertNull(Browsers.composeBarTag("com.android.chrome"))
    assertEquals("com.android.chrome:id/origin", Browsers.previewId("com.android.chrome"))
    assertNull(Browsers.previewId("org.mozilla.firefox"))
  }

  @Test fun `the neutral page opened after a blocked site is never blocked (#58)`() {
    // Even "Block all websites except these" can't block it: otherwise the new tab would be
    // blocked again and the browser would loop.
    assertEquals("chrome://newtab", Browsers.neutralPage("com.android.chrome"))
    assertEquals("chrome://newtab", Browsers.neutralPage("com.brave.browser"))
    assertEquals("about:home", Browsers.neutralPage("org.mozilla.focus"))
    assertEquals("about:blank", Browsers.neutralPage("com.sec.android.app.sbrowser"))
    for (pkg in Browsers.supported.keys) {
      assertEquals(pkg, null, Browsers.hostFromBar(Browsers.neutralPage(pkg), focused = false))
    }
  }
}
