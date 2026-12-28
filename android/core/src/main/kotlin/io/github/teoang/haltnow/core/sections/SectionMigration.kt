package io.github.teoang.haltnow.core.sections

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Reads what versions up to 0.2.19 saved, when each section was an on/off option of the profile.
 * It works on the JSON, before decoding, so it also reaches the profiles inside waiting changes
 * and backups, and nothing else has to know the old names.
 */
internal object SectionMigration {

  private class Legacy(val key: String, val option: String, val section: AppSection, val exception: SectionException? = null)

  private val legacy = listOf(
    Legacy("blockYouTubeHome", "BLOCK_YOUTUBE_HOME", SectionCatalog.YOUTUBE_HOME),
    Legacy("blockShorts", "BLOCK_SHORTS", SectionCatalog.YOUTUBE_SHORTS),
    Legacy("blockYouTubeSubscriptions", "BLOCK_YOUTUBE_SUBSCRIPTIONS", SectionCatalog.YOUTUBE_SUBSCRIPTIONS),
    Legacy("blockYouTubeComments", "BLOCK_YOUTUBE_COMMENTS", SectionCatalog.YOUTUBE_COMMENTS),
    Legacy("blockYouTubeWatchFeed", "BLOCK_YOUTUBE_WATCH_FEED", SectionCatalog.YOUTUBE_WATCH_FEED),
    Legacy("blockInstagramHome", "BLOCK_INSTAGRAM_HOME", SectionCatalog.INSTAGRAM_HOME),
    Legacy("allowInstagramFollowing", "ALLOW_INSTAGRAM_FOLLOWING", SectionCatalog.INSTAGRAM_HOME, SectionCatalog.FOLLOWING),
    Legacy("blockInstagramStories", "BLOCK_INSTAGRAM_STORIES", SectionCatalog.INSTAGRAM_STORIES),
    Legacy("blockInstagramExplore", "BLOCK_INSTAGRAM_EXPLORE", SectionCatalog.INSTAGRAM_EXPLORE),
    Legacy("blockReels", "BLOCK_REELS", SectionCatalog.INSTAGRAM_REELS),
    Legacy("allowReelsInMessages", "ALLOW_REELS_IN_MESSAGES", SectionCatalog.INSTAGRAM_REELS, SectionCatalog.IN_MESSAGES),
    Legacy("blockWhatsAppUpdates", "BLOCK_WHATSAPP_UPDATES", SectionCatalog.WHATSAPP_UPDATES),
    Legacy("blockWhatsAppCommunities", "BLOCK_WHATSAPP_COMMUNITIES", SectionCatalog.WHATSAPP_COMMUNITIES),
  )
  private val byKey = legacy.associateBy { it.key }
  private val byOption = legacy.associateBy { it.option }

  /** Unblocks were named after the option, without its "BLOCK_". */
  private val targets = legacy.filter { it.exception == null }
    .associate { "section/${it.option.removePrefix("BLOCK_")}" to "section/${it.section.id}" }

  private val markers = Regex((byKey.keys + byOption.keys + targets.keys).joinToString("|", "\"(?:", ")\""))

  /** Whether [text] has anything to convert: what this version saves never does. */
  fun isNeeded(text: String): Boolean = markers.containsMatchIn(text)

  fun migrate(e: JsonElement): JsonElement = when (e) {
    is JsonArray -> JsonArray(e.map(::migrate))
    is JsonObject -> migrateObject(JsonObject(e.mapValues { (_, v) -> migrate(v) }))
    else -> e
  }

  private fun migrateObject(o: JsonObject): JsonObject {
    val change = (o["option"] as? JsonPrimitive)?.contentOrNull?.let(byOption::get)
    val options = o["options"] as? JsonObject
    return when {
      change != null && o["type"].text() == "option" -> migrateChange(o, change)
      options != null && options.keys.any { it in byKey } -> migrateProfile(o, options)
      o["unblocked"] is JsonObject ->
        JsonObject(o + ("unblocked" to JsonObject((o["unblocked"] as JsonObject).mapKeys { (k, _) -> targets[k] ?: k })))
      o["type"].text() == "unblock" ->
        targets[o["target"].text()]?.let { JsonObject(o + ("target" to JsonPrimitive(it))) } ?: o
      else -> o
    }
  }

  private fun migrateChange(o: JsonObject, l: Legacy): JsonObject = JsonObject(
    buildMap {
      putAll(o - "option")
      put("type", JsonPrimitive(if (l.exception == null) "section" else "section_exception"))
      put("section", JsonPrimitive(l.section.id))
      l.exception?.let { put("exception", JsonPrimitive(it.id)) }
    },
  )

  private fun migrateProfile(profile: JsonObject, options: JsonObject): JsonObject {
    val on = legacy.filter { (options[it.key] as? JsonPrimitive)?.booleanOrNull == true }
    val rules = on.filter { it.exception == null }.associate { block ->
      val exceptions = on.filter { it.section == block.section }.mapNotNull { it.exception?.id }
      block.section.id to JsonObject(mapOf("exceptions" to JsonArray(exceptions.map(::JsonPrimitive))))
    }
    val saved = profile["sections"] as? JsonObject ?: JsonObject(emptyMap())
    return JsonObject(profile + mapOf("options" to JsonObject(options - byKey.keys), "sections" to JsonObject(rules + saved)))
  }

  private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
}
