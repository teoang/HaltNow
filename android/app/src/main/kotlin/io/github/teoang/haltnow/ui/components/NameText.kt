package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.diagnostics.Shown

/** What is hidden in Diagnostic mode, names and map alike: it looks like it's only there for now. */
val hiddenColor: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest

/**
 * A [Text] that may have names of the user in it. In Diagnostic mode each is a small tile with an
 * eye, to show or hide only that one, see [Shown].
 */
@Composable
fun NameText(
  text: String,
  modifier: Modifier = Modifier,
  style: TextStyle = LocalTextStyle.current,
  color: Color = Color.Unspecified,
  fontWeight: FontWeight? = null,
  maxLines: Int = Int.MAX_VALUE,
  overflow: TextOverflow = TextOverflow.Clip,
) {
  if (!Shown.isIn(text)) {
    Text(text, modifier, style = style, color = color, fontWeight = fontWeight, maxLines = maxLines, overflow = overflow)
    return
  }
  val pieces = remember(text) { Shown.pieces(text) }
  val own = LocalTextStyle.current.merge(style).let { if (fontWeight != null) it.copy(fontWeight = fontWeight) else it }
  val font = own.fontSize
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  // A tile can't go on in the next line: a longer name gets smaller, and then is cut.
  var room by remember { mutableIntStateOf(Constraints.Infinity) }
  val inline = HashMap<String, InlineTextContent>()
  val all = buildAnnotatedString {
    pieces.forEachIndexed { i, piece ->
      if (piece !is Shown.Name) {
        append(piece.toString())
        return@forEachIndexed
      }
      val label = Shown.label(piece)
      val hasEye = piece.number > 0
      with(density) {
        val name = measurer.measure(label, own, maxLines = 1, softWrap = false).size.width + 1
        val whole = name + (font * (if (hasEye) SIDE * 2 + GAP + EYE else SIDE * 2)).toPx()
        val smaller = ((room - 1) / whole).coerceIn(SMALLEST, 1f)
        val width = (whole * smaller).coerceAtMost(room - 1f)
        appendInlineContent("$i", label)
        inline["$i"] = InlineTextContent(Placeholder(width.toSp(), font * HEIGHT * smaller, PlaceholderVerticalAlign.TextCenter)) {
          NameTile(piece, label, own.copy(fontSize = font * smaller), hasEye)
        }
      }
    }
  }
  val measured = modifier.layout { text, constraints ->
    room = constraints.maxWidth
    val placed = text.measure(constraints)
    layout(placed.width, placed.height) { placed.place(0, 0) }
  }
  Text(all, measured, style = style, color = color, fontWeight = fontWeight, maxLines = maxLines, overflow = overflow, inlineContent = inline)
}

@Composable
private fun NameTile(name: Shown.Name, label: String, style: TextStyle, hasEye: Boolean) {
  val density = LocalDensity.current
  fun em(part: Float): Dp = with(density) { (style.fontSize * part).toDp() }
  val isShown = Shown.isShown(name)
  val content = MaterialTheme.colorScheme.onSurface
  Row(
    Modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(em(0.45f)))
      .background(hiddenColor)
      .then(
        if (!hasEye) Modifier
        else Modifier.clickable(
          onClickLabel = stringResource(if (isShown) R.string.diagnostic_hide_name else R.string.diagnostic_show_name),
          role = Role.Button,
        ) { Shown.show(name, !isShown) },
      )
      .padding(horizontal = em(SIDE)),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(em(GAP)),
  ) {
    Text(
      label,
      Modifier.weight(1f, fill = false),
      style = style.copy(lineHeight = TextUnit.Unspecified),
      color = content,
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Ellipsis,
    )
    if (hasEye) Icon(painterResource(eye(isShown)), null, Modifier.size(em(EYE)), tint = content.copy(alpha = 0.7f))
  }
}

/** The eye of a field, or of the map: an open one shows, a crossed one hides again. */
@Composable
fun EyeButton(isShown: Boolean, onShow: (Boolean) -> Unit, modifier: Modifier = Modifier) {
  IconButton(onClick = { onShow(!isShown) }, modifier = modifier) {
    Icon(painterResource(eye(isShown)), stringResource(if (isShown) R.string.diagnostic_hide_name else R.string.diagnostic_show_name))
  }
}

fun eye(isShown: Boolean): Int = if (isShown) AppIcons.VisibilityOff else AppIcons.Visibility

// Parts of the size of the letters, so that a tile fits any text.
private const val SIDE = 0.42f
private const val GAP = 0.32f
private const val EYE = 0.95f
private const val HEIGHT = 1.45f
private const val SMALLEST = 0.6f
