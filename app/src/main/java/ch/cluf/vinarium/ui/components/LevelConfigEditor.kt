package ch.cluf.vinarium.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.Defaults
import ch.cluf.vinarium.data.model.LevelConfig

@Composable
fun LevelConfigEditor(
    levels: List<LevelConfig>,
    onLevelsChange: (List<LevelConfig>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val totalSlots = levels.sumOf { it.columnsFront + (it.columnsBack ?: 0) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        levels.forEachIndexed { index, level ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.cellar_level_n, index + 1),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (levels.size > 1) {
                            IconButton(
                                onClick = {
                                    onLevelsChange(levels.filterIndexed { i, _ -> i != index })
                                },
                                enabled = enabled,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete),
                                    contentDescription = stringResource(R.string.cellar_remove_level),
                                )
                            }
                        }
                    }
                    NumberStepper(
                        label = stringResource(R.string.cellar_columns_front),
                        value = level.columnsFront,
                        range = 0..Defaults.MAX_COLUMNS,
                        enabled = enabled,
                        onValueChange = { value ->
                            onLevelsChange(
                                levels.mapIndexed { i, item ->
                                    if (i == index) item.copy(columnsFront = value) else item
                                },
                            )
                        },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = level.columnsBack != null,
                            enabled = enabled,
                            onCheckedChange = { checked ->
                                onLevelsChange(
                                    levels.mapIndexed { i, item ->
                                        if (i == index) {
                                            item.copy(
                                                columnsBack = if (checked) Defaults.DEFAULT_COLUMNS_BACK else null,
                                            )
                                        } else {
                                            item
                                        }
                                    },
                                )
                            },
                        )
                        Text(
                            text = stringResource(R.string.cellar_level_back_enabled),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    val back = level.columnsBack
                    if (back != null) {
                        NumberStepper(
                            label = stringResource(R.string.cellar_columns_back),
                            value = back,
                            range = 0..Defaults.MAX_COLUMNS,
                            enabled = enabled,
                            onValueChange = { value ->
                                onLevelsChange(
                                    levels.mapIndexed { i, item ->
                                        if (i == index) item.copy(columnsBack = value) else item
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.cellar_slots_total, totalSlots),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (levels.size < Defaults.MAX_LEVELS) {
                OutlinedButton(
                    onClick = {
                        val template = levels.lastOrNull() ?: LevelConfig(
                            Defaults.DEFAULT_COLUMNS_FRONT,
                            Defaults.DEFAULT_COLUMNS_BACK,
                        )
                        onLevelsChange(levels + template)
                    },
                    enabled = enabled,
                ) {
                    Text(stringResource(R.string.cellar_add_level))
                }
            }
        }
    }
}
