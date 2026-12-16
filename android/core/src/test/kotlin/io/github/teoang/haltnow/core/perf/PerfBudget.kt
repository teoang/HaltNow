package io.github.teoang.haltnow.core.perf

import java.io.File
import java.time.Instant
import org.junit.Assert.assertTrue

/**
 * Measures a hot path and fails when its median exceeds the budget. With
 * `-PrecordPerf` the result is appended to `perf/history.csv`, so trends are visible over time.
 *
 * Budgets are generous (CI machines are slow and noisy); the history is what shows regressions.
 */
object PerfBudget {
  private val historyPath: String? = System.getProperty("haltnow.perfHistory")?.takeIf { it.isNotBlank() }
  private val version: String = System.getProperty("haltnow.version") ?: "local"

  fun measure(name: String, budgetMicros: Double, warmup: Int = 2_000, runs: Int = 20_000, block: () -> Any?) {
    var sink = 0
    repeat(warmup) { sink += block().hashCode() }
    val samples = LongArray(runs)
    for (i in 0 until runs) {
      val t0 = System.nanoTime()
      sink += block().hashCode()
      samples[i] = System.nanoTime() - t0
    }
    samples.sort()
    val medianUs = samples[runs / 2] / 1000.0
    val p95Us = samples[(runs * 95) / 100] / 1000.0
    record(name, medianUs, p95Us, budgetMicros)
    if (sink == 42) println() // keep the JIT from removing the work
    assertTrue(
      "$name: median ${"%.2f".format(medianUs)} µs is over the budget of $budgetMicros µs",
      medianUs <= budgetMicros,
    )
  }

  private fun record(name: String, medianUs: Double, p95Us: Double, budgetUs: Double) {
    println("PERF $name median=${"%.2f".format(medianUs)}µs p95=${"%.2f".format(p95Us)}µs budget=${budgetUs}µs")
    val path = historyPath ?: return
    val f = File(path)
    f.parentFile?.mkdirs()
    if (!f.exists()) f.writeText("timestamp,version,metric,median_us,p95_us,budget_us\n")
    f.appendText("${Instant.now()},$version,$name,${"%.3f".format(medianUs)},${"%.3f".format(p95Us)},$budgetUs\n")
  }
}
