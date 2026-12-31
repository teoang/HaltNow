package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.SectionMigration
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json

/** JSON storage format. Unknown keys are ignored so older builds can read newer files. */
object StateCodec {
  val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
  }

  fun encode(state: AppState): String = json.encodeToString(AppState.serializer(), state)
  fun decode(text: String): AppState = read(AppState.serializer(), text).withSplitLists()

  fun encodeUsage(ledger: UsageLedger): String = json.encodeToString(UsageLedger.serializer(), ledger)
  fun decodeUsage(text: String): UsageLedger = json.decodeFromString(UsageLedger.serializer(), text)

  fun encodeStats(log: StatsLog): String = json.encodeToString(StatsLog.serializer(), log)
  fun decodeStats(text: String): StatsLog = json.decodeFromString(StatsLog.serializer(), text)

  private val pretty = Json(json) { prettyPrint = true }
  fun encodeBackup(backup: Backup): String = pretty.encodeToString(Backup.serializer(), backup)
  fun decodeBackup(text: String): Backup = read(Backup.serializer(), text)

  private fun <T> read(serializer: DeserializationStrategy<T>, text: String): T =
    if (!SectionMigration.isNeeded(text)) json.decodeFromString(serializer, text)
    else json.decodeFromJsonElement(serializer, SectionMigration.migrate(json.parseToJsonElement(text)))
}

/**
 * Splits the waiting changes of older versions that held a whole list (times, places, the apps of
 * a category or of Dumbphone mode) or both limits of a rule, each part with the same countdown.
 */
internal fun AppState.withSplitLists(): AppState {
  if (pending.isEmpty()) return this
  // Nothing waiting: each part is worked out from what is in force.
  val inForce = copy(pending = emptyList())
  return copy(
    pending = pending.flatMap { p ->
      val old = p.change.profileId?.let(::profile)
      val parts = when (val c = p.change) {
        is SetWindows -> old?.let { ProfileDiff.windows(it.id, it.windows, c.windows) }.orEmpty()
        is SetPlaces -> old?.let { ProfileDiff.places(it.id, it.places, c.places, it.placeMode, c.mode) }.orEmpty()
        is SetAppRule, is SetCategoryRule -> c.split(inForce).takeIf { it != listOf(c) } ?: return@flatMap listOf(p)
        is SetDumbphoneAllowedApps -> {
          val before = settings.dumbphone.allowedApps ?: quickBlock?.allowed
          if (c.allowed == null || before == null) return@flatMap listOf(p)
          (c.allowed - before).map { SetDumbphoneApp(it, true, before) } +
            (settings.dumbphone.allowedApps.orEmpty() - c.allowed).map { SetDumbphoneApp(it, false, before) }
        }
        else -> return@flatMap listOf(p)
      }
      parts.mapIndexed { i, part -> p.copy(id = "${p.id}-$i", change = part) }
    },
  )
}
