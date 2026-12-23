package com.sumizuri.app.feature.title.info

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sumizuri.app.ui.kit.glass.glassOn
import com.sumizuri.app.ui.kit.glass.glassPane

// The genres as small outlined tags that wrap onto more lines.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenreChips(genres: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (genre in genres) {
            Surface(
                Modifier.glassPane(MaterialTheme.shapes.small),
                shape = MaterialTheme.shapes.small,
                color = if (glassOn) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant).takeUnless { glassOn },
            ) {
                Text(
                    genre,
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
