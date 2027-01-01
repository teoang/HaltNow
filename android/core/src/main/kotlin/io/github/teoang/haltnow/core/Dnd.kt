package io.github.teoang.haltnow.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Settings of a profile's Do Not Disturb mode (#64, #66). Every value is an Int
 * (0 = off, 1 = on). HaltNow controls whether notifications are allowed at all and the mode's
 * display effects; when notifications are filtered, Android's defaults apply.
 */
@Serializable
enum class DndKey(val default: Int = 0, private val allows: Boolean = false) {
  ALLOW_ALL_NOTIFICATIONS(allows = true),
  GRAYSCALE,
  KEEP_SCREEN_DARK,
  DIM_WALLPAPER,
  DARK_THEME,
  /** With [GRAYSCALE], the colors come back during calls. Not a setting of Android's Mode: [DndRules] does it. */
  GRAYSCALE_EXCEPT_CALLS(allows = true),
  ;

  /**
   * How much [value] restricts: turning a display effect off (1 -> 0), or allowing all
   * notifications or the colors during calls (0 -> 1), loosens and waits for the delay.
   */
  fun strictness(value: Int): Int = if (allows) 1 - value else value
}

/**
 * Serializes [ProfileOptions.dndSettings] while ignoring keys removed in older versions (#66),
 * so saved states and backups from earlier builds decode cleanly.
 */
object DndSettingsSerializer : KSerializer<Map<DndKey, Int>> {
  private val raw = MapSerializer(String.serializer(), Int.serializer())
  override val descriptor: SerialDescriptor = raw.descriptor

  override fun serialize(encoder: Encoder, value: Map<DndKey, Int>) {
    raw.serialize(encoder, value.mapKeys { it.key.name })
  }

  override fun deserialize(decoder: Decoder): Map<DndKey, Int> =
    raw.deserialize(decoder).mapNotNull { (name, v) ->
      DndKey.entries.firstOrNull { it.name == name }?.let { it to v }
    }.toMap()
}

/** A Do Not Disturb setting of these options; only values that differ from Android's are stored. */
fun ProfileOptions.dnd(k: DndKey): Int = dndSettings[k] ?: k.default

fun ProfileOptions.withDnd(k: DndKey, value: Int): ProfileOptions =
  copy(dndSettings = if (value == k.default) dndSettings - k else dndSettings + (k to value))

/** Every Do Not Disturb setting, defaults included. */
fun ProfileOptions.allDnd(): Map<DndKey, Int> = DndKey.entries.associateWith { dnd(it) }
