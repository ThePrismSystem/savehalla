package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.savehalla.R

/** The last step; its button sits at the bottom of the page. */
@Composable
internal fun ColumnScope.StartStep() {
    Body(stringResource(R.string.setup_start_body))
}
