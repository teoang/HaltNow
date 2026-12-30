package io.github.teoang.haltnow.diagnostics

import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.Json

/** One log of Diagnostic mode: a folder with its parts, see [LogFiles]. [lengthMs]: without the pauses. [bytes]: compressed. */
data class Recording(val dir: File, val startedAt: Long, val endedAt: Long, val lengthMs: Long, val bytes: Long)

/**
 * The files of the Diagnostic log: one an hour for the light one, deleted after [HOURS] hours,
 * and a folder for each recording. A recording can go on for days, so it's written in parts of
 * [partBytes]: past [FIRST_PARTS] + [LAST_PARTS] of them the ones in the middle go, because what
 * matters is how it started and what happened last. A part that is finished is compressed, to about
 * a tenth. Used on one thread at a time.
 */
internal class LogFiles(
  private val dir: File,
  private val partBytes: Long = 5_000_000,
  private val zone: () -> ZoneId = ZoneId::systemDefault,
) {

  private val light = File(dir, "light")
  private val recordings = File(dir, "recordings")
  private var recording: File? = null
  private var part = 0
  private var written = 0L
  /** The day of the last line of the recording: lines have only the time. */
  private var day: LocalDate? = null

  // ---- Light log ----

  /** Lines end with a new line. */
  fun appendLight(at: Long, text: String) {
    val file = File(light, name(hour(at)))
    if (!file.exists()) {
      light.mkdirs()
      deleteOld(at)
    }
    // Past its size it only says it's full: a log must never fill the phone.
    val size = file.length()
    if (size >= MAX_HOUR_BYTES) return
    file.appendText(if (size + text.length < MAX_HOUR_BYTES) text else "(full, nothing more is written for this hour)\n".padEnd((MAX_HOUR_BYTES - size).toInt()))
  }

  private fun hours() = light.listFiles().orEmpty().filter { hour(it) != null }.sortedBy { it.name }

  private fun deleteOld(now: Long) {
    val oldest = hour(now).minusHours(HOURS)
    hours().filter { hour(it)!! < oldest }.forEach(File::delete)
  }

  /** How much of it is written since [from]. */
  fun lightBytes(now: Long, from: Long): Long {
    deleteOld(now)
    return hoursSince(from).sumOf { file ->
      if (isCut(file, from)) lines(file, from).sumOf { it.toByteArray().size + 1L } else file.length()
    }
  }

  private fun hoursSince(from: Long): List<File> = name(hour(from)).let { first -> hours().filter { it.name >= first } }

  /** Whether [file] has something written before [from] too. */
  private fun isCut(file: File, from: Long) = file.name == name(hour(from))

  /** What is written starts with its time of day, and can go on in other lines. */
  private fun lines(file: File, from: Long): List<String> {
    val time = clock(from)
    return file.readLines().dropWhile { !TIME.matchesAt(it, 0) || it < time }
  }

  private fun lightSince(at: Long): String =
    hoursSince(at).joinToString("") { file -> (if (isCut(file, at)) lines(file, at) else file.readLines()).joinToString("") { "$it\n" } }

  // ---- Recordings ----

  /** Starts a recording with [header] and the light log of the last [BEFORE_MS]. */
  fun startRecording(at: Long, header: String) {
    val before = lightSince(at - BEFORE_MS)
    recording = File(recordings, "$at").apply { mkdirs() }
    part = 0
    written = 0
    day = null
    appendRecording(header)
    if (before.isNotEmpty()) appendRecording("\n==== before\n$before")
    appendRecording("\n==== recording\n")
  }

  /** Goes on with the recording started [at], after the phone or Android ended HaltNow. */
  fun resumeRecording(at: Long) {
    val dir = File(recordings, "$at").apply { mkdirs() }
    recording = dir
    day = null
    val last = parts(dir).lastOrNull()
    part = last?.let(::index) ?: 0
    // A compressed one is finished: the next line starts another.
    written = last?.let { if (it.extension == GZIP) partBytes else it.length() } ?: 0
  }

  /** Lines written [at], after the date if it's another day, or if HaltNow has just started again. */
  fun appendRecording(at: Long, text: String) {
    val now = day(at)
    appendRecording(if (now == day) text else "\n==== $now\n$text")
    day = now
  }

  private fun appendRecording(text: String) {
    val dir = recording ?: return
    if (written >= partBytes) {
      compress(File(dir, name(part)))
      part++
      written = 0
      val tooOld = part - LAST_PARTS
      if (tooOld >= FIRST_PARTS) parts(dir).filter { index(it) == tooOld }.forEach(File::delete)
    }
    val bytes = text.toByteArray()
    File(dir, name(part)).appendBytes(bytes)
    written += bytes.size
  }

  /** Without space for it, or ended halfway, the part stays as it is. */
  private fun compress(part: File) {
    if (!part.exists()) return
    val half = File(part.path + HALF)
    runCatching {
      GZIPOutputStream(half.outputStream()).use { out -> part.inputStream().use { it.copyTo(out) } }
      if (half.renameTo(File(part.path + ".$GZIP"))) part.delete()
    }.onFailure { half.delete() }
  }

  /** The names the user shows now, by what the log calls them ("profile 1"). Written in only when it's shared. */
  fun setNames(names: Map<String, String>) {
    recording?.let { File(it, NAMES).writeText(Json.encodeToString(names)) }
  }

  /** [length]: how long it was on, without the pauses. */
  fun stopRecording(at: Long, length: Long) {
    recording?.let {
      compress(File(it, name(part)))
      it.renameTo(File(recordings, "${it.name}-$at-$length"))
    }
    recording = null
    var total = 0L
    recordings().forEachIndexed { i, r ->
      total += r.bytes
      if (i > 0 && (i >= MAX_RECORDINGS || total > MAX_TOTAL_BYTES)) r.dir.deleteRecursively()
    }
  }

  /** Newest first, without the one going on. */
  fun recordings(): List<Recording> = recordings.listFiles { f -> f.isDirectory }.orEmpty().filter { it != recording }.mapNotNull { f ->
    val name = f.name.split('-').map { it.toLongOrNull() }
    val parts = parts(f)
    name[0]?.let { start ->
      val end = name.getOrNull(1) ?: parts.lastOrNull()?.lastModified() ?: start
      Recording(f, start, end, name.getOrNull(2) ?: (end - start), parts.sumOf(File::length))
    }
  }.sortedByDescending { it.startedAt }

  /** One file for each: HaltNow can end after compressing a part, and before deleting what it was. */
  private fun parts(dir: File) = dir.listFiles().orEmpty()
    .filter { PART.matches(it.name) }
    .sortedWith(compareBy(::index, { it.extension != GZIP }))
    .distinctBy(::index)

  private fun index(part: File) = part.name.substringBefore('.').toInt()

  private fun reader(part: File) = (if (part.extension == GZIP) GZIPInputStream(part.inputStream()) else part.inputStream()).bufferedReader()

  private fun name(part: Int) = "$part.txt"

  /** The version of HaltNow that wrote it: the first word of its first line, after the name. */
  fun version(r: Recording): String? = parts(r.dir).firstOrNull()?.let(::reader)?.use { it.readLine() }?.split(' ')?.takeIf { it[0] == "HaltNow" }?.getOrNull(1)

  fun delete(r: Recording) {
    r.dir.deleteRecursively()
  }

  fun deleteLight() {
    light.deleteRecursively()
  }

  fun deleteAll() {
    val going = recording
    deleteLight()
    recordings.listFiles().orEmpty().filter { it != going }.forEach(File::deleteRecursively)
  }

  // ---- To share ----

  fun writeRecording(r: Recording, out: OutputStream) {
    val names = runCatching { Json.decodeFromString<Map<String, String>>(File(r.dir, NAMES).readText()) }.getOrDefault(emptyMap()).filterValues { it.isNotBlank() }
    val named = { line: String -> if (names.isEmpty()) line else ALIAS.replace(line) { m -> names[m.value]?.let { "${m.value} “$it”" } ?: m.value } }
    write(parts(r.dir), out, { reader(it).use { r -> r.readLines() } }, named) { before, file ->
      if (before != null && index(file) > index(before) + 1) "\n==== the middle was too long and isn't here\n" else ""
    }
  }

  /** Only what was written since [from]. */
  fun writeLight(now: Long, from: Long, header: String, out: OutputStream) {
    deleteOld(now)
    out.write("$header\n\n".toByteArray())
    write(hoursSince(from), out, { if (isCut(it, from)) lines(it, from) else it.readLines() }, { it }) { before, file ->
      val day = hour(file)!!.toLocalDate()
      if (before == null || hour(before)!!.toLocalDate() != day) "\n==== $day\n" else ""
    }
  }

  /** The warnings first, all together: they say where to look. [named] puts in the names shown. */
  private fun write(files: List<File>, out: OutputStream, read: (File) -> List<String>, named: (String) -> String, title: (File?, File) -> String) {
    val warnings = LinkedHashMap<String, MutableList<String>>()
    var day = ""
    for (file in files) {
      hour(file)?.let { day = "${it.toLocalDate()}" }
      read(file).forEach { line ->
        DAY.matchEntire(line)?.let { day = it.groupValues[1] }
        if (line.startsWith(WARNING, TIME_LENGTH)) warnings.getOrPut(line.substring(TIME_LENGTH + WARNING.length).trim()) { ArrayList() } += "$day ${line.take(TIME_LENGTH - 1)}".trim()
      }
    }
    out.write((if (warnings.isEmpty()) "==== no warnings\n" else "==== warnings\n").toByteArray())
    for ((text, times) in warnings.entries.take(MAX_WARNINGS)) {
      out.write("${times.first()} ${named(text)}${if (times.size > 1) " (${times.size} times, last ${times.last()})" else ""}\n".toByteArray())
    }
    out.write("\n".toByteArray())
    var before: File? = null
    for (file in files) {
      out.write(title(before, file).toByteArray())
      read(file).forEach { out.write("${named(it)}\n".toByteArray()) }
      before = file
    }
  }

  fun day(at: Long): LocalDate = hour(at).toLocalDate()

  private fun hour(at: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone()).truncatedTo(ChronoUnit.HOURS)

  private fun hour(file: File): LocalDateTime? = runCatching { LocalDateTime.parse(file.nameWithoutExtension, HOUR) }.getOrNull()

  private fun name(hour: LocalDateTime) = "${HOUR.format(hour)}.txt"

  fun clock(at: Long): String = CLOCK.format(Instant.ofEpochMilli(at).atZone(zone()))

  companion object {
    private val TIME = Regex("""\d\d:\d\d:\d\d\.""")
    private val DAY = Regex("""==== (\d{4}-\d\d-\d\d)""")
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private const val TIME_LENGTH = "HH:mm:ss.SSS ".length
    private val HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH")
    private val ALIAS = Regex("""\b(profile|place|website) \d+\b""")
    private const val NAMES = "names.json"
    private const val GZIP = "gz"
    private const val HALF = ".half"
    private val PART = Regex("""\d+\.txt(\.$GZIP)?""")
    const val HOURS = 48L
    const val BEFORE_MS = 10 * 60_000L
    const val MAX_RECORDINGS = 10
    const val FIRST_PARTS = 2
    const val LAST_PARTS = 48
    private const val MAX_TOTAL_BYTES = 100_000_000L
    private const val MAX_HOUR_BYTES = 500_000L
    private const val MAX_WARNINGS = 200
  }
}

/**
 * Notices something that happens again and again: an app blocked in a loop, a cover that flickers, a
 * Mode that goes on and off. Lines that differ only in their numbers are the same.
 */
internal class Repeats {
  private val times = HashMap<String, ArrayDeque<Long>>()

  /** The warning to write, once each [TIMES] times in [WITHIN_MS]. */
  fun add(at: Long, text: String): String? {
    val line = text.lineSequence().first()
    if (NORMAL.containsMatchIn(line)) return null
    if (times.size > MAX_KNOWN) times.clear()
    val seen = times.getOrPut(NUMBER.replace(line, "#")) { ArrayDeque() }
    seen += at
    while (seen.first() < at - WITHIN_MS) seen.removeFirst()
    if (seen.size < TIMES) return null
    seen.clear()
    return "$TIMES times in ${WITHIN_MS / 1_000} s: $line"
  }

  private companion object {
    const val TIMES = 6
    const val WITHIN_MS = 10_000L
    const val MAX_KNOWN = 500
    val NUMBER = Regex("""\d+""")

    /**
     * What comes many times when all is well: the locations of a GPS check, and no app on screen
     * between two. A section hidden again and again is told by its covers already.
     */
    val NORMAL = Regex("""^(place location from \S+, within |app on screen: \[\]|sections hidden )""")
  }
}
