package io.github.teoang.haltnow.guard.sections

import android.content.Context
import android.graphics.Rect
import android.graphics.Region
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.SectionException
import io.github.teoang.haltnow.core.sections.SectionRule
import io.github.teoang.haltnow.ui.sections.SectionTexts
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Fake screens, laid out as seen in the apps: they can't tell when an update of an app renames a view. */
@RunWith(RobolectricTestRunner::class)
class SectionDetectorTest {

  @Test fun `every section of the catalog can be found and has its texts`() {
    assertEquals(SectionCatalog.all.toSet(), SectionDetectors.all.map { it.section }.toSet())
    assertEquals(SectionCatalog.all.size, SectionDetectors.all.size)
    val context = ApplicationProvider.getApplicationContext<Context>()
    for (s in SectionCatalog.all) {
      assertTrue("$s does nothing", detector(s).run { hides != null || leaves != null })
      assertNotEquals(s.id, SectionTexts.label(context, s.id))
      assertNotEquals(s.id, SectionTexts.optionTitle(context, s.id))
      for (e in s.exceptions) assertNotEquals(e.id, SectionTexts.optionTitle(context, s.id, e.id))
    }
  }

  // ---- YouTube ----

  private fun youTubeTabs(open: String) = node(
    Rect(0, 2240, 1080, 2360),
    children = listOf("Home", "Subscriptions").mapIndexed { i, name ->
      node(Rect(i * 270, 2240, (i + 1) * 270, 2360), description = name, selected = name == open)
    },
  )

  private val youTubeHome = mapOf(
    YouTubeSections.logo to node(Rect(0, 140, 320, 260)),
    YouTubeSections.appBar to node(Rect(0, 0, 1080, 260)),
    YouTubeSections.tabBar to youTubeTabs("Home"),
    YouTubeSections.feed to node(Rect(0, 200, 1080, 2300)),
  )

  @Test fun `YouTube Home is hidden between its bars, around the mini-player`() {
    val home = SectionCatalog.YOUTUBE_HOME
    assertEquals(listOf(Rect(0, 260, 1080, 2240)), hidden(home, youTubeHome))
    val mini = youTubeHome + (YouTubeSections.miniPlayer to node(Rect(0, 2080, 1080, 2240)))
    assertEquals(listOf(Rect(0, 260, 1080, 2080)), hidden(home, mini))
    val loading = youTubeHome - YouTubeSections.feed + (YouTubeSections.pane to node(Rect(0, 260, 1080, 2240)))
    assertEquals(listOf(Rect(0, 260, 1080, 2240)), hidden(home, loading))
  }

  @Test fun `other YouTube pages with the same list aren't taken for Home`() {
    val home = SectionCatalog.YOUTUBE_HOME
    val subscriptions = youTubeHome + (YouTubeSections.tabBar to youTubeTabs("Subscriptions"))
    assertTrue(hidden(home, subscriptions).isEmpty())
    assertEquals(listOf(Rect(0, 260, 1080, 2240)), hidden(SectionCatalog.YOUTUBE_SUBSCRIPTIONS, subscriptions))
    assertTrue(hidden(SectionCatalog.YOUTUBE_SUBSCRIPTIONS, youTubeHome).isEmpty())
    // A channel opened from Subscriptions keeps the tab selected.
    assertTrue(hidden(SectionCatalog.YOUTUBE_SUBSCRIPTIONS, subscriptions - YouTubeSections.logo).isEmpty())
    assertTrue(hidden(home, youTubeHome - YouTubeSections.logo).isEmpty()) // search results
    assertTrue(hidden(home, youTubeHome + (YouTubeSections.searchInput to node(Rect(120, 140, 960, 260)))).isEmpty())
    assertTrue(hidden(home, youTubeHome + (YouTubeSections.watchList to node(Rect(0, 620, 1080, 2400)))).isEmpty())
  }

  @Test fun `only what is below the player is hidden on a YouTube video's page`() {
    val video = mapOf(YouTubeSections.watchList to node(Rect(0, 620, 1080, 2400)))
    assertEquals(listOf(Rect(0, 620, 1080, 2400)), hidden(SectionCatalog.YOUTUBE_WATCH_FEED, video))
    assertTrue(hidden(SectionCatalog.YOUTUBE_WATCH_FEED, youTubeHome).isEmpty())
  }

  @Test fun `YouTube's comments are told from the other panels by the title`() {
    fun panel(title: String) = mapOf(
      YouTubeSections.panel to node(Rect(0, 700, 1080, 2400)),
      YouTubeSections.panelTopBar to
        node(Rect(0, 700, 1080, 840), children = listOf(node(Rect(40, 720, 300, 820), text = title))),
    )
    // The bar with the title and the close button stays.
    assertEquals(listOf(Rect(0, 840, 1080, 2400)), hidden(SectionCatalog.YOUTUBE_COMMENTS, panel("Comments")))
    assertTrue(hidden(SectionCatalog.YOUTUBE_COMMENTS, panel("Description")).isEmpty())
  }

  @Test fun `players and tabs told by an id are left only while visible`() {
    val ids = mapOf(
      SectionCatalog.YOUTUBE_SHORTS to YouTubeSections.shortsPlayer,
      SectionCatalog.INSTAGRAM_REELS to InstagramSections.reelsViewer,
      SectionCatalog.WHATSAPP_UPDATES to WhatsAppSections.opened,
      SectionCatalog.SNAPCHAT_SPOTLIGHT to listOf(SnapchatSections.spotlight),
    )
    for ((section, views) in ids) for (id in views) {
      assertTrue(id, isLeft(section, mapOf(id to node(SCREEN))))
      assertFalse(id, isLeft(section, mapOf(id to node(SCREEN, visible = false))))
    }
  }

  // ---- Instagram ----

  private val instagramHome = mapOf(
    InstagramSections.tabs.first() to node(Rect(860, 2240, 1080, 2360)),
    InstagramSections.homePager to node(Rect(0, 240, 1080, 2240)),
    InstagramSections.feed to node(Rect(0, 140, 1080, 2240)),
    InstagramSections.topBar to node(Rect(800, 140, 940, 260)),
    InstagramSections.stories to node(Rect(0, 260, 1080, 520)),
  )

  @Test fun `Instagram's posts and Stories are hidden apart, and leave no gap together`() {
    assertEquals(listOf(Rect(0, 520, 1080, 2240)), hidden(SectionCatalog.INSTAGRAM_HOME, instagramHome))
    assertEquals(listOf(Rect(0, 260, 1080, 520)), hidden(SectionCatalog.INSTAGRAM_STORIES, instagramHome))
    // Scrolled: the Stories go away under the top bar.
    val scrolled = instagramHome + (InstagramSections.stories to node(Rect(0, 100, 1080, 360)))
    assertEquals(listOf(Rect(0, 360, 1080, 2240)), hidden(SectionCatalog.INSTAGRAM_HOME, scrolled))
    assertEquals(listOf(Rect(0, 260, 1080, 360)), hidden(SectionCatalog.INSTAGRAM_STORIES, scrolled))
  }

  @Test fun `Instagram Explore keeps its search bar, and isn't taken for Home`() {
    val explore = mapOf(
      InstagramSections.tabs.first() to node(Rect(860, 2240, 1080, 2360)),
      InstagramSections.searchBar to node(Rect(32, 160, 1048, 280)),
      InstagramSections.exploreGrid.first() to node(Rect(0, 280, 360, 640)),
    )
    assertEquals(listOf(Rect(0, 280, 1080, 2240)), hidden(SectionCatalog.INSTAGRAM_EXPLORE, explore))
    assertTrue(hidden(SectionCatalog.INSTAGRAM_HOME, explore).isEmpty())
    assertTrue(hidden(SectionCatalog.INSTAGRAM_EXPLORE, instagramHome).isEmpty())
  }

  @Test fun `Reels on Instagram's Home are hidden, not left`() {
    val pager = node(Rect(0, 240, 1080, 2240), id = "${SectionCatalog.INSTAGRAM.packages.first()}:id/${InstagramSections.homePager}")
    val viewer = InstagramSections.reelsViewer.first()
    val onHome = instagramHome +
      (InstagramSections.homeTabTitle to node(Rect(200, 260, 420, 340), text = "For you", selected = true)) +
      (viewer to node(Rect(0, 140, 1080, 2400), parent = node(SCREEN, parent = pager)))
    val rules = rules(SectionCatalog.INSTAGRAM_REELS)
    val home = read(rules, window(1, onHome))
    assertFalse(home.leave)
    assertEquals(listOf(Rect(0, 340, 1080, 2240)), home.covers[1]!!.areas.map { it.bounds })

    val opened = read(rules, window(1, onHome + (viewer to node(SCREEN, parent = node(SCREEN)))))
    assertTrue(opened.leave)
    assertTrue(opened.covers[1]!!.areas.isEmpty())
  }

  @Test fun `what Instagram's exceptions allow is recognized`() {
    val following = mapOf(InstagramSections.homeTabTitle to node(Rect(200, 160, 420, 240), text = "Following", selected = true))
    assertEquals(setOf(SectionCatalog.FOLLOWING), detector(SectionCatalog.INSTAGRAM_HOME).open(screen(following)))
    assertEquals(emptySet<SectionException>(), detector(SectionCatalog.INSTAGRAM_HOME).open(screen(instagramHome)))
    val message = mapOf(InstagramSections.messageReply to node(Rect(0, 2150, 1080, 2360)))
    assertEquals(setOf(SectionCatalog.IN_MESSAGES), detector(SectionCatalog.INSTAGRAM_REELS).open(screen(message)))
  }

  // ---- The other apps ----

  @Test fun `a page is hidden without its app's bottom bar, also when it goes on behind it`() {
    val above = Rect(0, 260, 1080, 2140)
    val behind = Rect(0, 260, 1080, 2400)
    val sections = mapOf(
      SectionCatalog.WHATSAPP_UPDATES to { r: Rect -> mapOf(WhatsAppSections.updates to node(r)) },
      SectionCatalog.WHATSAPP_COMMUNITIES to { r: Rect -> mapOf(WhatsAppSections.communities.first() to node(r)) },
      SectionCatalog.TIKTOK_VIDEOS to { r: Rect ->
        mapOf(TikTokSections.viewer to node(r), TikTokSections.video to node(r, visible = false))
      },
      SectionCatalog.X_FOR_YOU to { r: Rect ->
        mapOf("tab" to node(Rect(0, 160, 540, 260), description = "For you", selected = true), XSections.list to node(r))
      },
    )
    for ((section, views) in sections) {
      assertEquals(section.id, listOf(above), hidden(section, views(above)))
      assertEquals(section.id, listOf(Rect(0, 260, 1080, 2064)), hidden(section, views(behind)))
      assertTrue(section.id, hidden(section, emptyMap()).isEmpty())
    }
  }

  @Test fun `X's Following and Pinterest's other tabs stay`() {
    val posts = XSections.list to node(Rect(0, 100, 1080, 2140))
    val forYou = mapOf("tab" to node(Rect(0, 160, 540, 260), description = "For you", selected = true), posts)
    assertEquals(listOf(Rect(0, 260, 1080, 2140)), hidden(SectionCatalog.X_FOR_YOU, forYou))
    val following = mapOf("tab" to node(Rect(0, 160, 540, 260), description = "For you"), posts)
    assertTrue(hidden(SectionCatalog.X_FOR_YOU, following).isEmpty())

    fun pinterest(home: Boolean) = mapOf(
      PinterestSections.homeIcon to node(Rect(0, 2240, 200, 2360), selected = home),
      PinterestSections.feed to node(Rect(0, 100, 1080, 2400)),
    )
    assertEquals(listOf(Rect(0, 100, 1080, 2240)), hidden(SectionCatalog.PINTEREST_HOME, pinterest(home = true)))
    assertTrue(hidden(SectionCatalog.PINTEREST_HOME, pinterest(home = false)).isEmpty())
  }

  @Test fun `a Facebook Reel is told from a post by its shape`() {
    fun screen(inside: AccessibilityNodeInfo) = Screen(
      node(
        SCREEN,
        children = listOf(node(Rect(0, 100, 1080, 2300), type = "androidx.recyclerview.widget.RecyclerView", children = listOf(inside))),
      ),
    )
    val page = Rect(0, 100, 1080, 2200)
    val video = node(page, children = listOf(node(page, type = "android.widget.FrameLayout")))
    val post = node(page, children = listOf(node(Rect(0, 100, 1080, 240), type = "android.widget.FrameLayout"), node(page)))
    val leaves = detector(SectionCatalog.FACEBOOK_REELS).leaves!!
    assertTrue(leaves(screen(video)))
    assertFalse(leaves(screen(post)))
  }

  @Test fun `Snapchat's Stories tab is told by its title`() {
    fun screen(title: String) = Screen(node(SCREEN, children = listOf(node(SCREEN), node(SCREEN, text = title, type = "android.widget.TextView"))))
    val leaves = detector(SectionCatalog.SNAPCHAT_STORIES).leaves!!
    assertTrue(leaves(screen("Stories")))
    assertFalse(leaves(screen("Chat")))
  }

  @Test fun `modified versions of an app are read like the app`() {
    val modified = SectionCatalog.YOUTUBE.packages.last()
    val r = SectionReader.read(listOf(window(1, youTubeHome, modified)), rules(SectionCatalog.YOUTUBE_HOME), emptyMap())
    assertEquals(listOf(Rect(0, 260, 1080, 2240)), r.covers[1]!!.areas.map { it.bounds })
  }

  // ---- Windows ----

  private val home = SectionCatalog.INSTAGRAM_HOME
  private val following = instagramHome +
    (InstagramSections.homeTabTitle to node(Rect(200, 160, 420, 240), text = "Following", selected = true))

  @Test fun `covers follow the rules of every profile, and say who hides it`() {
    val app = window(1, instagramHome)
    assertEquals(WindowCovers(1080, 2400, listOf(CoverRect(Rect(0, 520, 1080, 2240), "Work"))), read(rules(home), app).covers[1])

    val allowed = profile("Work", home.id to SectionRule(setOf("following")))
    val open = window(1, following)
    assertTrue(read(rules(allowed), open).covers[1]!!.areas.isEmpty())
    val both = read(rules(allowed, profile("Focus", home.id to SectionRule())), open)
    assertEquals(listOf("Focus"), both.covers[1]!!.areas.map { it.profile })

    val unblocked = rules(home, unblocked = home)
    assertTrue(unblocked.isEmpty)
    assertFalse(read(unblocked, app).watched)
  }

  @Test fun `what each window shows is told for the log`() {
    val updates = SectionCatalog.WHATSAPP_UPDATES
    fun found(visible: Boolean) = SectionReader.read(
      listOf(window(1, mapOf(WhatsAppSections.updates to node(Rect(0, 260, 1080, 2140), visible = visible)), updates.app.packages.first())),
      rules(updates), emptyMap(),
    ).found[1]!!
    assertEquals(setOf<Any>(updates) to emptySet<String>(), found(visible = true).run { sections to notVisible })
    assertEquals(emptySet<Any>() to setOf(WhatsAppSections.updates), found(visible = false).run { sections to notVisible })
  }

  @Test fun `only a blocked section that is open has to be left`() {
    val reels = window(1, mapOf(InstagramSections.reelsViewer.first() to node(SCREEN)))
    assertTrue(read(rules(SectionCatalog.INSTAGRAM_REELS), reels).leave)
    assertFalse(read(rules(home), reels).leave)
    val inMessages = window(
      1,
      mapOf(InstagramSections.reelsViewer.first() to node(SCREEN), InstagramSections.messageReply to node(Rect(0, 2150, 1080, 2360))),
    )
    val allowed = profile("Work", SectionCatalog.INSTAGRAM_REELS.id to SectionRule(setOf("messages")))
    assertTrue(read(rules(allowed), reels).leave)
    assertFalse(read(rules(allowed), inMessages).leave)
  }

  @Test fun `a cover stays on its section while Android shrinks the app`() {
    // On the way to Recents: half as large, and moved. Its views are only known by their place on the screen.
    val small = instagramHome.mapValues { (_, n) ->
      val r = Rect().also(n::getBoundsInScreen)
      node(Rect(300 + r.left / 2, 400 + r.top / 2, 300 + r.right / 2, 400 + r.bottom / 2), n.text?.toString(), n.contentDescription?.toString(), n.isSelected)
    }
    val app = SectionReader.Window(1, root(small, INSTAGRAM, onScreen = Rect(300, 400, 840, 1600), inWindow = SCREEN))
    assertEquals(read(rules(home), window(1, instagramHome)).covers, read(rules(home), app).covers)
  }

  @Test fun `a window that can't be read, or that another one hides, keeps its covers`() {
    val before = read(rules(home), window(1, instagramHome)).covers
    val blank = SectionReader.read(listOf(SectionReader.Window(1, root = null)), rules(home), before)
    assertEquals(before, blank.covers)
    assertTrue(blank.watched)
    // Under the notification shade no view of the app says it is visible.
    fun after(inView: Boolean) =
      SectionReader.read(listOf(SectionReader.Window(1, root(emptyMap(), INSTAGRAM, visible = inView))), rules(home), before).covers
    assertEquals(before, after(inView = false))
    assertTrue(after(inView = true)[1]!!.areas.isEmpty())
    assertTrue(SectionReader.read(emptyList(), rules(home), before).covers.isEmpty())
  }

  @GraphicsMode(GraphicsMode.Mode.NATIVE) // The usual fake Region can't have holes.
  @Test fun `a cover up to the edge doesn't make Android say that what is under it isn't visible`() {
    // WhatsApp's Updates: only the bottom bar is left, and the status bar is above both.
    val list = Rect(0, 0, 1080, 2174)
    val left = Region(SCREEN).apply {
      op(touchableRegion(listOf(CoverRect(list))), Region.Op.DIFFERENCE)
      op(Rect(0, 0, 1080, 142), Region.Op.DIFFERENCE)
    }
    assertFalse(left.quickReject(list))
    assertFalse(left.quickReject(Rect(0, 142, 1080, 300)))
    assertFalse(left.contains(540, 1000))
  }

  @Test fun `a hole leaves what is around it`() {
    val outer = Rect(0, 260, 1080, 2240)
    assertEquals(
      listOf(Rect(0, 260, 1080, 1000), Rect(0, 1000, 100, 1200), Rect(900, 1000, 1080, 1200), Rect(0, 1200, 1080, 2240)),
      outer.minus(Rect(100, 1000, 900, 1200)),
    )
    assertEquals(listOf(outer), outer.minus(Rect(0, 2240, 1080, 2400)))
    assertTrue(outer.minus(SCREEN).isEmpty())
  }

  // ---- Fakes ----

  private fun detector(s: AppSection) = SectionDetectors.all.single { it.section == s }
  private fun hidden(s: AppSection, views: Map<String, AccessibilityNodeInfo>) = detector(s).hides!!(screen(views))
  private fun isLeft(s: AppSection, views: Map<String, AccessibilityNodeInfo>) = detector(s).leaves!!(screen(views))
  private fun screen(views: Map<String, AccessibilityNodeInfo>) = Screen(root(views))

  private fun read(rules: SectionRules, vararg windows: SectionReader.Window) = SectionReader.read(windows.toList(), rules, emptyMap())

  private fun window(id: Int, views: Map<String, AccessibilityNodeInfo>, pkg: String = INSTAGRAM) =
    SectionReader.Window(id, root(views, pkg))

  private fun profile(name: String, vararg sections: Pair<String, SectionRule>) =
    Profile(name, name, enabled = true, alwaysOn = true, sections = sections.toMap())

  private fun rules(section: AppSection, unblocked: AppSection? = null) = SectionRules(
    AppState(
      profiles = listOf(profile("Work", section.id to SectionRule())),
      unblocked = unblocked?.let { mapOf(UnblockTarget.section(it.id) to Pause(0, 10)) }.orEmpty(),
    ),
    Conditions(5, ZoneOffset.UTC),
  )

  private fun rules(vararg profiles: Profile) = SectionRules(AppState(profiles = profiles.toList()), Conditions(5, ZoneOffset.UTC))

  // Subclasses: Robolectric seals the real ones.
  private fun root(
    views: Map<String, AccessibilityNodeInfo>,
    pkg: String? = null,
    onScreen: Rect = SCREEN,
    inWindow: Rect = Rect(),
    visible: Boolean = true,
  ) = object : AccessibilityNodeInfo() {
    override fun getBoundsInScreen(outBounds: Rect) = outBounds.set(onScreen)
    override fun getBoundsInWindow(outBounds: Rect) = outBounds.set(inWindow)
    override fun refresh(): Boolean = true
    override fun isVisibleToUser(): Boolean = visible
    override fun getPackageName(): CharSequence? = pkg
    override fun findAccessibilityNodeInfosByViewId(viewId: String): MutableList<AccessibilityNodeInfo> =
      listOfNotNull(views[viewId] ?: views[viewId.substringAfter("$pkg:id/")]).toMutableList()
    override fun findAccessibilityNodeInfosByText(text: String): MutableList<AccessibilityNodeInfo> =
      views.values.filter { it.contentDescription?.contains(text, ignoreCase = true) == true }.toMutableList()
    override fun getChildCount(): Int = 0
  }

  private fun node(
    bounds: Rect,
    text: String? = null,
    description: String? = null,
    selected: Boolean = false,
    visible: Boolean = true,
    type: String? = null,
    id: String? = null,
    parent: AccessibilityNodeInfo? = null,
    children: List<AccessibilityNodeInfo> = emptyList(),
  ): AccessibilityNodeInfo = object : AccessibilityNodeInfo() {
    override fun getText(): CharSequence? = text
    override fun getClassName(): CharSequence? = type
    override fun getViewIdResourceName(): String? = id
    override fun getParent(): AccessibilityNodeInfo? = parent
    override fun findAccessibilityNodeInfosByText(text: String): MutableList<AccessibilityNodeInfo> = mutableListOf()
    override fun getContentDescription(): CharSequence? = description
    override fun isSelected(): Boolean = selected
    override fun isVisibleToUser(): Boolean = visible
    override fun getBoundsInScreen(outBounds: Rect) = outBounds.set(bounds)
    override fun getChildCount(): Int = children.size
    override fun getChild(index: Int): AccessibilityNodeInfo = children[index]
    override fun findAccessibilityNodeInfosByViewId(viewId: String): MutableList<AccessibilityNodeInfo> = mutableListOf()
  }

  private companion object {
    val SCREEN = Rect(0, 0, 1080, 2400)
    val INSTAGRAM = SectionCatalog.INSTAGRAM.packages.first()
  }
}
