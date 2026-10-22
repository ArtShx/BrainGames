package com.example.braingames.games.perilous_path

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.braingames.core.BoardCoordinate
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
    failureMillis: Long,
    configSide: Int,
    configBombs: Int,
    maxBombsFor: (Int) -> Int,
    selectedEndpoint: BoardCoordinate?,
    onStart: (Int, Int) -> Unit,
    onCellTap: (Int, Int) -> Unit,
    onPreviewFinished: () -> Unit,
    onFailureFinished: () -> Unit,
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
            PerilousPhase.Failed -> {
                delay(failureMillis)
                onFailureFinished()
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
                text = "Drag from one highlighted cell to the other. Tap your starting cell to clear the path and redraw.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        val gridGap = 4.dp
        val cellDp = when {
            boardState.rows <= 6 -> 48.dp
            boardState.rows == 7 -> 38.dp
            else -> 36.dp
        }
        val tapsEnabled = phase == PerilousPhase.Playing
        val currentOnCellTap by rememberUpdatedState(onCellTap)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(BoardBackground)
                .padding(gridGap)
                .pointerInput(tapsEnabled, boardState.rows, cellDp, gridGap) {
                    if (!tapsEnabled) return@pointerInput

                    val side = boardState.rows
                    val cellPx = cellDp.toPx()
                    val gapPx = gridGap.toPx()
                    val stepPx = cellPx + gapPx

                    fun cellAt(position: Offset): Pair<Int, Int>? {
                        val contentWidth = side * cellPx + (side - 1) * gapPx
                        val startX = (size.width - contentWidth) / 2f
                        val localX = position.x - startX
                        val localY = position.y
                        if (localX < 0f || localY < 0f) return null

                        val col = (localX / stepPx).toInt()
                        val row = (localY / stepPx).toInt()
                        if (row !in 0 until side || col !in 0 until side) return null
                        if (localX - col * stepPx > cellPx || localY - row * stepPx > cellPx) {
                            return null
                        }
                        return row to col
                    }

                    fun emitSteps(from: Pair<Int, Int>, to: Pair<Int, Int>) {
                        var row = from.first
                        var col = from.second
                        while (row != to.first) {
                            row += if (to.first > row) 1 else -1
                            currentOnCellTap(row, col)
                        }
                        while (col != to.second) {
                            col += if (to.second > col) 1 else -1
                            currentOnCellTap(row, col)
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var lastCell = cellAt(down.position)
                        lastCell?.let { currentOnCellTap(it.first, it.second) }
                        down.consume()

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }

                            val cell = cellAt(change.position)
                            if (cell != null && cell != lastCell) {
                                val previous = lastCell
                                if (previous == null) {
                                    currentOnCellTap(cell.first, cell.second)
                                } else {
                                    emitSteps(previous, cell)
                                }
                                lastCell = cell
                            }
                            change.consume()
                        }
                    }
                }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(gridGap)) {
                boardState.cells.forEachIndexed { rowIndex, row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            gridGap,
                            Alignment.CenterHorizontally
                        )
                    ) {
                        row.forEachIndexed { colIndex, cell ->
                            PerilousCell(
                                value = cell.value,
                                selected = selectedEndpoint?.let {
                                    it.row == rowIndex && it.col == colIndex
                                } == true,
                                size = cellDp,
                                modifier = Modifier.testTag("cell_${rowIndex}_${colIndex}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerilousCell(
    value: String?,
    selected: Boolean,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(perilousCellColor(value, selected)),
        contentAlignment = Alignment.Center
    ) {
        val iconSize = size * 0.45f
        when (value) {
            "S" -> Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = "Start",
                tint = CellIconWhite,
                modifier = Modifier.size(iconSize)
            )
            "E" -> Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = "Goal",
                tint = CellIconWhite,
                modifier = Modifier.size(iconSize)
            )
            "X" -> Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Bomb",
                tint = CellIconWhite,
                modifier = Modifier.size(iconSize)
            )
            "●" -> Box(
                modifier = Modifier
                    .size(size * 0.3f)
                    .clip(CircleShape)
                    .background(CellIconWhite.copy(alpha = 0.9f))
            )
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
            text = "Memorize the bombs, then draw a path between the highlighted cells without touching one.",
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
    PerilousPhase.Failed -> "Bomb hit!"
    PerilousPhase.LevelClear -> "Level cleared!"
    PerilousPhase.GameOver -> "Game over"
    PerilousPhase.Solved -> "Solved!"
}

private val BoardBackground = Color(0xFF0D1421)
private val CellSteelBlue = Color(0xFF3C4B63)
private val CellAccentPink = Color(0xFFFF2F7E)
private val CellAccentDim = Color(0xFF922354)
private val CellPathBlue = Color(0xFF5D80A8)
private val CellBombRed = Color(0xFFB3263F)
private val CellIconWhite = Color(0xFFFFFFFF)

private fun perilousCellColor(value: String?, selected: Boolean): Color = when (value) {
    "X" -> CellBombRed
    "S", "E" -> if (selected) CellAccentPink else CellAccentDim
    "●" -> CellPathBlue
    else -> CellSteelBlue
}
