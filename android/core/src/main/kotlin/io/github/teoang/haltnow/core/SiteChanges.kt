package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.with
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Whether the websites in the list are the ones blocked or the ones let through, with the list
 * itself ([sites], null keeps it). The other way round, each website changes on its own ([split]):
 * the ones that were free are blocked at once, the ones that were blocked wait. Every website is
 * blocked meanwhile.
 */
@Serializable
@SerialName("site_mode")
data class SetSiteMode(override val profileId: String, val mode: BlockMode, @property:UsersOwn val sites: Set<String>? = null) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.siteMode(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val new = sites ?: p.sites
    return when {
      p.siteMode != mode -> mode == BlockMode.ONLY_THESE || new.isNotEmpty()
      mode == BlockMode.ONLY_THESE -> !new.containsAll(p.sites)
      else -> !p.sites.containsAll(new)
    }
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(siteMode = mode, sites = sites ?: it.sites) }

  // It holds the whole list, the websites that were waiting included.
  override fun cancels(waiting: Change) = waiting.field == field || waiting is SetSite && waiting.profileId == profileId

  override fun split(state: AppState): List<Change> {
    val p = state.profile(profileId)
    if (p == null || sites == null) return listOf(this)
    // Back to the mode in force, while the other one was waiting.
    if (p.siteMode == mode) return listOf(copy(sites = p.sites)) + ProfileDiff.sites(profileId, p.sites, sites)
    val all = copy(mode = BlockMode.ALL_EXCEPT, sites = emptySet())
    return listOf(all) + if (mode == BlockMode.ALL_EXCEPT) ProfileDiff.sites(profileId, emptySet(), sites) else listOf(this)
  }
}

private fun AppState.waitingSiteMode(profileId: String): SetSiteMode? =
  pending.firstNotNullOfOrNull { p -> (p.change as? SetSiteMode)?.takeIf { it.profileId == profileId && it.sites != null } }

/** Adds a website to the list or removes it: the list that waits, while its mode does ([SetSiteMode]). */
@Serializable
@SerialName("site")
data class SetSite(override val profileId: String, @property:UsersOwn val domain: String, val listed: Boolean) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.site(profileId, domain)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val waiting = state.waitingSiteMode(profileId) ?: return listEntryLoosens(p.siteMode, domain in p.sites, listed)
    return listEntryLoosens(waiting.mode, domain in waiting.sites.orEmpty(), listed)
  }
  override fun apply(state: AppState): AppState {
    fun Set<String>.edited() = if (listed) this + domain else this - domain
    val waiting = state.waitingSiteMode(profileId) ?: return state.updateProfile(profileId) { it.copy(sites = it.sites.edited()) }
    return state.updatePending { if (it == waiting) waiting.copy(sites = waiting.sites.orEmpty().edited()) else it }
  }
}

/** Whether going from [old] to [new] blocks fewer apps (or sites) for a list in [mode]. */
private fun listEntryLoosens(mode: BlockMode, wasListed: Boolean, listed: Boolean): Boolean {
  if (wasListed == listed) return false
  return when (mode) {
    BlockMode.ONLY_THESE -> !listed // unblocking an entry
    BlockMode.ALL_EXCEPT -> listed // allowing an entry
  }
}
