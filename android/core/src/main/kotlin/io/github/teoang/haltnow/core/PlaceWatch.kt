package io.github.teoang.haltnow.core

/** Who tells where the phone is: Google's geofences, or Android's own locations. */
enum class PlaceSource { GOOGLE, SYSTEM }

/** Something for the tracker to do, in the order given. Places are named by [PlaceStates.key]. */
sealed interface PlaceEffect {
  /** What is known about [id] changed: inside or outside is saved, to survive a restart. */
  data class Learned(@property:UsersOwn val id: String, val before: PlaceKnowledge?, val now: PlaceKnowledge) : PlaceEffect
  /** It can't be told anymore that the phone is outside [ids]: not on disk either. */
  data class Lost(@property:UsersOwn val ids: Set<String>) : PlaceEffect
  /** [ids] aren't places of the user anymore. */
  data class Removed(@property:UsersOwn val ids: Set<String>) : PlaceEffect
  data object AllForgotten : PlaceEffect

  /** A few seconds of GPS, until [until] at most. Each location goes to [PlaceWatch.checked]. */
  data class StartCheck(val until: Long) : PlaceEffect
  /** [inDoubt]: what the check left in doubt, null if it was cut short. */
  data class EndCheck(@property:UsersOwn val inDoubt: Set<String>?) : PlaceEffect
  /** Sync again at that time, with the screen off too. */
  data class SetAlarm(val at: Long) : PlaceEffect
  data object CancelAlarm : PlaceEffect

  /** One location from Wi-Fi and mobile networks, for [PlaceWatch.asked]. */
  data object Ask : PlaceEffect
  /** Call [PlaceWatch.moved] as soon as the phone moves. */
  data object WatchMotion : PlaceEffect

  /** Android's locations, one [every] so many milliseconds. [starting]: the last one it has is good too. */
  data class Listen(val every: Long, val starting: Boolean) : PlaceEffect
  data object StopListening : PlaceEffect
}

class PlaceStep(val state: PlaceWatch, val effects: List<PlaceEffect> = emptyList()) {
  internal inline fun then(next: PlaceWatch.() -> PlaceStep) = state.next().let { PlaceStep(it.state, effects + it.effects) }
}

/**
 * Follows the phone around the places: what is known of each, which are in doubt, and when to look
 * again. [PlaceCheck] judges each location and has the whole algorithm in pseudocode. Each function is
 * something that happened: it gives what comes next and what to do about it. Times are milliseconds
 * since the phone was turned on.
 */
data class PlaceWatch(
  /** Null while no place has to be followed. */
  val source: PlaceSource? = null,
  /** Geofences don't work: meanwhile Android's locations are used. */
  val isFallback: Boolean = false,
  @property:UsersOwn val known: Map<String, PlaceKnowledge> = emptyMap(),
  /** The last location that counted. */
  @property:UsersOwn val last: Reading? = null,
  /** Without a motion sensor the phone always may have moved. */
  val hasMotionSensor: Boolean = false,
  /** Whether the phone may have moved since a location last proved where it is. */
  val hasMoved: Boolean = true,

  private val tracked: Map<String, Place> = emptyMap(),
  /** Google's last report on each place. */
  private val reports: Map<String, Boolean> = emptyMap(),

  /** Places in doubt, and the checks made for them. */
  private val doubts: Set<String> = emptySet(),
  private val checksDone: Int = 0,
  private val nextCheckAt: Long = 0,
  private val checkEndsAt: Long = 0,
  /** Places it was inside that a whole check couldn't tell about: until the phone moves, another can't either. */
  private val unclear: Set<String> = emptySet(),
  /** Places the phone was outside of, until the current check can't tell anymore: then unknown. */
  private val unsure: Set<String> = emptySet(),
  /** When to ask next for a location from Wi-Fi and mobile networks; 0 asks at once. */
  private val nextAskAt: Long = 0,

  /** How often Android's locations come (0 when off), until when they come fast, and when one last came. */
  private val every: Long = 0,
  private val fastUntil: Long = 0,
  private val heardAt: Long = 0,
) {
  val isChecking get() = checkEndsAt != 0L

  private fun stay() = PlaceStep(this)
  private fun with(vararg effects: PlaceEffect) = PlaceStep(this, effects.asList())
  private fun knowledge(id: String) = known[id] ?: PlaceKnowledge()

  // ---- Starting and stopping ----

  fun start(source: PlaceSource?, places: Map<String, Place>, at: Long): PlaceStep =
    if (source == PlaceSource.SYSTEM) copy(source = source, tracked = places).listen(INTERVAL_MS, at) else copy(source = source).stay()

  /** What is known stays: it is where to start from next time. */
  fun stop(): PlaceStep {
    val s = copy(
      source = null, isFallback = false, every = 0, tracked = emptyMap(), unsure = emptySet(), last = null, nextAskAt = 0, hasMoved = true,
      unclear = emptySet(),
    )
    return when (source) {
      PlaceSource.GOOGLE -> PlaceStep(
        s.copy(reports = emptyMap(), doubts = emptySet(), checkEndsAt = 0),
        listOfNotNull(PlaceEffect.StopListening.takeIf { isFallback }, PlaceEffect.EndCheck(null).takeIf { isChecking }, PlaceEffect.CancelAlarm),
      )
      PlaceSource.SYSTEM -> s.with(PlaceEffect.StopListening)
      null -> s.stay()
    }
  }

  /** Without Google: the places to follow now. */
  fun follow(places: Map<String, Place>) = copy(tracked = places).stay()

  /** With Google. It starts from what is saved for the places not tracked until now, and checks it. */
  fun track(places: Map<String, Place>): PlaceStep {
    val added = places.keys - tracked.keys
    return copy(tracked = places, doubts = doubts.intersect(places.keys)).doubt(added).stay()
  }

  /** Places the user removed aren't kept. [places]: all those they have. */
  fun prune(places: Set<String>): PlaceStep {
    val gone = known.keys - places
    return if (gone.isEmpty()) stay() else copy(known = known - gone).with(PlaceEffect.Removed(gone))
  }

  /** The phone could move unseen: what was known no longer counts. */
  fun forget(): PlaceStep {
    if (known.isEmpty() && tracked.isEmpty()) return stay()
    return PlaceStep(
      copy(known = emptyMap(), tracked = emptyMap(), reports = emptyMap(), doubts = emptySet(), unsure = emptySet(), checkEndsAt = 0, unclear = emptySet()),
      listOfNotNull(PlaceEffect.AllForgotten, PlaceEffect.EndCheck(null).takeIf { isChecking }, PlaceEffect.CancelAlarm),
    )
  }

  fun moved() = copy(hasMoved = true, unclear = emptySet()).stay()

  // ---- Google's reports ----

  /**
   * Google says the phone [entered] or left the places [ids]. [reading]: the location that caused it,
   * if it counts. [all]: the user's places, tracked or not.
   */
  fun reported(ids: List<String>, entered: Boolean, reading: Reading?, all: Map<String, Place>, at: Long, canLocate: Boolean): PlaceStep {
    val places = all + tracked
    return ids.filter { it in places }.fold(heard(reading)) { step, id ->
      step.then {
        val before = knowledge(id)
        // News from Google: an old doubt about this place doesn't make it wait.
        val s = copy(reports = reports + (id to entered), doubts = if (reports[id] != entered) doubts - id else doubts)
        s.learn(
          id,
          when {
            entered -> PlaceCheck.entered(places.getValue(id), before, reading)
            before.inside == false -> before.copy(proven = true)
            reading != null -> PlaceCheck.check(places.getValue(id), before, reading)
            else -> before.copy(proven = false)
          },
        )
      }
    }.then { if (doubts.isNotEmpty()) startCheckOrWait(at, canLocate) else if (isChecking) finishCheck(at) else stay() }
  }

  /** Geofences failed: they are registered again, and meanwhile what was known is checked. */
  fun geofencesStopped() = copy(reports = emptyMap()).doubt(tracked.keys).stay()

  /** Geofences are being registered: Google reports on each again. */
  fun registering() = copy(reports = emptyMap()).stay()

  fun startFallback(at: Long): PlaceStep =
    if (isFallback || source != PlaceSource.GOOGLE) stay() else copy(isFallback = true).listen(INTERVAL_MS, at)

  fun stopFallback(): PlaceStep = if (isFallback) copy(isFallback = false, every = 0).with(PlaceEffect.StopListening) else stay()

  // ---- With Google: checks ----

  /** Keeps checking while it's not proven or Google disagrees. */
  private fun learn(id: String, now: PlaceKnowledge, mayDoubt: Boolean = true): PlaceStep {
    val before = known[id]
    val watchMotion = now.proven && hasMoved && hasMotionSensor
    val s = copy(
      known = known + (id to now),
      unsure = if (now.proven) unsure - id else unsure,
      // From now on the phone hasn't moved, until the sensor says so (once).
      hasMoved = hasMoved && !watchMotion,
    )
    val isAgreed = reports[id].let { it == null || it == now.inside }
    return PlaceStep(
      if (now.proven && isAgreed) s.copy(doubts = doubts - id) else if (mayDoubt) s.doubt(setOf(id)) else s,
      listOfNotNull(PlaceEffect.Learned(id, before, now).takeIf { now != before }, PlaceEffect.WatchMotion.takeIf { watchMotion }),
    )
  }

  /** The first check is due right away; a place already in doubt keeps its waits. */
  private fun doubt(ids: Set<String>) =
    if (doubts.containsAll(ids)) this else copy(doubts = doubts + ids, checksDone = 0, nextCheckAt = 0)

  /** After a location or a report that left a doubt. An older doubt keeps its waits. */
  private fun startCheckOrWait(at: Long, canLocate: Boolean): PlaceStep =
    if (!isChecking && nextCheckAt <= at && (nextCheckAt == 0L || isWorthChecking())) startCheck(at, canLocate) else stay()

  /** [needed]: the screen is on, or a profile acts with it off. */
  fun checkIfDue(needed: Boolean, at: Long, canLocate: Boolean): PlaceStep = when {
    isChecking -> if (at >= checkEndsAt) finishCheck(at) else stay()
    doubts.isNotEmpty() && at >= nextCheckAt && (nextCheckAt == 0L || needed && isWorthChecking()) -> startCheck(at, canLocate)
    else -> stay()
  }

  /** Again and again, GPS has nothing new to say about a phone still where it was inside. */
  private fun isWorthChecking() = hasMoved || doubts.any { known[it]?.inside != true }

  /**
   * A few readings at high accuracy, until they settle every doubt or time runs out. One reading
   * isn't enough: the first is often a rough one, before GPS finds the phone. The [unclear] places
   * aren't waited for once a reading finds the phone where it was.
   */
  private fun startCheck(at: Long, canLocate: Boolean): PlaceStep {
    if (source != PlaceSource.GOOGLE || !canLocate) return stay()
    return copy(checkEndsAt = at + CHECK_MS).with(PlaceEffect.StartCheck(at + CHECK_MS))
  }

  /** A location of the check. */
  fun checked(reading: Reading, at: Long): PlaceStep {
    val ids = doubts
    return ids.filter { it in tracked }
      .fold(heard(reading)) { step, id -> step.then { learn(id, PlaceCheck.check(tracked.getValue(id), knowledge(id), reading)) } }
      .then {
        val isSettled = ids.all { known[it]?.proven == true || it in unclear && known[it]?.inside == true && isInsideAny(reading) }
        if (isChecking && isSettled) finishCheck(at) else stay()
      }
  }

  private fun isInsideAny(reading: Reading) = tracked.values.any { PlaceCheck.check(it, PlaceKnowledge(), reading).inside == true }

  private fun finishCheck(at: Long): PlaceStep {
    val stillUnclear = if (at >= checkEndsAt && !hasMoved) doubts.filter { known[it]?.inside == true } else emptyList()
    return copy(checkEndsAt = 0, unclear = unclear + stillUnclear).with(PlaceEffect.EndCheck(doubts))
      .then { forgetUnsure() }.then { copy(checksDone = checksDone + 1).planNextCheck(at) }
  }

  private fun planNextCheck(at: Long): PlaceStep {
    if (doubts.isEmpty()) return with(PlaceEffect.CancelAlarm)
    val next = at + PlaceCheck.retryDelayMs(checksDone)
    return copy(nextCheckAt = next).with(PlaceEffect.SetAlarm(next))
  }

  /** Outside can't be proven anymore for the [unsure] places: unknown, and it blocks. */
  private fun forgetUnsure(): PlaceStep {
    val lost = unsure.filterTo(LinkedHashSet()) { known[it]?.inside == false }
    val s = copy(unsure = emptySet())
    if (lost.isEmpty()) return s.stay()
    val forgot = s.copy(known = known + lost.associateWith { PlaceKnowledge() })
    return (if (source == PlaceSource.GOOGLE) forgot.copy(doubts = doubts + lost, checksDone = 0) else forgot).with(PlaceEffect.Lost(lost))
  }

  // ---- With Google: entries it misses ----

  /** Places the phone was outside of and may be coming back to. */
  private fun maybeNear(at: Long) = tracked.filter { (id, place) -> known[id]?.inside == false && PlaceCheck.maybeNear(place, last, at) }.keys

  /** An entry seen late leaves apps open: asks when the screen turns on, then every [ASK_MS]. */
  fun askIfNear(screenOn: Boolean, locationOn: Boolean, at: Long): PlaceStep {
    if (!screenOn) return copy(nextAskAt = 0).stay()
    if (!locationOn || isChecking || at < nextAskAt || maybeNear(at).isEmpty()) return stay()
    return copy(nextAskAt = at + ASK_MS).with(PlaceEffect.Ask)
  }

  /**
   * The location asked for, or null if none came that counts. If it doesn't say where the phone is, and
   * the phone has moved since it was surely outside, only GPS can tell.
   */
  fun asked(reading: Reading?, at: Long, canLocate: Boolean): PlaceStep {
    // Without a location, only the places near enough to have been entered.
    val ids = if (reading == null) maybeNear(at) else tracked.keys
    return ids.fold(heard(reading)) { step, id ->
      step.then {
        val before = knowledge(id)
        val now = if (reading == null) before.copy(proven = false) else PlaceCheck.check(tracked.getValue(id), before, reading)
        if (now.proven) learn(id, now) else unsureIfOutside(id).stay()
      }
    }.then {
      when {
        unsure.isNotEmpty() -> copy(doubts = doubts + unsure, checksDone = 0).startCheck(at, canLocate)
        doubts.isNotEmpty() -> startCheckOrWait(at, canLocate)
        else -> stay()
      }
    }
  }

  private fun unsureIfOutside(id: String) = if (known[id]?.inside == false && hasMoved) copy(unsure = unsure + id) else this

  private fun heard(reading: Reading?) = (if (reading == null) this else copy(last = reading)).stay()

  // ---- Without Google ----

  /** One of Android's locations. Without geofences each is checked, since nothing reports the crossings. */
  fun located(reading: Reading, at: Long): PlaceStep {
    val s = copy(last = reading, heardAt = at)
    return tracked.entries.fold(if (every == FAST_INTERVAL_MS && at >= fastUntil) s.forgetUnsure() else s.stay()) { step, (id, place) ->
      step.then {
        val now = PlaceCheck.check(place, knowledge(id), reading)
        // The next one comes anyway: a rough one is no reason to turn GPS on.
        (if (now.proven) this else unsureIfOutside(id)).learn(id, now, mayDoubt = false)
      }
    }.then {
      val wanted = interval(at)
      if (unsure.isNotEmpty()) lookCloser(at) else if (wanted != every) listen(wanted, at) else stay()
    }
  }

  /** Locations can stop coming. If the phone has moved meanwhile, a closer look tells where it is. */
  fun wake(at: Long): PlaceStep = when {
    every == 0L -> stay()
    every == FAST_INTERVAL_MS ->
      if (at < fastUntil) stay() else forgetUnsure().then { copy(heardAt = at).let { it.listen(it.interval(at), at) } }
    hasMoved && at - heardAt > 2 * every -> copy(unsure = unsure + maybeNear(at)).lookCloser(at)
    else -> stay()
  }

  /** How often to ask: an entry seen late leaves apps open, so more often when maybe near. */
  private fun interval(at: Long): Long {
    val isNear = tracked.any { (id, p) -> known[id]?.inside != true && PlaceCheck.maybeNear(p, last, at) }
    return if (isNear) NEAR_INTERVAL_MS else INTERVAL_MS
  }

  /** Locations come faster for a while, which turns GPS on. */
  private fun lookCloser(at: Long): PlaceStep {
    if (every == FAST_INTERVAL_MS) return stay()
    val step = copy(fastUntil = at + CHECK_MS).listen(FAST_INTERVAL_MS, at)
    // With the screen off nothing else calls sync. The fallback has Google's checks and their alarm.
    return if (source == PlaceSource.SYSTEM) step.then { with(PlaceEffect.SetAlarm(fastUntil)) } else step
  }

  private fun listen(every: Long, at: Long): PlaceStep {
    val starting = this.every == 0L
    return copy(every = every, heardAt = if (starting) at else heardAt).with(PlaceEffect.Listen(every, starting))
  }

  companion object {
    /** The longest a check with GPS can take. */
    const val CHECK_MS = 30_000L
    const val NEAR_INTERVAL_MS = 60_000L
    private const val INTERVAL_MS = 3 * 60_000L
    private const val FAST_INTERVAL_MS = 10_000L
    private const val ASK_MS = 2 * 60_000L
  }
}
