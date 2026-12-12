package io.github.teoang.haltnow.core

import kotlinx.serialization.Serializable

/** The pages of a profile's Do Not Disturb settings, as Android's mode settings group them (#64). */
enum class DndPage { PEOPLE, APPS, OTHER, DISPLAY, FILTERED }

/**
 * One setting of a profile's Do Not Disturb mode (#64). Every value is an Int: a switch is 0 or 1,
 * a choice is its index ([Senders], [Conversations]). [default] is Android's value for a new mode,
 * read from an app mode created without a policy (API 37).
 */
@Serializable
enum class DndKey(val page: DndPage, val kind: Kind, val default: Int) {
  // Display settings: device effects.
  GRAYSCALE(DndPage.DISPLAY, Kind.RESTRICT, 0),
  KEEP_SCREEN_DARK(DndPage.DISPLAY, Kind.RESTRICT, 0),
  DIM_WALLPAPER(DndPage.DISPLAY, Kind.RESTRICT, 0),
  DARK_THEME(DndPage.DISPLAY, Kind.RESTRICT, 0),

  // Display options for filtered notifications: 1 hides.
  HIDE_PEEK(DndPage.FILTERED, Kind.RESTRICT, 1),
  HIDE_STATUS_BAR(DndPage.FILTERED, Kind.RESTRICT, 0),
  HIDE_BADGES(DndPage.FILTERED, Kind.RESTRICT, 0),
  HIDE_NOTIFICATION_LIST(DndPage.FILTERED, Kind.RESTRICT, 0),
  HIDE_AMBIENT(DndPage.FILTERED, Kind.RESTRICT, 1),
  HIDE_FULL_SCREEN(DndPage.FILTERED, Kind.RESTRICT, 1),

  // People.
  CONVERSATIONS(DndPage.PEOPLE, Kind.CHOICE, Conversations.PRIORITY),
  CALLS(DndPage.PEOPLE, Kind.CHOICE, Senders.STARRED),
  REPEAT_CALLERS(DndPage.PEOPLE, Kind.ALLOW, 1),
  MESSAGES(DndPage.PEOPLE, Kind.CHOICE, Senders.STARRED),

  // Apps.
  PRIORITY_APPS(DndPage.APPS, Kind.ALLOW, 1),

  // Alarms & other interruptions.
  ALARMS(DndPage.OTHER, Kind.ALLOW, 1),
  MEDIA(DndPage.OTHER, Kind.ALLOW, 1),
  TOUCH_SOUNDS(DndPage.OTHER, Kind.ALLOW, 0),
  REMINDERS(DndPage.OTHER, Kind.ALLOW, 0),
  EVENTS(DndPage.OTHER, Kind.ALLOW, 0),
  ;

  /** RESTRICT: 1 blocks more. ALLOW: 1 lets more through. CHOICE: a higher index blocks more. */
  enum class Kind { RESTRICT, ALLOW, CHOICE }

  /** How much [value] blocks: a change to a lower strictness loosens. */
  fun strictness(value: Int): Int = when (kind) {
    Kind.RESTRICT, Kind.CHOICE -> value
    Kind.ALLOW -> 1 - value
  }
}

/** Who can call or message, from the most open to the strictest. */
object Senders {
  const val ANYONE = 0
  const val CONTACTS = 1
  const val STARRED = 2
  const val NOBODY = 3
  val all = listOf(ANYONE, CONTACTS, STARRED, NOBODY)
}

/** Which conversations can interrupt, from the most open to the strictest. */
object Conversations {
  const val ALL = 0
  const val PRIORITY = 1
  const val NONE = 2
  val all = listOf(ALL, PRIORITY, NONE)
}

/** A Do Not Disturb setting of these options; only values that differ from Android's are stored. */
fun ProfileOptions.dnd(k: DndKey): Int = dndSettings[k] ?: k.default

fun ProfileOptions.withDnd(k: DndKey, value: Int): ProfileOptions =
  copy(dndSettings = if (value == k.default) dndSettings - k else dndSettings + (k to value))

/** Every Do Not Disturb setting, defaults included. */
fun ProfileOptions.allDnd(): Map<DndKey, Int> = DndKey.entries.associateWith { dnd(it) }
