// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * A column at least as tall as the space it is given, that scrolls when its content is taller, such
 * as a phone in landscape or with the keyboard open (#698). Used by the conversation's empty and
 * error states, centred, and by the auth screens, from the top with a weighted spacer that pushes
 * their bottom text down on a tall screen.
 *
 * Because the column is at least as tall as that space, a centred [verticalArrangement] still
 * places the content in the middle, and a weighted child still gets the room left; only when the
 * content is taller does the column grow and scroll.
 *
 * @param modifier applied to the space the state is given, such as `Modifier.fillMaxSize()`.
 * @param scrollModifier applied before the scroll, so it changes only the visible part: such as
 *   `Modifier.imePadding()`, which makes room for the keyboard without shrinking the minimum
 *   height.
 * @param contentModifier applied to the scrolling column itself, inside its minimum height: its
 *   padding and test tag.
 * @param scrollState where the column is scrolled. Remember it above the state to keep the position
 *   when the state leaves and comes back, such as during a retry.
 */
@Composable
fun ScrollingStateColumn(
    modifier: Modifier = Modifier,
    scrollModifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Center,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.() -> Unit,
) {
  BoxWithConstraints(modifier = modifier) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .then(scrollModifier)
                .verticalScroll(scrollState)
                .heightIn(min = maxHeight)
                .then(contentModifier),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
  }
}
