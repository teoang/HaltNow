package io.github.teoang.haltnow.ui.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.startActivitySafely
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.WhatsNewDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Sheet { NOTES, LICENSE, PRIVACY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(vm: MainViewModel, onBack: () -> Unit) {
  val context = LocalContext.current
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  var sheet by remember { mutableStateOf<Sheet?>(null) }
  val repo = "https://github.com/${BuildConfig.GITHUB_REPO}"
  val open = { url: String ->
    context.startActivitySafely(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    Unit
  }

  Scaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(R.string.about_title), onBack, scroll) },
  ) { padding ->
    Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
      Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val icon = remember { ContextCompat.getDrawable(context, R.mipmap.ic_launcher)!!.toBitmap(256, 256).asImageBitmap() }
        Image(icon, null, Modifier.size(96.dp))
        Text(
          stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(top = 12.dp),
        )
        Text(
          stringResource(R.string.version_value, BuildConfig.VERSION_NAME),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Group {
        SettingRow(stringResource(R.string.about_source), icon = Icons.Rounded.Code, onClick = { open(repo) })
        SettingRow(stringResource(R.string.about_report), icon = Icons.Rounded.BugReport, onClick = { open("$repo/issues/new") })
        SettingRow(stringResource(R.string.about_whats_new), icon = Icons.Rounded.NewReleases, onClick = { sheet = Sheet.NOTES })
        SettingRow(
          stringResource(R.string.about_license),
          subtitle = "PolyForm Strict 1.0.0",
          icon = Icons.Rounded.Gavel,
          onClick = { sheet = Sheet.LICENSE },
        )
        SettingRow(stringResource(R.string.about_privacy), icon = Icons.Rounded.PrivacyTip, onClick = { sheet = Sheet.PRIVACY })
      }
    }
  }

  if (sheet == Sheet.NOTES) WhatsNewDialog(vm, onDismiss = { sheet = null })
  sheet?.takeIf { it != Sheet.NOTES }?.let { s ->
    val privacy = stringResource(R.string.privacy_text)
    val text by produceState<String?>(null, s) {
      value = when (s) {
        Sheet.NOTES -> null
        Sheet.LICENSE -> withContext(Dispatchers.IO) {
          runCatching { context.assets.open("LICENSE.md").use { it.readBytes().decodeToString() } }.getOrDefault("")
        }
        Sheet.PRIVACY -> privacy
      }
    }
    AlertDialog(
      onDismissRequest = { sheet = null },
      title = {
        Text(
          stringResource(
            when (s) {
              Sheet.NOTES -> R.string.about_whats_new
              Sheet.LICENSE -> R.string.about_license
              Sheet.PRIVACY -> R.string.about_privacy
            },
          ),
        )
      },
      text = {
        val t = text
        if (t == null) CircularProgressIndicator()
        else Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
          Text(
            t.replace(Regex("(?m)^#+ "), "").replace("**", ""),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (s == Sheet.LICENSE) FontFamily.Default else null,
          )
        }
      },
      confirmButton = { TextButton(onClick = { sheet = null }) { Text(stringResource(R.string.close)) } },
    )
  }
}
