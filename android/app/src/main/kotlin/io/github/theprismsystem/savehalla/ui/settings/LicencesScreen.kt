package io.github.theprismsystem.savehalla.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.Small
import io.github.theprismsystem.savehalla.ui.shell.pageKeys
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val LICENCES_TAG = "licences"

/** The texts under assets/licenses in the order they are shown: what SaveHalla contains, then the long licences. */
internal val LICENCE_FILES =
    listOf(
        "NOTICES.txt",
        "Apache-2.0.txt",
        "Figtree-OFL.txt",
        "sigil-LICENSE.txt",
        "sigil-THIRD_PARTY_LICENSES.txt",
    )

@Composable
internal fun LicencesRow(onOpen: () -> Unit) =
    SettingRow(
        stringResource(R.string.settings_licences),
        stringResource(R.string.settings_licences_help),
        Modifier.clickable(role = Role.Button, onClick = onOpen),
    )

/** The licences of SaveHalla and of all it contains. Up and down on the D-pad scroll, and B goes back. */
@Composable
fun LicencesScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val assets = LocalContext.current.assets
    val paragraphs by produceState(emptyList<String>()) {
        value =
            withContext(Dispatchers.IO) {
                LICENCE_FILES.flatMap { name ->
                    val text = assets.open("licenses/$name").bufferedReader().use { it.readText() }
                    text.split(BLANK_LINES).map(String::trimEnd).filter(String::isNotBlank)
                }
            }
    }
    val focus = remember { FocusRequester() }
    val scroll = rememberLazyListState()
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .pageKeys(scroll, onConfirm = {}, onBack = onBack)
            .focusRequester(focus)
            .focusable()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.action_back), tint = Tokens.Link)
            }
            Text(
                stringResource(R.string.settings_licences),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                color = Tokens.Text,
            )
        }
        LazyColumn(Modifier.weight(1f).testTag(LICENCES_TAG), scroll) {
            items(paragraphs) { Small(it, modifier = Modifier.padding(vertical = 6.dp)) }
        }
        ButtonLegend(
            listOf(
                LegendItem("B", stringResource(R.string.action_back)),
                LegendItem("D-pad", stringResource(R.string.legend_scroll)),
            ),
            null,
        )
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

private val BLANK_LINES = Regex("\n\\s*\n")
