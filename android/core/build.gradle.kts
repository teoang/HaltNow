// Pure Kotlin: the rules engine, Time Delay and anti-tampering detectors.
// No Android dependencies, so everything here is covered by fast JVM tests.
plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.serialization)
}

kotlin {
  jvmToolchain(26)
  // The rules engine works with the real names: only what the app shows and logs is checked.
  compilerOptions { optIn.add("io.github.teoang.haltnow.core.UsersOwn") }
}

dependencies {
  api(libs.kotlinx.serialization.json)
  // Only to read web addresses.
  implementation(libs.okhttp)
  testImplementation(libs.junit)
}

val recordPerf = providers.gradleProperty("recordPerf").isPresent
val perfHistory = rootProject.file("perf/history.csv").absolutePath
val buildNumber = providers.environmentVariable("HALTNOW_BUILD_NUMBER").orElse("local")

tasks.test {
  testLogging { showStandardStreams = true }
  // Perf budget tests append to perf/history.csv only when run with -PrecordPerf.
  systemProperty("haltnow.perfHistory", if (recordPerf) perfHistory else "")
  systemProperty("haltnow.version", buildNumber.get())
  if (recordPerf) outputs.upToDateWhen { false }
}
