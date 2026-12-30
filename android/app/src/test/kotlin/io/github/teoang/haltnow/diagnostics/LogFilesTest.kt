package io.github.teoang.haltnow.diagnostics

import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogFilesTest {
  @get:Rule val tmp = TemporaryFolder()

  private val noon = Instant.parse("2026-03-10T12:00:00Z").toEpochMilli()
  private val minute = 60_000L
  private val day = 24 * 60 * minute

  private fun files() = LogFiles(tmp.root, partBytes = 1_000) { ZoneOffset.UTC }
  private fun LogFiles.shared(r: Recording) = ByteArrayOutputStream().also { writeRecording(r, it) }.toString()
  private fun LogFiles.add(text: String) = appendRecording(noon, text)
  private fun LogFiles.sharedLight(now: Long, since: Long) = ByteArrayOutputStream().also { writeLight(now, now - since, "", it) }.toString()
  private fun LogFiles.light(at: Long, text: String) = appendLight(at, "${clock(at)} $text\n")

  @Test fun `the light log keeps 48 hours, also when nothing more is written`() {
    val f = files()
    val hour = 60 * minute
    f.light(noon, "first")
    f.light(noon + 2 * hour, "second")
    f.light(noon + 49 * hour, "third")
    fun all(now: Long) = f.sharedLight(now, 2 * day)
    val now = all(noon + 49 * hour)
    assertFalse("first" in now)
    assertTrue("second" in now && "third" in now)
    assertFalse("second" in all(noon + 51 * hour))
    assertEquals(0, f.lightBytes(noon + 5 * day, noon + 3 * day))
  }

  @Test fun `only the last part of the light log can be shared`() {
    val f = files()
    f.light(noon - 70 * minute, "too old")
    f.light(noon - 50 * minute, "one\nwith more lines")
    f.light(noon - 5 * minute, "two")
    val hour = f.sharedLight(noon, 60 * minute)
    assertFalse("too old" in hour)
    assertTrue("one\nwith more lines" in hour && "two" in hour)
    assertFalse("more lines" in f.sharedLight(noon, 10 * minute))
    assertEquals("11:55:00.000 two\n".length.toLong(), f.lightBytes(noon, noon - 10 * minute))
    assertEquals(0, f.lightBytes(noon, noon - 1 * minute))
  }

  @Test fun `only the names shown at the end are in what is shared`() {
    val f = files()
    f.startRecording(noon, "header\n")
    f.setNames(mapOf("profile 1" to "Work", "place 1" to "Home"))
    f.add("12:00:01.000 WARNING  profile 1 did not obey\n12:00:02.000 rules    profile 1, profile 11, place 1, website 1\n")
    f.setNames(mapOf("profile 1" to "Work", "website 1" to ""))
    f.stopRecording(noon + minute, minute)
    f.setNames(emptyMap())
    val text = f.shared(f.recordings().single())
    assertTrue("profile 1 “Work”, profile 11, place 1, website 1\n" in text)
    assertTrue("12:00:01.000 profile 1 “Work” did not obey" in text.substringBefore("header"))
    assertFalse("Home" in text)
  }

  @Test fun `a recording starts with the last minutes of the light log`() {
    val f = files()
    f.light(noon - 11 * minute, "too old\nwith more lines")
    f.light(noon - 9 * minute, "also before")
    f.light(noon - 2 * minute, "just before")
    f.startRecording(noon, "header\n")
    f.add("during\n")
    f.stopRecording(noon + minute, minute)
    f.add("after\n")
    val r = f.recordings().single()
    assertEquals(noon to noon + minute, r.startedAt to r.endedAt)
    val text = f.shared(r)
    assertTrue(listOf("header", "also before", "just before", "during").all { it in text })
    assertFalse("too old" in text || "more lines" in text || "after" in text)
  }

  @Test fun `a recording goes on after a restart`() {
    files().run { startRecording(noon, "header\n"); add("before\n"); assertTrue(recordings().isEmpty()) }
    val f = files()
    // Not going on yet, it's one the phone cut short.
    assertEquals(noon, f.recordings().single().startedAt)
    f.resumeRecording(noon)
    f.add("later\n")
    f.stopRecording(noon + minute, minute)
    val text = f.shared(f.recordings().single())
    assertTrue(listOf("header", "before", "later").all { it in text })
  }

  @Test fun `after a pause it is still the same log, and each one can be deleted`() {
    val f = files()
    f.startRecording(noon, "HaltNow 1.2.3 (4) from a file\nheader\n")
    // HaltNow ended while it was paused.
    val again = files().apply { resumeRecording(noon) }
    assertTrue(again.recordings().isEmpty())
    again.add("later\n")
    again.stopRecording(noon + 60 * minute, 2 * minute)
    val r = again.recordings().single()
    assertEquals(2 * minute, r.lengthMs)
    assertEquals("1.2.3", again.version(r))
    assertTrue("header" in again.shared(r) && "later" in again.shared(r))
    again.startRecording(noon + 90 * minute, "other\n")
    again.stopRecording(noon + 91 * minute, minute)
    again.delete(r)
    assertEquals(noon + 90 * minute, again.recordings().single().startedAt)
  }

  @Test fun `a long recording keeps its start and its end`() {
    val f = files()
    f.startRecording(noon, "header\n")
    repeat(800) { f.add("line $it ${"x".repeat(100)}\n") }
    f.stopRecording(noon + minute, minute)
    val r = f.recordings().single()
    assertEquals(LogFiles.FIRST_PARTS + LogFiles.LAST_PARTS, r.dir.listFiles()!!.size)
    val text = f.shared(r)
    assertTrue(listOf("header", "line 0 ", "line 799 ", "the middle was too long").all { it in text })
    assertFalse("line 60 " in text)
  }

  @Test fun `parts are compressed, and nothing is lost if HaltNow ends meanwhile`() {
    fun add(f: LogFiles, lines: IntRange) = lines.forEach { f.add("line $it ${"x".repeat(100)}\n") }
    files().run { startRecording(noon, "header\n"); add(this, 0 until 25) }
    val dir = File(tmp.root, "recordings/$noon")
    assertEquals(setOf("0.txt.gz", "1.txt.gz", "2.txt"), dir.list()!!.toSet())
    // Compressed but not deleted yet, and halfway through another.
    File(dir, "1.txt").writeText("twice\n")
    File(dir, "2.txt.half").writeText("half\n")
    val f = files()
    f.resumeRecording(noon)
    add(f, 25 until 40)
    f.stopRecording(noon + minute, minute)
    val r = f.recordings().single()
    val lines = f.shared(r).lines()
    assertEquals((0 until 40).toList(), lines.filter { it.startsWith("line ") }.map { it.split(' ')[1].toInt() })
    assertFalse("twice" in lines || "half" in lines)
    assertTrue(r.bytes < 1_500)
  }

  @Test fun `warnings are gathered at the top`() {
    val f = files()
    f.startRecording(noon, "header\n")
    f.add("12:00:01.000 WARNING  Home did not work\n12:00:02.000 app      in front\n")
    f.appendRecording(noon + day, "12:00:03.000 WARNING  Home did not work\n")
    f.stopRecording(noon + minute, minute)
    val top = f.shared(f.recordings().single()).substringBefore("header")
    assertEquals("==== warnings\n2026-03-10 12:00:01.000 Home did not work (2 times, last 2026-03-11 12:00:03.000)\n\n", top)
  }

  @Test fun `the same thing again and again is a warning`() {
    val r = Repeats()
    assertEquals(null, (0 until 5).firstNotNullOfOrNull { r.add(noon + it * 1_000, "block took $it ms") })
    assertEquals("6 times in 10 s: block took 9 ms", r.add(noon + 6_000, "block took 9 ms"))
    // Slowly, it's how things go.
    assertEquals(null, (0 until 20).firstNotNullOfOrNull { r.add(noon + it * 5_000, "app in front") })
  }

  @Test fun `a GPS check and apps opened one after the other aren't warnings`() {
    fun warning(everyMs: Long, lines: List<String>): String? {
      val r = Repeats()
      return lines.withIndex().firstNotNullOfOrNull { (i, l) -> r.add(noon + i * everyMs, l) }
    }
    assertEquals(null, warning(1_000, List(30) { "place location from gps, within ${40 - it} m" }))
    assertEquals(null, warning(700, List(6) { listOf("app on screen: []", "app on screen: [app${'a' + it}]") }.flatten()))
    assertEquals(null, warning(1_000, List(6) { "sections hidden app.section after $it ms" }))
    // What would tell a loop still does.
    assertEquals("6 times in 10 s: place check starts", warning(1_000, List(6) { "place check starts" }))
    assertEquals("6 times in 10 s: app on screen: [app]", warning(700, List(6) { listOf("app on screen: []", "app on screen: [app]") }.flatten()))
    assertEquals("6 times in 10 s: place location from gps not counted, 65 s old", warning(1_000, List(6) { "place location from gps not counted, ${60 + it} s old" }))
  }

  @Test fun `only the last recordings stay`() {
    val f = files()
    repeat(LogFiles.MAX_RECORDINGS + 2) { f.startRecording(noon + it * minute, ""); f.stopRecording(noon + it * minute + 1, minute) }
    assertEquals(LogFiles.MAX_RECORDINGS, f.recordings().size)
    assertEquals(noon + (LogFiles.MAX_RECORDINGS + 1) * minute, f.recordings().first().startedAt)
  }

  @Test fun `a full file stops growing`() {
    val f = files()
    val big = "x".repeat(150_000)
    repeat(5) { f.light(noon, big) }
    assertTrue(f.lightBytes(noon, noon - day) <= 500_100)
    assertTrue(File(tmp.root, "light").listFiles()!!.single().readText().trimEnd().endsWith("for this hour)"))
  }
}
