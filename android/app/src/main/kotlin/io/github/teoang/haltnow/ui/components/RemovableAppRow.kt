package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R

/** An app chosen in a list, with the button that takes it out. */
@Composable
fun RemovableAppRow(pkg: String, label: String, onRemove: () -> Unit, subtitle: String? = null) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    AppIcon(pkg, 40.dp)
    Column(Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    IconButton(onClick = onRemove) {
      Icon(
        painterResource(AppIcons.Close),
        contentDescription = stringResource(R.string.remove),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
