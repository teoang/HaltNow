package io.github.teoang.haltnow.guard.sections

import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask

/**
 * Looks up views by id in the apps on screen. An app answers on its main thread, between a frame
 * and the next: while it opens a page each question waits for its turn, and ten in a row take half
 * a second. So once an app is slow to answer, all it is usually asked goes out together and shares
 * one wait.
 */
internal class ViewSearch {
  /** The ids looked up so far, by package. Only used by the thread that looks. */
  private val usual = HashMap<String, MutableSet<String>>()

  // Threads are only created when an app is busy, then kept: Android never forgets one that asked.
  private val pool = Executors.newFixedThreadPool(THREADS) { r ->
    Thread({
      Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
      r.run()
    }, "ViewSearch")
  }

  /** The views of one window, for one look. [busy]: its app is known to be slow now. */
  fun begin(root: AccessibilityNodeInfo, busy: Boolean): Look {
    val ids = usual.getOrPut(root.packageName?.toString().orEmpty()) { LinkedHashSet() }
    return Look(root, ids).also { if (busy) it.askAll() }
  }

  fun destroy() {
    pool.shutdownNow()
  }

  inner class Look(private val root: AccessibilityNodeInfo, private val ids: MutableSet<String>) : (String) -> List<AccessibilityNodeInfo> {
    private val asked = HashMap<String, Future<List<AccessibilityNodeInfo>>>()

    fun askAll() {
      for (id in ids) asked.getOrPut(id) { FutureTask { find(id) }.also(pool::execute) }
    }

    override fun invoke(id: String): List<AccessibilityNodeInfo> {
      ids += id
      asked[id]?.let { return it.get() }
      val start = SystemClock.uptimeMillis()
      val found = find(id)
      asked[id] = CompletableFuture.completedFuture(found)
      if (SystemClock.uptimeMillis() - start >= BUSY_MS) askAll()
      return found
    }

    /** Drops the questions nobody needed the answer of. */
    fun end() = asked.values.forEach { it.cancel(false) }

    private fun find(id: String): List<AccessibilityNodeInfo> = root.findAccessibilityNodeInfosByViewId(id)
  }

  companion object {
    private const val THREADS = 8
    /** An answer takes a few ms: from this on the app is busy. */
    const val BUSY_MS = 16
  }
}
