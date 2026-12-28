package io.github.teoang.haltnow.ui.sections

import android.content.Context
import androidx.annotation.StringRes
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.SectionException

/** What the sections of [SectionCatalog] are called, in one place for every screen. */
object SectionTexts {

  /** A switch in a profile's App sections: [title] and what it does. */
  data class Option(@param:StringRes val title: Int, @param:StringRes val description: Int)

  /** [label] is the section's own name, "YouTube Shorts". */
  private class Texts(@param:StringRes val label: Int, val option: Option, val exceptions: Map<SectionException, Option> = emptyMap())

  private val texts: Map<AppSection, Texts> = mapOf(
    SectionCatalog.YOUTUBE_HOME to Texts(
      R.string.youtube_home_label,
      Option(R.string.option_block_youtube_home, R.string.option_block_youtube_home_desc),
    ),
    SectionCatalog.YOUTUBE_SHORTS to Texts(
      R.string.shorts_label,
      Option(R.string.option_block_shorts, R.string.option_block_shorts_desc),
    ),
    SectionCatalog.YOUTUBE_SUBSCRIPTIONS to Texts(
      R.string.youtube_subscriptions_label,
      Option(R.string.option_block_youtube_subscriptions, R.string.option_block_youtube_subscriptions_desc),
    ),
    SectionCatalog.YOUTUBE_COMMENTS to Texts(
      R.string.youtube_comments_label,
      Option(R.string.option_block_youtube_comments, R.string.option_block_youtube_comments_desc),
    ),
    SectionCatalog.YOUTUBE_WATCH_FEED to Texts(
      R.string.youtube_watch_feed_label,
      Option(R.string.option_block_youtube_watch_feed, R.string.option_block_youtube_watch_feed_desc),
    ),
    SectionCatalog.INSTAGRAM_HOME to Texts(
      R.string.instagram_home_label,
      Option(R.string.option_block_instagram_home, R.string.option_block_instagram_home_desc),
      mapOf(
        SectionCatalog.FOLLOWING to
          Option(R.string.option_allow_instagram_following, R.string.option_allow_instagram_following_desc),
      ),
    ),
    SectionCatalog.INSTAGRAM_STORIES to Texts(
      R.string.instagram_stories_label,
      Option(R.string.option_block_instagram_stories, R.string.option_block_instagram_stories_desc),
    ),
    SectionCatalog.INSTAGRAM_EXPLORE to Texts(
      R.string.instagram_explore_label,
      Option(R.string.option_block_instagram_explore, R.string.option_block_instagram_explore_desc),
    ),
    SectionCatalog.INSTAGRAM_REELS to Texts(
      R.string.reels_label,
      Option(R.string.option_block_reels, R.string.option_block_reels_desc),
      mapOf(
        SectionCatalog.IN_MESSAGES to
          Option(R.string.option_allow_reels_in_messages, R.string.option_allow_reels_in_messages_desc),
      ),
    ),
    SectionCatalog.WHATSAPP_UPDATES to Texts(
      R.string.whatsapp_updates_label,
      Option(R.string.option_block_whatsapp_updates, R.string.option_block_whatsapp_updates_desc),
    ),
    SectionCatalog.WHATSAPP_COMMUNITIES to Texts(
      R.string.whatsapp_communities_label,
      Option(R.string.option_block_whatsapp_communities, R.string.option_block_whatsapp_communities_desc),
    ),
    SectionCatalog.FACEBOOK_REELS to Texts(
      R.string.facebook_reels_label,
      Option(R.string.option_block_facebook_reels, R.string.option_block_facebook_reels_desc),
    ),
    SectionCatalog.TIKTOK_VIDEOS to Texts(
      R.string.tiktok_videos_label,
      Option(R.string.option_block_tiktok_videos, R.string.option_block_tiktok_videos_desc),
    ),
    SectionCatalog.SNAPCHAT_STORIES to Texts(
      R.string.snapchat_stories_label,
      Option(R.string.option_block_snapchat_stories, R.string.option_block_snapchat_stories_desc),
    ),
    SectionCatalog.SNAPCHAT_SPOTLIGHT to Texts(
      R.string.snapchat_spotlight_label,
      Option(R.string.option_block_snapchat_spotlight, R.string.option_block_snapchat_spotlight_desc),
    ),
    SectionCatalog.X_FOR_YOU to Texts(
      R.string.x_for_you_label,
      Option(R.string.option_block_x_for_you, R.string.option_block_x_for_you_desc),
    ),
    SectionCatalog.PINTEREST_HOME to Texts(
      R.string.pinterest_home_label,
      Option(R.string.option_block_pinterest_home, R.string.option_block_pinterest_home_desc),
    ),
  )

  fun option(s: AppSection): Option = texts.getValue(s).option

  fun option(s: AppSection, e: SectionException): Option = texts.getValue(s).exceptions.getValue(e)

  /** "YouTube Shorts". [id] itself for a section only a newer version knows. */
  fun label(context: Context, id: String): String =
    SectionCatalog.byId(id)?.let { context.getString(texts.getValue(it).label) } ?: id

  /** "Block YouTube Shorts", or with [exception] "Allow Reels sent in messages". */
  fun optionTitle(context: Context, id: String, exception: String? = null): String {
    val section = SectionCatalog.byId(id) ?: return id
    if (exception == null) return context.getString(option(section).title)
    val e = section.exceptions.find { it.id == exception } ?: return exception
    return context.getString(option(section, e).title)
  }
}
