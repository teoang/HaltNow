package io.github.teoang.haltnow.core

import kotlinx.serialization.json.Json

/** JSON storage format. Unknown keys are ignored so older builds can read newer files. */
object StateCodec {
  val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
  }

  fun encode(state: AppState): String = json.encodeToString(AppState.serializer(), state)
  fun decode(text: String): AppState = json.decodeFromString(AppState.serializer(), text).withSplitLists()

  fun encodeUsage(ledger: UsageLedger): String = json.encodeToString(UsageLedger.serializer(), ledger)
  fun decodeUsage(text: String): UsageLedger = json.decodeFromString(UsageLedger.serializer(), text)

  fun encodeStats(log: StatsLog): String = json.encodeToString(StatsLog.serializer(), log)
  fun decodeStats(text: String): StatsLog = json.decodeFromString(StatsLog.serializer(), text)

  private val pretty = Json(json) { prettyPrint = true }
  fun encodeBackup(backup: Backup): String = pretty.encodeToString(Backup.serializer(), backup)
  fun decodeBackup(text: String): Backup = json.decodeFromString(Backup.serializer(), text)
}
