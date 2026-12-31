package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.status.StatusFilter
import io.github.theprismsystem.savehalla.ui.shell.TitleRow
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** From this width on, the search and the filters fit beside the app's name. */
private const val ONE_LINE_DP = 720

/** The app's title row with the search and the filters of the list. */
@Composable
internal fun StatusTitle(
    mode: SyncMode,
    filter: StatusFilter,
    onFilter: (StatusFilter) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
) {
    BoxWithConstraints {
        if (maxWidth >= ONE_LINE_DP.dp) {
            TitleRow(mode) {
                Spacer(Modifier.weight(1f))
                Search(query, onQuery)
                Filters(filter, onFilter)
            }
        } else {
            Column {
                TitleRow(mode)
                Row(
                    Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Search(query, onQuery)
                    Filters(filter, onFilter, Modifier.horizontalScroll(rememberScrollState()))
                }
            }
        }
    }
}

@Composable
private fun Search(
    query: String,
    onQuery: (String) -> Unit,
) {
    val label = stringResource(R.string.status_search)
    val style = MaterialTheme.typography.labelLarge
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        query,
        onQuery,
        Modifier
            .width(150.dp)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label },
        textStyle = style.copy(color = Tokens.Text),
        singleLine = true,
        cursorBrush = SolidColor(Tokens.Link),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    ) { field ->
        val edge = if (focused) BorderStroke(2.dp, Tokens.Link) else BorderStroke(1.dp, Tokens.Outline)
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .border(edge, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) Text(label, style = style, color = Tokens.TextSecondary)
            field()
        }
    }
}

private val FILTERS =
    mapOf(
        StatusFilter.ALL to R.string.filter_all,
        StatusFilter.RECENT to R.string.filter_recent,
        StatusFilter.NEEDS_ANSWER to R.string.status_needs_header,
        StatusFilter.NOT_BACKED_UP to R.string.filter_not_backed_up,
    )

@Composable
private fun Filters(
    current: StatusFilter,
    onFilter: (StatusFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FILTERS.forEach { (filter, label) ->
                FilterChip(
                    selected = filter == current,
                    onClick = { onFilter(filter) },
                    label = { Text(stringResource(label), style = MaterialTheme.typography.labelMedium) },
                    shape = RoundedCornerShape(8.dp),
                    colors =
                        FilterChipDefaults.filterChipColors(
                            containerColor = Tokens.Ground,
                            labelColor = Tokens.TextSecondary,
                            selectedContainerColor = Tokens.Selected,
                            selectedLabelColor = Tokens.Text,
                        ),
                    border = BorderStroke(1.dp, if (filter == current) Tokens.Selected else Tokens.Outline),
                )
            }
        }
    }
}
