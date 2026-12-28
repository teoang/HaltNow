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
