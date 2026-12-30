package com.omnidroid.app.mobile.feature.gamedetails

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.chromeMutedContentColor

/** The Child CHDs tab: each child CHD of the game, turned on to play it in place of its disc. */
@Composable
internal fun ChildChdsContent(
    modifier: Modifier,
    children: List<ChildChds.Child>,
    onToggle: (ChildChds.Child, Boolean) -> Unit,
) {
    Column(
        modifier = modifier.padding(top = 2.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.child_chds_hint),
            style = MaterialTheme.typography.labelSmall,
            color = chromeMutedContentColor.copy(alpha = 0.8f),
        )
        children.forEach { child ->
            // The tags in the name stay, since they often are what tells the versions apart.
            AddonRow(
                name = child.file.fileName.substringBeforeLast('.'),
                subtitle = stringResource(R.string.child_chd_parent, child.discName.substringBeforeLast('.')),
                checked = child.file.isEnabled,
                onToggle = { onToggle(child, it) },
            )
        }
    }
}
