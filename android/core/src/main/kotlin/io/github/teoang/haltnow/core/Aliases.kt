package io.github.teoang.haltnow.core

/**
 * What stands for the user's own names while a log is written: "profile 1", "place 2", "website 3",
 * the same in the log and on the screen. A number isn't worked out from the name, like a hash is, so
 * there's nothing to guess it from: only this table, which never leaves the phone, knows it.
 *
 * Numbers follow the order things are first seen in, and stay the same until [clear], also when
 * something is deleted. Any thread.
 */
object Aliases {

  /** The table, to keep it when the process ends. */
  data class Saved(val profiles: List<String> = emptyList(), val places: List<String> = emptyList(), val sites: List<String> = emptyList())

  private val profiles = LinkedHashMap<String, Int>()
  private val places = LinkedHashMap<String, Int>()
  private val sites = LinkedHashMap<String, Int>()
  private val circles = HashMap<String, String>()

  fun profile(id: String): Int = number(profiles, id)

  /** By its [Place.identity], so moving it or changing its radius keeps the number. */
  @Synchronized
  fun place(p: Place): Int {
    circles[PlaceStates.key(p)] = p.identity()
    return number(places, p.identity())
  }

  /** By its circle, see [PlaceStates.key]: all that is left of a place in a geofence. */
  @Synchronized
  fun placeAt(key: String): Int = number(places, circles[key] ?: key)

  /** [entry]: a website or a link of the rules. */
  fun site(entry: String): Int = number(sites, entry)

  /** Null for one that isn't in the rules, only visited: it gets no number. */
  @Synchronized
  fun siteOrNull(entry: String): Int? = sites[entry]

  @Synchronized
  private fun number(of: LinkedHashMap<String, Int>, key: String): Int = of.getOrPut(key) { of.size + 1 }

  /** Numbers everything there is, in the order the user sees it. */
  @Synchronized
  fun learn(state: AppState) {
    for (p in state.profiles) {
      profile(p.id)
      p.places.forEach(::place)
      p.sites.forEach(::site)
    }
    state.unblocked.keys.mapNotNull(UnblockTarget::siteOf).forEach(::site)
  }

  @Synchronized
  fun saved() = Saved(profiles.keys.toList(), places.keys.toList(), sites.keys.toList())

  @Synchronized
  fun restore(saved: Saved) {
    clear()
    saved.profiles.forEach(::profile)
    saved.places.forEach { number(places, it) }
    saved.sites.forEach(::site)
  }

  @Synchronized
  fun clear() {
    profiles.clear()
    places.clear()
    sites.clear()
    circles.clear()
  }
}
