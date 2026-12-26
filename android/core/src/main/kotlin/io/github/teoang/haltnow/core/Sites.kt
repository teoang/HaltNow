package io.github.teoang.haltnow.core

/**
 * Website matching. An entry is a domain ("reddit.com"), which covers its subdomains and every
 * page, or a link ("reddit.com/r/popular"), which covers that page and the pages under it (#62).
 */
object Sites {

  /** An address split into a lowercase host and path, without query or fragment. */
  data class Address(val host: String, val path: String)

  private val MULTI_SLASH = Regex("/+")

  /** Trims whitespace and invisible formatting marks (e.g. bidi marks in RTL locales). */
  fun clean(input: String): String =
    input.filterNot { it.category == CharCategory.FORMAT }.trim()

  /**
   * Turns user input or an address-bar text into a host and path:
   * "https://www.Reddit.com/r/x/?y=1" → www.reddit.com, /r/x. Null if it isn't an address.
   */
  fun parse(input: String): Address? {
    var s = clean(input).lowercase()
    s = s.substringAfter("://", s)
    s = s.substringBefore('?').substringBefore('#')
    val authority = s.substringBefore('/')
    var host = authority.substringAfter('@').substringBefore(':').trimEnd('.')
    if (host.isEmpty() || ' ' in host || '.' !in host) return null
    host = host.trim()
    val path = s.removePrefix(authority).replace(MULTI_SLASH, "/").trimEnd('/')
    if (' ' in path) return null
    return Address(host, path)
  }

  /** The bare lowercase host of an address: "https://www.Reddit.com/r/x" → "www.reddit.com". */
  fun normalizeHost(input: String): String? = parse(input)?.host

  /**
   * The entry to store for user input: the host without a leading "www.", so it covers the
   * site, and the path if there is one. "https://www.Reddit.com/r/x/" → "reddit.com/r/x".
   */
  fun normalizeEntry(input: String): String? {
    val a = parse(input) ?: return null
    val host = a.host.removePrefix("www.").takeIf { '.' in it } ?: return null
    return host + a.path
  }

  /** Whether [host] is [domain] or one of its subdomains. */
  fun matches(host: String, domain: String): Boolean =
    host == domain || host.endsWith(".$domain")

  /** Whether [address] is covered by [entry]: same site, and under the entry's path if it has one. */
  fun covers(entry: String, address: Address): Boolean {
    val entryHost = entry.substringBefore('/')
    val entryPath = entry.removePrefix(entryHost)
    if (!matches(address.host, entryHost)) return false
    return entryPath.isEmpty() || address.path == entryPath || address.path.startsWith("$entryPath/")
  }
}
