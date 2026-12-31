package io.github.teoang.haltnow.core

import java.net.IDN
import java.util.concurrent.ConcurrentHashMap
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Website matching. An entry is a domain ("reddit.com"), which covers its subdomains and every
 * page, or a link ("reddit.com/r/popular"), which covers that page and the pages under it (#62).
 */
object Sites {

  /** An address split into a lowercase host and path, without query or fragment. */
  data class Address(val host: String, val path: String)

  private val SCHEME = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)

  /** What a browser writes before the address of a page it shows in another way. */
  private val WRAPPERS = Regex("^((view-source|blob|filesystem):)+", RegexOption.IGNORE_CASE)

  /** Trims whitespace and invisible formatting marks (e.g. bidi marks in RTL locales). */
  fun clean(input: String): String =
    input.filterNot { it.category == CharCategory.FORMAT }.trim()

  /** The whole link for an address-bar text: browsers hide "https://". */
  fun link(input: String): String = clean(input).let { if (SCHEME.containsMatchIn(it)) it else "https://$it" }

  /**
   * Turns user input or an address-bar text into a host and path, read by OkHttp as a browser would:
   * "https://www.Reddit.com/r/x/?y=1" → www.reddit.com, /r/x. Null if it isn't an address.
   */
  fun parse(input: String): Address? {
    val url = link(clean(input).replace(WRAPPERS, "")).toHttpUrlOrNull() ?: return null
    val host = IDN.toUnicode(url.host).trimEnd('.')
    if ('.' !in host) return null
    return Address(host, url.pathSegments.filter { it.isNotEmpty() }.joinToString("") { "/$it" }.lowercase())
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

  /** The entries read so far: every page is checked against all of them. */
  private val entries = ConcurrentHashMap<String, Address>()
  private val NOWHERE = Address("", "")

  /** Whether [address] is covered by [entry]: same site, and under the entry's path if it has one. */
  fun covers(entry: String, address: Address): Boolean {
    val e = entries.computeIfAbsent(entry) { parse(it) ?: NOWHERE }
    return matches(address.host, e.host) && (e.path.isEmpty() || address.path == e.path || address.path.startsWith("${e.path}/"))
  }
}
