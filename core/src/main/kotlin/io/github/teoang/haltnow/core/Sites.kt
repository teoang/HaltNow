package io.github.teoang.haltnow.core

/** Website matching: a listed domain also covers its subdomains. */
object Sites {

  /**
   * Turns user input or an address-bar text into a bare lowercase host:
   * "https://www.Reddit.com/r/x" → "www.reddit.com". Returns null if nothing usable is left.
   */
  fun normalizeHost(input: String): String? {
    var s = input.trim().lowercase()
    s = s.substringAfter("://", s)
    s = s.substringBefore('/').substringBefore('?').substringBefore('#')
    s = s.substringAfter('@') // user info
    s = s.substringBefore(':') // port
    s = s.trimEnd('.')
    if (s.isEmpty() || ' ' in s || '.' !in s) return null
    return s
  }

  /** The domain to store for user input; a leading "www." is dropped so it covers the site. */
  fun normalizeDomain(input: String): String? =
    normalizeHost(input)?.removePrefix("www.")?.takeIf { '.' in it }

  fun matches(host: String, domain: String): Boolean =
    host == domain || host.endsWith(".$domain")
}
