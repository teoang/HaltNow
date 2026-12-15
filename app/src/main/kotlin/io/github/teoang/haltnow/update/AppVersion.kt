package io.github.teoang.haltnow.update

/**
 * Semantic version (`major.minor.patch`) parsed from release tags (`v0.2.0`) or
 * `BuildConfig.VERSION_NAME` (`0.2.0`, `0.2.0-dev`).
 */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {

  override fun compareTo(other: AppVersion): Int =
    compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

  override fun toString(): String = "$major.$minor.$patch"

  companion object {
    fun parse(raw: String): AppVersion? {
      val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
      val parts = clean.split('.')
      if (parts.size != 3) return null
      val major = parts[0].toIntOrNull() ?: return null
      val minor = parts[1].toIntOrNull() ?: return null
      val patch = parts[2].toIntOrNull() ?: return null
      if (major < 0 || minor < 0 || patch < 0) return null
      return AppVersion(major, minor, patch)
    }
  }
}
