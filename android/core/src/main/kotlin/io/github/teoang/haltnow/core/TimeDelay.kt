package io.github.teoang.haltnow.core

/**
 * The Time Delay rules. Pure functions: the caller passes the time.
 *
 * - When the Time Delay is 0, every change is immediate.
 * - Changes to a profile whose switch is off are immediate (turning a profile off is not
 *   covered by this: [SetEnabled] on an enabled profile still loosens).
 * - Tightening is immediate; loosening waits for the delay in force when it is queued.
 * - A new change on a field cancels the change waiting on that field, or the one whose result it
 *   edits ([Change.replacing]). Each time, place, app and limit is a field of its own.
 */
object TimeDelay {

  /** The longest Time Delay a user can set. */
  const val MAX_SECONDS = 7 * 86_400L

  data class Result(val state: AppState, val queued: PendingChange?)

  fun isImmediate(state: AppState, change: Change, now: Long): Boolean {
    if (!change.loosens(state, now)) return true
    val pid = change.profileId
    if (pid != null && change !is SetEnabled && state.profile(pid)?.enabled != true) return true
    return state.settings.delaySeconds == 0L
  }

  fun submit(state: AppState, change: Change, now: Long, newId: () -> String): Result {
    val replaced = state.pending.firstOrNull { change.replacing(it.change) != null }
    @Suppress("NAME_SHADOWING")
    val change = replaced?.let { change.replacing(it.change) } ?: change
    val base = state.copy(
      pending = state.pending.filterNot { it.id == replaced?.id || change.cancels(it.change) },
      // The ones that are over are of no use any more.
      unblocked = state.unblocked.filterValues { it.isSet(now) },
    )
    if (isImmediate(base, change, now)) return Result(change.apply(base), null)
    val queued = PendingChange(
      id = newId(),
      change = change,
      createdAt = now,
      appliesAt = now + base.settings.delaySeconds * SECOND_MS,
    )
    return Result(base.copy(pending = base.pending + queued), queued)
  }

  /** Submits [changes] in order; returns the final state and what got queued. */
  fun submitAll(
    state: AppState,
    changes: List<Change>,
    now: Long,
    newId: () -> String,
  ): Pair<AppState, List<PendingChange>> {
    var s = state
    val queued = mutableListOf<PendingChange>()
    for (c in changes) for (part in c.split(s)) {
      val r = submit(s, part, now, newId)
      s = r.state
      r.queued?.let(queued::add)
    }
    return s to queued
  }

  /** Splits [changes] into immediate and queued without applying them (save summary). */
  fun preview(state: AppState, changes: List<Change>, now: Long): Pair<List<Change>, List<PendingChange>> {
    var counter = 0
    val (_, queued) = submitAll(state, changes, now) { "preview-${counter++}" }
    val queuedChanges = queued.map { it.change }.toSet()
    return changes.filterNot { it in queuedChanges } to queued
  }

  fun cancel(state: AppState, pendingId: String): AppState =
    state.copy(pending = state.pending.filterNot { it.id == pendingId })

  fun cancelAll(state: AppState): AppState =
    if (state.pending.isEmpty()) state else state.copy(pending = emptyList())

  /** Applies every waiting change whose time has come, oldest first. */
  fun applyDue(state: AppState, now: Long): AppState {
    val due = state.pending.filter { it.appliesAt <= now }.sortedBy { it.appliesAt }
    if (due.isEmpty()) return state
    var s = state
    for (p in due) {
      if (s.pending.none { it.id == p.id }) continue // removed by an earlier change (e.g. delete)
      s = p.change.apply(s.copy(pending = s.pending.filterNot { it.id == p.id }))
    }
    return s
  }

  /**
   * The statistics in the last backup restored, which aren't part of the state: by one of
   * [changes] applied without being [queued], or else by a waiting change of [state] that is due.
   */
  fun statsToRestore(state: AppState, now: Long, changes: List<Change> = emptyList(), queued: List<PendingChange> = emptyList()): StatsLog? {
    fun last(applied: List<Change>) = applied.mapNotNull { (it as? RestoreBackup)?.backup?.stats }.lastOrNull()
    val waiting = queued.mapTo(HashSet()) { it.change }
    return last(changes.filterNot { it in waiting })
      ?: last(state.pending.filter { it.appliesAt <= now }.sortedBy { it.appliesAt }.map { it.change })
  }

  /**
   * Profile [id] as it will be once its waiting edits apply: what the editor shows, so every
   * edit is saved as the difference from it (#20). Deletion and toggle switches (profile enabled,
   * options, DND display settings, App sections) are left out so switches stay in their actual current state
   * while waiting for the Time Delay.
   */
  fun projectedProfile(state: AppState, id: String): Profile? {
    val saved = state.profile(id) ?: return null
    val projected = state.pending
      .filter {
        it.change.profileId == id &&
          it.change !is DeleteProfile &&
          it.change !is SetEnabled &&
          it.change !is SetOption &&
          it.change !is SetDnd &&
          it.change !is SetSection &&
          it.change !is SetSectionException &&
          it.change !is SetCustomSection
      }
      .sortedBy { it.appliesAt }
      .fold(state) { s, p -> p.change.apply(s.copy(pending = s.pending - p)) }
    return projected.profile(id)?.copy(enabled = saved.enabled) ?: saved
  }

  /** Next time something in the queue becomes due, or null. */
  fun nextDue(state: AppState): Long? = state.pending.minOfOrNull { it.appliesAt }
}
