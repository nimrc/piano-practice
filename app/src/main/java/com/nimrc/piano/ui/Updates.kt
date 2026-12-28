package com.nimrc.piano.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.AppState
import com.nimrc.piano.R
import com.nimrc.piano.ui.theme.LocalTokens
import com.nimrc.piano.update.UpdateInfo
import com.nimrc.piano.update.UpdateState
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Text
import java.util.Locale

/** Opens the release's APK in the browser, which downloads it for the system installer; no browser is the only failure. */
@Composable
fun rememberOpenDownload(): (UpdateInfo) -> Unit {
    val uri = LocalUriHandler.current
    return { info -> runCatching { uri.openUri(info.url) } }
}

// Matches the text inset of the settings sheet's rows; cards stay edge to edge.
private val RowInset = 16.dp

private fun UpdateInfo.sizeText(): String? = size.takeIf { it > 0 }?.let { "%.1f MB".format(Locale.ROOT, it / 1_000_000.0) }

/**
 * A newer release found at launch, unless the user skipped it: its notes in the device language, a download
 * link, and a way to skip it. Closing the sheet hides it until the next launch.
 */
@Composable
fun UpdateSheet(state: AppState) {
    val t = LocalTokens.current
    val update by state.updates.state.collectAsStateWithLifecycle()
    val skipped by state.updates.skipped.collectAsStateWithLifecycle()
    var closed by rememberSaveable { mutableLongStateOf(0L) }
    val offered = (update as? UpdateState.Available)?.info?.takeIf { it.versionCode != skipped && it.versionCode != closed }
    // The sheet keeps its content while it slides away.
    var shown by remember { mutableStateOf<UpdateInfo?>(null) }
    if (offered != null) shown = offered
    val info = shown ?: return
    val language = LocalConfiguration.current.locales[0].language
    val download = rememberOpenDownload()
    GlassSheet(offered != null, stringResource(R.string.update_available_title, info.versionName), onDismiss = { closed = info.versionCode }) {
        info.sizeText()?.let { Text(stringResource(R.string.update_size_hint, it), Modifier.padding(horizontal = RowInset), color = t.secondary, fontSize = 14.sp) }
        info.notesFor(language).takeIf { it.isNotEmpty() }?.let { notes ->
            PaperCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(notes, color = t.text, fontSize = 16.sp, lineHeight = 24.sp)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = RowInset, top = 16.dp, end = RowInset),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SoftPill(stringResource(R.string.update_skip), { state.updates.skip(info) })
            PrimaryPill(stringResource(R.string.update_download), { download(info); closed = info.versionCode })
        }
    }
}

/** The settings sheet's About section: the installed version and a manual check, which downloads once one is found. */
@Composable
fun AboutSection(state: AppState) {
    val context = LocalContext.current
    val update by state.updates.state.collectAsStateWithLifecycle()
    val download = rememberOpenDownload()
    val installed = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    SheetSection(stringResource(R.string.about_section))
    PaperCard(padding = 0.dp) {
        CardListGroup {
            item { BasicComponent(title = stringResource(R.string.about_version), endActions = { Text(installed, color = LocalTokens.current.secondary, fontSize = 15.sp) }) }
            item {
                BasicComponent(
                    title = stringResource(R.string.about_check_updates),
                    summary = when (val u = update) {
                        UpdateState.Idle -> null
                        UpdateState.Checking -> stringResource(R.string.about_checking)
                        UpdateState.UpToDate -> stringResource(R.string.about_up_to_date)
                        UpdateState.Failed -> stringResource(R.string.about_check_failed)
                        is UpdateState.Available -> stringResource(R.string.about_new_version_available, u.info.versionName)
                    },
                    onClick = {
                        when (val u = update) {
                            is UpdateState.Available -> download(u.info)
                            UpdateState.Checking -> Unit
                            else -> state.checkForUpdates(force = true)
                        }
                    },
                )
            }
        }
    }
}
