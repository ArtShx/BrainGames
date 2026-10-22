package com.example.braingames.games.perilous_path

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.braingames.core.BoardState
import com.example.braingames.ui.games.perilous_path.PerilousPathViewModel
import kotlinx.coroutines.delay

private val GRID_SIZES = listOf(4, 5, 6, 7, 8)

@Composable
fun PerilousPathBoard(
    boardState: BoardState,
    phase: PerilousPhase,
    round: Int,
    maxRound: Int,
    lives: Int,
    statusText: String,
    previewMillis: Long,
    levelClearMillis: Long,
    configSide: Int,
    configBombs: Int,
    maxBombsFor: (Int) -> Int,
    onStart: (Int, Int) -> Unit,
    onCellTap: (Int, Int) -> Unit,
    onPreviewFinished: () -> Unit,
    onLevelClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PerilousPathViewModel,
) {
    LaunchedEffect(phase, round) {
        when (phase) {
            PerilousPhase.Preview -> {
                delay(previewMillis)
                onPreviewFinished()
            }
            PerilousPhase.LevelClear -> {
                delay(levelClearMillis)
                onLevelClearFinished()
            }
            else -> Unit
        }
    }

    if (phase == PerilousPhase.Setup) {
        PerilousSetup(
            modifier = modifier,
            initialSide = configSide,
            initialBombs = configBombs,
            maxBombsFor = maxBombsFor,
            onStart = onStart
        )
        return
    }

    val elapsedTime by viewModel.elapsedTime.collectAsState()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Round $round/$maxRound",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Lives: $lives",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "Bombs: $configBombs",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "Elapsed time: $elapsedTime",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = phaseLabel(phase),
            style = MaterialTheme.typography.bodyMedium
        )
        if (statusText.isNotBlank()) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (phase == PerilousPhase.Playing) {
            Text(
                text = "Connect S to E. Tap S to clear your path and redraw.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        val cellDp = if (boardState.rows <= 6) 48.dp else 40.dp
        val tapsEnabled = phase == PerilousPhase.Playing

        boardState.cells.forEachIndexed { rowIndex, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                row.forEachIndexed { colIndex, cell ->
                    Card(
                        modifier = Modifier
                            .size(cellDp)
                            .testTag("cell_${rowIndex}_${colIndex}"),
                        enabled = tapsEnabled,
                        onClick = { onCellTap(rowIndex, colIndex) },
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = perilousCellColor(cell.value)
                        )
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = cell.value ?: "")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerilousSetup(
    modifier: Modifier,
    initialSide: Int,
    initialBombs: Int,
    maxBombsFor: (Int) -> Int,
    onStart: (Int, Int) -> Unit
) {
    var selectedSide by remember(initialSide) { mutableStateOf(initialSide) }
    var selectedBombs by remember(initialBombs) { mutableStateOf(initialBombs) }

    LaunchedEffect(selectedSide) {
        val maxBombs = maxBombsFor(selectedSide)
        if (selectedBombs > maxBombs) selectedBombs = maxBombs
    }

    val maxBombs = maxBombsFor(selectedSide)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Perilous Path",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Memorize the bombs, then draw a path from S to E without touching one.",
            style = MaterialTheme.typography.bodyMedium
        )

        Text(text = "Grid size", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GRID_SIZES.forEach { side ->
                Button(
                    onClick = { selectedSide = side },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("grid_size_$side"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (side == selectedSide) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (side == selectedSide) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                ) {
                    Text(text = "$side")
                }
            }
        }

        Text(text = "Bombs", style = MaterialTheme.typography.titleSmall)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { if (selectedBombs > 1) selectedBombs -= 1 },
                enabled = selectedBombs > 1
            ) {
                Text("-")
            }
            Text(
                text = "$selectedBombs (max $maxBombs)",
                modifier = Modifier
                    .weight(1f)
                    .testTag("bomb_count"),
                style = MaterialTheme.typography.bodyMedium
            )
            Button(
                onClick = { if (selectedBombs < maxBombs) selectedBombs += 1 },
                enabled = selectedBombs < maxBombs
            ) {
                Text("+")
            }
        }

        Button(
            onClick = { onStart(selectedSide, selectedBombs) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("start_button")
        ) {
            Text("Start")
        }
    }
}

private fun phaseLabel(phase: PerilousPhase): String = when (phase) {
    PerilousPhase.Setup -> ""
    PerilousPhase.Preview -> "Memorize the bombs..."
    PerilousPhase.Playing -> "Your turn"
    PerilousPhase.LevelClear -> "Level cleared!"
    PerilousPhase.GameOver -> "Game over"
    PerilousPhase.Solved -> "Solved!"
}

@Composable
private fun perilousCellColor(value: String?): Color = when (value) {
    "X" -> MaterialTheme.colorScheme.errorContainer
    "S" -> MaterialTheme.colorScheme.tertiaryContainer
    "E" -> MaterialTheme.colorScheme.secondaryContainer
    "●" -> MaterialTheme.colorScheme.primaryContainer
    else -> MaterialTheme.colorScheme.surfaceVariant
}
