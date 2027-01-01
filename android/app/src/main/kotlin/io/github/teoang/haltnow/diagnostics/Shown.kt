package io.github.teoang.haltnow.diagnostics

import android.content.res.Resources
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Aliases
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.RenamePlace
import io.github.teoang.haltnow.core.RenameProfile
import io.github.teoang.haltnow.core.SetReason
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.Banner
import java.util.concurrent.ConcurrentHashMap

/**
 * The user's own words as HaltNow shows them: as they are, or in Diagnostic mode as "Profile 1",
 * "Place 1", "Website 1", with the same numbers as in the log, so a video of the screen can be
 * shared with it. Every screen, banner and spoken text gets them here: reading them anywhere else
 * doesn't compile, see [UsersOwn].
 *
 * The user can show again the ones they don't mind sharing, one by one, and those are in the
 * recording too. So a text from here isn't ready to be read: it has a [Name] in it, which
 * [io.github.teoang.haltnow.ui.components.NameText] draws with its eye, and [plain] turns into words.
 */
@OptIn(UsersOwn::class)
object Shown {

  /** A name in a text. [number]: see [Aliases], 0 for a website that has none. */
  data class Name(val kind: Kind, val number: Int) {
    /** As the log calls it: "profile 1". */
    val key get() = "${kind.word} $number"
  }

  enum class Kind(val word: String) { PROFILE("profile"), PLACE("place"), WEBSITE("website"), NEW_NAME("new name"), REASON("reason") }

  /** Diagnostic mode is on. */
  var isOn by mutableStateOf(false)
    private set

  /** What the user chose to show, by [Name.key]. */
  var names by mutableStateOf(emptyMap<String, String>())
    private set

  /** Every name there is to show, also of what isn't saved yet. */
  private val known = ConcurrentHashMap<String, String>()
  private val newNames = LinkedHashMap<String, Int>()

  private var res: Resources? = null
  private var onNames: (Map<String, String>) -> Unit = {}

  /** Main thread, like all that changes what is shown. [onNames] gets each change of [names]. */
  fun start(res: Resources, isOn: Boolean, names: Map<String, String>, onNames: (Map<String, String>) -> Unit) {
    this.res = res
    this.isOn = isOn
    this.names = names
    this.onNames = onNames
  }

  /** Each time it starts with everything hidden, but not after a pause: [keepNames]. */
  fun turn(on: Boolean, keepNames: Boolean = false) {
    if (!keepNames) {
      set(emptyMap())
      known.clear()
    }
    isOn = on
  }

  /** The names may have changed. */
  fun learn(state: AppState) {
    if (!isOn) return
    for (p in state.profiles) {
      of(p)
      if (p.reason != null) of(p.reason, p) else known.remove(ofReason(p).key)
      p.places.forEach(::of)
      p.sites.forEach(::ofSite)
    }
    set(names.mapValues { (key, name) -> known[key] ?: name })
  }

  /** One that isn't saved yet, while it's being made. */
  fun update(p: Profile) {
    if (isOn && of(p).key in names) show(ofField(p))
    if (isOn && p.reason != null && of(p.reason, p).key in names) show(ofReason(p))
  }

  private fun set(to: Map<String, String>) {
    if (to == names) return
    names = to
    onNames(to.filterKeys { !it.startsWith(Kind.NEW_NAME.word) })
  }

  fun show(name: Name, on: Boolean = true) = set(if (on) names + (name.key to known[name.key].orEmpty()) else names - name.key)

  fun showAll(on: Boolean) = set(if (on) known.toMap() else emptyMap())

  val areAllShown: Boolean get() = names.keys.containsAll(known.keys)

  fun isShown(name: Name): Boolean = !isOn || name.key in names

  // ---- Names ----

  /** The field that changes a name asks for this one: what is typed isn't its name yet. */
  fun ofField(p: Profile) = Name(Kind.PROFILE, Aliases.profile(p.id))

  private fun of(p: Profile) = ofField(p).also { known[it.key] = p.name }

  /** The field of `Your reason`. It has the number of its profile, and its own eye: it can say much more than a name. */
  fun ofReason(p: Profile) = Name(Kind.REASON, Aliases.profile(p.id))

  private fun of(reason: String?, p: Profile) = ofReason(p).also { known[it.key] = reason.orEmpty() }

  /** `Your reason`, null without one. */
  fun reason(p: Profile): String? = if (isOn && p.reason != null) mark(of(p.reason, p)) else p.reason

  fun of(p: Place): Name = Name(Kind.PLACE, Aliases.place(p)).also { known[it.key] = p.label }

  fun ofSite(entry: String) = Name(Kind.WEBSITE, Aliases.site(entry)).also { known[it.key] = entry }

  fun name(p: Profile): String = if (isOn) mark(of(p)) else p.name

  fun emoji(p: Profile): String? = emoji(p, p.emoji)

  /** [emoji]: one being chosen for [p]. */
  fun emoji(p: Profile, emoji: String?): String? = emoji?.takeIf { it.isNotEmpty() && (!isOn || isShown(ofField(p))) }

  fun place(p: Place): String = if (isOn) mark(of(p)) else p.label

  /** A website or link of the rules. */
  fun site(entry: String): String = if (isOn) mark(ofSite(entry)) else entry

  fun sites(p: Profile): List<String> = p.sites.sorted().map(::site)

  /** Every profile that blocks it. */
  fun names(r: BlockReason): List<String> = when {
    !isOn -> r.profileNames
    // Not a profile's: HaltNow blocks it itself.
    r.profileId.isNullOrEmpty() -> r.profileNames
    else -> r.profileIds.mapIndexed { i, id ->
      mark(Name(Kind.PROFILE, Aliases.profile(id)).also { name -> r.profileNames.getOrNull(i)?.let { known[name.key] = it } })
    }
  }

  /** The app or website of a block screen. */
  fun blocked(b: Banner.Blocked): String =
    if (isOn && b.isSite) visited(b.reason.target?.let(UnblockTarget::siteOf) ?: b.what) else b.what

  fun unblockedSite(target: String): String? = UnblockTarget.siteOf(target)?.let { if (isOn) visited(it) else it }

  /** Its labels come from the screen or the user: in Diagnostic mode, never shown. */
  fun section(s: CustomSection): String = if (isOn) DOTS else s.labels.joinToString(", ")

  fun sectionLabels(s: CustomSection): List<String> = if (isOn) listOf(DOTS) else s.labels

  private fun visited(site: String): String = mark(if (Aliases.siteOrNull(site) != null) ofSite(site) else Name(Kind.WEBSITE, 0))

  fun newName(c: RenameProfile): String = newName(c.name)

  fun newReason(c: SetReason): String? = c.reason?.let(::newName)

  fun newName(c: RenamePlace): String = newName(c.label)

  private fun newName(name: String): String {
    if (!isOn) return name
    val number = synchronized(newNames) { newNames.getOrPut(name) { newNames.size + 1 } }
    return mark(Name(Kind.NEW_NAME, number).also { known[it.key] = name })
  }

  // ---- In a text ----

  /** Between two [MARK]s and in characters nobody sees, so it goes through any sentence and list. */
  private fun mark(name: Name) = buildString {
    append(MARK)
    for (c in Integer.toBinaryString(name.number * Kind.entries.size + name.kind.ordinal)) append(if (c == '1') ONE else ZERO)
    append(MARK)
  }

  fun isIn(text: String): Boolean = MARK in text

  /** [text] in pieces: a [Name], or the [String]s around it. */
  fun pieces(text: String): List<Any> = text.split(MARK).mapIndexedNotNull { i, piece ->
    if (i % 2 == 0) return@mapIndexedNotNull piece.ifEmpty { null }
    val code = piece.fold(0) { all, c -> all * 2 + if (c == ONE) 1 else 0 }
    Name(Kind.entries[code % Kind.entries.size], code / Kind.entries.size)
  }

  /** [text] in words, where there's no eye to tap. */
  fun plain(text: String): String = if (isIn(text)) pieces(text).joinToString("") { if (it is Name) label(it) else it.toString() } else text

  fun label(name: Name): String = names[name.key]?.ifEmpty { null } ?: when (name.kind) {
    Kind.PROFILE -> string(R.string.shown_profile, name.number)
    Kind.PLACE -> string(R.string.shown_place, name.number)
    Kind.WEBSITE -> if (name.number == 0) string(R.string.shown_a_website) else string(R.string.shown_website, name.number)
    Kind.NEW_NAME -> DOTS
    Kind.REASON -> string(R.string.shown_reason, name.number)
  }

  private fun string(id: Int, vararg args: Any): String = res?.getString(id, *args) ?: DOTS

  // ---- Fields to type in ----

  /** Always as many dots, whatever is typed: how long it is tells something too. */
  fun typed(isShown: Boolean): VisualTransformation = if (isShown) VisualTransformation.None else dots

  /** Without the words the keyboard suggests, which are what is being typed. */
  fun keyboard(options: KeyboardOptions, isShown: Boolean): KeyboardOptions =
    if (isShown) options else options.copy(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)

  private val dots = VisualTransformation { text ->
    val length = text.length
    if (length == 0) TransformedText(text, OffsetMapping.Identity)
    else TransformedText(
      AnnotatedString(DOTS),
      object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = if (offset == 0) 0 else DOTS.length
        override fun transformedToOriginal(offset: Int) = if (offset == 0) 0 else length
      },
    )
  }

  private const val DOTS = "••••••"

  private const val MARK = '\u2063'
  private const val ZERO = '\u2061'
  private const val ONE = '\u2062'
}
