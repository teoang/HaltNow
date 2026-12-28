package io.github.teoang.haltnow.diagnostics

import android.os.Process
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** The tag of the lines gathered at the top of what is shared. */
const val WARNING = "WARNING"

/** A thread that never makes others wait: not for it to start, nor for the CPU. An error there doesn't end the process. */
internal fun background(name: String): ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { work ->
  Thread({
    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
    work.run()
  }, name)
}

/** What the panel of Diagnostic mode shows, from the top. */
enum class PanelRow(val title: String) { APP("App"), RULE("Rule"), DID("Did"), MODES("Modes") }

/**
 * Writes down what HaltNow sees, decides and does, to find out why something went wrong. Off unless
 * the user turns it on, and it never leaves the phone unless the user shares it ([Diagnostics]).
 *
 * What may go in it: names of apps, times, and what comes from [io.github.teoang.haltnow.core.DiagnosticText].
 * Never an address, a text on the screen, a notification, a location, or the name of a profile or place.
 *
 * It only writes down: on or off, HaltNow must block the same things in the same moment. Nothing may
 * read [isOn] or [isRecording] to do something else, and what takes time goes after the block or on
 * another thread.
 *
 * Any thread. While off a call costs one read, and while on only a line in memory: files are written
 * on their own thread, so what is being looked into keeps its timing.
 */
object DiagnosticLog {

  /** The light log or a recording is on: [log] writes. */
  @Volatile var isOn = false
    private set

  /** A recording is on: [detail] writes too. */
  @Volatile var isRecording = false
    private set

  @Volatile private var lightOn = false
  @Volatile private var hasStarted = false
  /** Only on [writer]. Opened when they are first needed. */
  private var files: LogFiles? = null
  private var openFiles: () -> LogFiles? = { null }

  private class Line(val at: Long, val tag: String, val text: String, val light: Boolean)

  private val repeats = Repeats()

  private val waiting = ArrayList<Line>()
  private var flushSoon = false

  private val writer = background("DiagnosticLog")

  /** What happens once in a while: a block, a Mode, a card closed. No text, no line. [at]: when, if it's written later. */
  inline fun log(tag: String, at: Long = 0, text: () -> String?) {
    if (isOn) runCatching(text).getOrNull()?.let { add(tag, it, light = true, at) }
  }

  /** What happens all the time, only while recording. */
  inline fun detail(tag: String, at: Long = 0, text: () -> String?) {
    if (isRecording) runCatching(text).getOrNull()?.let { add(tag, it, light = false, at) }
  }

  /** Something that shouldn't happen. Also gathered at the top of the file when it's shared. */
  inline fun warn(text: () -> String?) = log(WARNING, text = text)

  /** What the panel on the screen says now, see [DiagnosticPanel]. */
  inline fun panel(row: PanelRow, text: () -> String) {
    if (isRecording) runCatching(text).getOrNull()?.let { show(row, it) }
  }

  @PublishedApi internal fun show(row: PanelRow, text: String) {
    panel[row] = text
  }

  internal val panel = ConcurrentHashMap<PanelRow, String>()

  /** Without its message, which can hold anything. */
  fun error(where: String, e: Throwable) = log("error") {
    val causes = generateSequence(e) { it.cause }.take(3)
    "$where: " + causes.joinToString(" caused by ") { c ->
      c.javaClass.name + c.stackTrace.take(8).joinToString("") { "\n    at ${it.className}.${it.methodName}:${it.lineNumber}" }
    }
  }

  @PublishedApi internal fun add(tag: String, text: String, light: Boolean, at: Long) {
    val line = Line(if (at > 0) at else System.currentTimeMillis(), tag, text, light)
    synchronized(waiting) {
      // Where it belongs, if it happened before what is there already.
      val i = if (at > 0) waiting.indexOfLast { it.at < at } + 1 else waiting.size
      // Only if files can't be written for long: a log must never fill the memory either.
      if (waiting.size >= MAX_WAITING) waiting.clear()
      waiting.add(minOf(i, waiting.size), line)
      if (flushSoon) return
      flushSoon = true
    }
    // While HaltNow starts, reading and writing files would slow down its first check: [Diagnostics] opens them after it.
    writer.schedule(::flush, if (hasStarted) FLUSH_MS else FIRST_FLUSH_MS, TimeUnit.MILLISECONDS)
  }

  /** Only on [writer]. */
  private fun flush() {
    val lines = synchronized(waiting) {
      flushSoon = false
      ArrayList(waiting).also { waiting.clear() }
    }.flatMap { listOfNotNull(it, repeated(it)) }
    val f = opened() ?: return
    if (lines.isEmpty()) return
    runCatching {
      fun text(l: Line) = "${f.clock(l.at)} ${l.tag.padEnd(8)} ${l.text}\n"
      if (lightOn) lines.filter { it.light }.takeIf { it.isNotEmpty() }?.let { f.appendLight(it.first().at, it.joinToString("", transform = ::text)) }
      // A line of each day under its own date.
      if (isRecording) for (day in lines.groupBy { f.day(it.at) }.values) f.appendRecording(day.first().at, day.joinToString("", transform = ::text))
    }
  }

  /** Notifications come many at a time: that is not a problem. */
  private fun repeated(l: Line): Line? =
    if (!l.light || l.tag == WARNING || l.tag == "notif") null
    else repeats.add(l.at, "${l.tag} ${l.text}")?.let { Line(l.at, WARNING, it, light = true) }

  /** The process is about to end: waits a moment for what is still in memory. HaltNow comes back with an alarm set before. */
  fun flushNow() {
    if (!isOn) return
    val done = CountDownLatch(1)
    writer.execute { flush(); done.countDown() }
    done.await(CRASH_WAIT_MS, TimeUnit.MILLISECONDS)
  }

  // ---- For [Diagnostics] ----

  /** When HaltNow starts. [recordingAt]: goes on with the recording started then, unless it's paused. Touches no file yet. */
  internal fun open(light: Boolean, recordingAt: Long?, isPaused: Boolean, dir: () -> File) {
    openFiles = { LogFiles(dir()).also { f -> recordingAt?.let(f::resumeRecording) } }
    isRecording = recordingAt != null && !isPaused
    setLight(light)
  }

  /** Only on [writer]. */
  private fun opened(): LogFiles? = files ?: runCatching(openFiles).getOrNull()?.also {
    files = it
    hasStarted = true
  }

  internal fun setLight(on: Boolean) {
    lightOn = on
    isOn = on || isRecording
  }

  /** [header] is read on the log's own thread. */
  internal fun startRecording(at: Long, header: () -> String) = onFiles {
    panel.clear()
    it.startRecording(at, header())
    isRecording = true
    isOn = true
  }

  /** Goes on with the recording started [at], after a pause. */
  internal fun resumeRecording(at: Long) {
    fun on() {
      isRecording = true
      isOn = true
    }
    on()
    // Again: a pause just before is still waiting to be done.
    onFiles { it.resumeRecording(at); on() }
  }

  internal fun pauseRecording() = onFiles {
    isRecording = false
    isOn = lightOn
    panel.clear()
  }

  internal fun stopRecording(at: Long, length: Long, then: () -> Unit) = onFiles {
    isRecording = false
    isOn = lightOn
    it.stopRecording(at, length)
    then()
  }

  /** Runs [block] with the files, after everything written until now. */
  internal fun onFiles(block: (LogFiles) -> Unit) {
    writer.execute {
      flush()
      opened()?.let { runCatching { block(it) } }
    }
  }

  private const val FLUSH_MS = 1_000L
  private const val FIRST_FLUSH_MS = 10_000L
  private const val MAX_WAITING = 20_000
  private const val CRASH_WAIT_MS = 100L
}
