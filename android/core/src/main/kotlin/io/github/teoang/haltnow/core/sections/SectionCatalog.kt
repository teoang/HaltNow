package io.github.teoang.haltnow.core.sections

import io.github.teoang.haltnow.core.Sites

/**
 * Every section HaltNow knows, in the order shown. To add one: a line here, its detector in the
 * app's file under `guard/sections`, and its texts in `ui/sections/SectionTexts`. Saving, the Time
 * Delay, unblocks, statistics and screens follow from the catalog.
 */
object SectionCatalog {
  val YOUTUBE =
    SectionApp("YouTube", "com.google.android.youtube", "app.revanced.android.youtube", "app.morphe.android.youtube")
  val INSTAGRAM = SectionApp("Instagram", "com.instagram.android", "com.myinsta.android")
  val WHATSAPP = SectionApp("WhatsApp", "com.whatsapp")
  val FACEBOOK = SectionApp("Facebook", "com.facebook.katana")
  val TIKTOK = SectionApp("TikTok", "com.zhiliaoapp.musically")
  val SNAPCHAT = SectionApp("Snapchat", "com.snapchat.android")
  val X = SectionApp("X", "com.twitter.android")
  val PINTEREST = SectionApp("Pinterest", "com.pinterest")

  private const val YOUTUBE_SITE = "youtube.com"
  private const val INSTAGRAM_SITE = "instagram.com"

  val YOUTUBE_HOME = AppSection("youtube.home", YOUTUBE, WebPage.home(YOUTUBE_SITE))
  val YOUTUBE_SHORTS = AppSection("youtube.shorts", YOUTUBE, WebPage.under(YOUTUBE_SITE, "/shorts"))
  val YOUTUBE_SUBSCRIPTIONS = AppSection("youtube.subscriptions", YOUTUBE, WebPage.only(YOUTUBE_SITE, "/feed/subscriptions"))
  val YOUTUBE_COMMENTS = AppSection("youtube.comments", YOUTUBE)
  /** What is below the player on a video's page. */
  val YOUTUBE_WATCH_FEED = AppSection("youtube.watch_feed", YOUTUBE)

  val FOLLOWING = SectionException("following")
  val INSTAGRAM_HOME = AppSection("instagram.home", INSTAGRAM, WebPage.home(INSTAGRAM_SITE), listOf(FOLLOWING))
  val INSTAGRAM_STORIES = AppSection("instagram.stories", INSTAGRAM, WebPage.under(INSTAGRAM_SITE, "/stories"))
  val INSTAGRAM_EXPLORE = AppSection("instagram.explore", INSTAGRAM, WebPage.under(INSTAGRAM_SITE, "/explore"))
  /** Reels opened from a message. */
  val IN_MESSAGES = SectionException("messages")
  val INSTAGRAM_REELS =
    AppSection("instagram.reels", INSTAGRAM, WebPage.under(INSTAGRAM_SITE, "/reel", "/reels"), listOf(IN_MESSAGES))

  /** The Updates tab, statuses wherever they open, and channels. */
  val WHATSAPP_UPDATES = AppSection("whatsapp.updates", WHATSAPP)
  /** The Communities tab. The groups of a community stay in Chats, like any group. */
  val WHATSAPP_COMMUNITIES = AppSection("whatsapp.communities", WHATSAPP)

  val FACEBOOK_REELS = AppSection("facebook.reels", FACEBOOK, WebPage.under("facebook.com", "/reel", "/reels"))
  val TIKTOK_VIDEOS = AppSection("tiktok.videos", TIKTOK)
  val SNAPCHAT_STORIES = AppSection("snapchat.stories", SNAPCHAT)
  val SNAPCHAT_SPOTLIGHT = AppSection("snapchat.spotlight", SNAPCHAT, WebPage.under("snapchat.com", "/spotlight"))
  /** Its Following tab stays. The website's address is the same for both. */
  val X_FOR_YOU = AppSection("x.for_you", X)
  val PINTEREST_HOME = AppSection("pinterest.home", PINTEREST, WebPage.home("pinterest.com"))

  /** In the order the page shows them. */
  val all: List<AppSection> = listOf(
    INSTAGRAM_HOME, INSTAGRAM_STORIES, INSTAGRAM_EXPLORE, INSTAGRAM_REELS,
    YOUTUBE_HOME, YOUTUBE_SHORTS, YOUTUBE_SUBSCRIPTIONS, YOUTUBE_COMMENTS, YOUTUBE_WATCH_FEED,
    FACEBOOK_REELS, WHATSAPP_UPDATES, WHATSAPP_COMMUNITIES,
    TIKTOK_VIDEOS, SNAPCHAT_STORIES, SNAPCHAT_SPOTLIGHT, X_FOR_YOU, PINTEREST_HOME,
  )

  private val byId = all.associateBy { it.id }
  private val byPackage = all.flatMap { s -> s.app.packages.map { it to s } }.groupBy({ it.first }, { it.second })

  /** Null for one a newer version saved: it is kept as it is, and has no effect. */
  fun byId(id: String): AppSection? = byId[id]

  fun inApp(packageName: String): List<AppSection> = byPackage[packageName].orEmpty()

  /** The section whose page an address bar shows, if any. */
  fun atAddress(bar: CharSequence?): AppSection? {
    val address = Sites.parse(bar?.toString() ?: return null) ?: return null
    return all.firstOrNull { it.website?.matches(address) == true }
  }
}
