package io.github.teoang.haltnow.ui.components

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.startActivitySafely
import io.github.teoang.haltnow.update.ReleaseNotes
import java.time.Instant
import java.util.Date

internal enum class ReleaseCategory { FEATURES, IMPROVEMENTS, FIXES }

internal data class ReleaseSection(val category: ReleaseCategory, val heading: String, val items: List<String>)

private sealed interface NotesLoad {
  data object Loading : NotesLoad
  data class Loaded(val notes: ReleaseNotes?) : NotesLoad
}

/** Release notes of the installed version. */
@Composable
fun WhatsNewDialog(vm: MainViewModel, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val load by produceState<NotesLoad>(NotesLoad.Loading) {
    value = NotesLoad.Loaded(vm.updater.installedNotes())
  }
  WhatsNewDialogContent(
    version = BuildConfig.VERSION_NAME,
    loading = load is NotesLoad.Loading,
    notes = (load as? NotesLoad.Loaded)?.notes,
    repo = BuildConfig.GITHUB_REPO,
    onOpenUrl = { url -> context.startActivitySafely(Intent(Intent.ACTION_VIEW, url.toUri())) },
    onDismiss = onDismiss,
  )
}

@Composable
internal fun WhatsNewDialogContent(
  version: String,
  loading: Boolean,
  notes: ReleaseNotes?,
  repo: String,
  onOpenUrl: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val featuresHeading = stringResource(R.string.whats_new_features)
  val improvementsHeading = stringResource(R.string.whats_new_improvements)
  val fixesHeading = stringResource(R.string.whats_new_fixes)
  val date = notes?.publishedAt?.let { formatReleaseDate(context, it) }
  val changelogUrl = notes?.htmlUrl ?: "https://github.com/$repo/releases"

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          stringResource(R.string.whats_new_title, version),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.SemiBold,
        )
        if (date != null) {
          Text(
            date,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    text = {
      when {
        loading -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator()
        }
        notes == null -> Text(
          stringResource(R.string.about_notes_unavailable),
          style = MaterialTheme.typography.bodyMedium,
        )
        else -> {
          val sections = parseReleaseNotes(
            markdown = notes.body,
            featuresHeading = featuresHeading,
            improvementsHeading = improvementsHeading,
            fixesHeading = fixesHeading,
          )
          val linkColor = MaterialTheme.colorScheme.primary
          Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            sections.forEachIndexed { sectionIndex, section ->
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = if (sectionIndex == 0) 0.dp else 16.dp, bottom = 10.dp),
              ) {
                Icon(
                  sectionIcon(section.category),
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
                Text(
                  section.heading,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              if (section.items.isEmpty()) {
                Text(
                  text = stringResource(R.string.whats_new_none),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(bottom = 10.dp),
                )
              } else {
                section.items.forEach { item ->
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                  ) {
                    Text(
                      "•",
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text = linkifyIssues(item, repo, linkColor, onOpenUrl, MaterialTheme.colorScheme.surfaceContainerHighest),
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurface,
                      modifier = Modifier.weight(1f),
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    dismissButton = {
      TextButton(onClick = { onOpenUrl(changelogUrl) }) {
        Text(stringResource(R.string.whats_new_changelog))
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) {
        Text(stringResource(R.string.close))
      }
    },
  )
}

/** Home banner shown after an update, until it's opened or the app restarts (#32). */
@Composable
fun WhatsNewBanner(onClick: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    onClick = onClick,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.NewReleases, null)
      Column(Modifier.padding(start = 12.dp).weight(1f)) {
        Text(stringResource(R.string.whats_new_banner_title, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.whats_new_banner_body), style = MaterialTheme.typography.bodyMedium)
      }
    }
  }
}

private val HEADING_REGEX = Regex("^#{1,6}\\s+(.+)$")
private val BULLET_REGEX = Regex("^[-*•]\\s+(.+)$")
private val ISSUE_REGEX = Regex("#(\\d+)")
private val FIX_PREFIX_REGEX = Regex("^(fix(es|ed)?|bug(fix)?|crash|resolve[ds]?|repair(ed)?|prevent(s|ed)?|handle\\s+crash)\\b", RegexOption.IGNORE_CASE)
private val IMPROVEMENT_PREFIX_REGEX = Regex("^(improv(e[ds]?|ing|ement)|updat(e[ds]?|ing)|polish(ed)?|simplif(y|ied)|renam(e[ds]?|ing)|mov(e[ds]?|ing)|show(s|ing)?|keep(s|ing)?|make|us(e[ds]?|ing)|clean(ed|up)?|refactor(ed|ing)?|bump(ed)?|upgrad(e[ds]?|ing)|reorder(ed)?|replac(e[ds]?|ing)|nam(e[ds]?|ing)|reduc(e[ds]?|ing)|optimi[sz](e[ds]?|ing)|speed\\s+up)\\b", RegexOption.IGNORE_CASE)

/**
 * Parses GitHub release notes into the three fixed sections: New features, Improvements, and
 * Bug fixes. Respects explicit markdown headings and classifies flat commit bullets when no
 * matching heading is present.
 */
internal fun parseReleaseNotes(
  markdown: String,
  featuresHeading: String,
  improvementsHeading: String,
  fixesHeading: String,
): List<ReleaseSection> {
  val buckets = linkedMapOf(
    ReleaseCategory.FEATURES to mutableListOf<String>(),
    ReleaseCategory.IMPROVEMENTS to mutableListOf<String>(),
    ReleaseCategory.FIXES to mutableListOf<String>(),
  )
  var activeHeading: ReleaseCategory? = null

  for (rawLine in markdown.lines()) {
    val line = rawLine.trim()
    if (line.isEmpty()) continue
    val headingMatch = HEADING_REGEX.matchEntire(line)
    if (headingMatch != null) {
      activeHeading = classifyHeading(headingMatch.groupValues[1].replace("**", "").trim())
      continue
    }
    val bulletMatch = BULLET_REGEX.matchEntire(line)
    val item = (bulletMatch?.groupValues?.get(1) ?: line).replace("**", "").trim()
    if (item.isNotEmpty()) {
      val category = activeHeading ?: classifyItem(item)
      buckets.getValue(category) += item
    }
  }

  return listOf(
    ReleaseSection(ReleaseCategory.FEATURES, featuresHeading, buckets.getValue(ReleaseCategory.FEATURES).toList()),
    ReleaseSection(ReleaseCategory.IMPROVEMENTS, improvementsHeading, buckets.getValue(ReleaseCategory.IMPROVEMENTS).toList()),
    ReleaseSection(ReleaseCategory.FIXES, fixesHeading, buckets.getValue(ReleaseCategory.FIXES).toList()),
  )
}

private fun classifyHeading(heading: String): ReleaseCategory? = when {
  heading.contains("fix", ignoreCase = true) || heading.contains("bug", ignoreCase = true) -> ReleaseCategory.FIXES
  heading.contains("improv", ignoreCase = true) || heading.contains("change", ignoreCase = true) || heading.contains("polish", ignoreCase = true) -> ReleaseCategory.IMPROVEMENTS
  heading.contains("feature", ignoreCase = true) || heading.contains("new", ignoreCase = true) -> ReleaseCategory.FEATURES
  else -> null
}

private fun classifyItem(item: String): ReleaseCategory = when {
  FIX_PREFIX_REGEX.containsMatchIn(item) -> ReleaseCategory.FIXES
  IMPROVEMENT_PREFIX_REGEX.containsMatchIn(item) -> ReleaseCategory.IMPROVEMENTS
  else -> ReleaseCategory.FEATURES
}

/** Turns GitHub issue references such as `(#68)` or `#68` into clickable links to the issue. */
internal fun linkifyIssues(
  text: String,
  repo: String,
  linkColor: Color,
  onOpenUrl: (String) -> Unit,
  codeBackground: Color = Color.Unspecified,
): AnnotatedString = buildAnnotatedString {
  // `Where`, `Emergency mode`: names from the app, on a tinted background like in the notes on GitHub.
  text.split('`').forEachIndexed { i, part ->
    if (i % 2 == 1) {
      withStyle(SpanStyle(background = codeBackground, fontWeight = FontWeight.Medium)) { append("\u00A0$part\u00A0") }
      return@forEachIndexed
    }
    var cursor = 0
    for (match in ISSUE_REGEX.findAll(part)) {
      val start = match.range.first
      val end = match.range.last + 1
      if (start > cursor) append(part.substring(cursor, start))
      val issueNumber = match.groupValues[1]
      val url = "https://github.com/$repo/issues/$issueNumber"
      withLink(
        LinkAnnotation.Url(
          url = url,
          styles = TextLinkStyles(
            style = SpanStyle(
              color = linkColor,
              textDecoration = TextDecoration.Underline,
            ),
          ),
          linkInteractionListener = { onOpenUrl(url) },
        ),
      ) {
        append(match.value)
      }
      cursor = end
    }
    if (cursor < part.length) append(part.substring(cursor))
  }
}

private fun sectionIcon(category: ReleaseCategory): ImageVector = when (category) {
  ReleaseCategory.FEATURES -> Icons.Rounded.AutoAwesome
  ReleaseCategory.IMPROVEMENTS -> Icons.Rounded.Tune
  ReleaseCategory.FIXES -> Icons.Rounded.BugReport
}

private fun formatReleaseDate(context: Context, iso: String): String? = runCatching {
  val instant = Instant.parse(iso)
  DateFormat.getDateFormat(context).format(Date.from(instant))
}.getOrNull()
