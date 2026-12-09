package com.example.braingames.games.perilous_path

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.media.ToneGenerator
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.braingames.R
import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.ui.GameResultScreen
import kotlinx.coroutines.delay

private val GRID_SIZES = listOf(4, 5, 6, 7, 8)
private const val TAP_TONE_MILLIS = 60

@Composable
fun PerilousPathBoard(
    boardState: BoardState,
    phase: PerilousPhase,
    mode: PerilousMode,
    round: Int,
    maxRound: Int?,
    lives: Int,
    statusText: String,
    previewMillis: Long,
    levelClearMillis: Long,
    failureMillis: Long,
    configSide: Int,
    configBombs: Int,
    maxBombsFor: (Int) -> Int,
    onStart: (PerilousMode, Int, Int) -> Unit,
    onCellTap: (Int, Int) -> Unit,
    onPreviewFinished: () -> Unit,
    onFailureFinished: () -> Unit,
    onLevelClearFinished: () -> Unit,
    onEndRun: () -> Unit,
    score: Int,
    elapsedTime: String,
    onRestart: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val soundPool = remember {
        SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
    }
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    // System keypress effects are gated by the "Touch sounds" setting and the system
    // volume, which are commonly off on physical devices. ToneGenerator plays on the
    // music stream instead, so it follows media volume.
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()
    }
    val roundClearSound = remember { soundPool.load(context, R.raw.up, 1) }

    DisposableEffect(Unit) {
        onDispose {
            soundPool.release()
            toneGenerator?.release()
        }
    }

    fun playTapSound() {
        val generator = toneGenerator
        if (generator == null ||
            !generator.startTone(ToneGenerator.TONE_PROP_BEEP, TAP_TONE_MILLIS)
        ) {
            audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
        }
    }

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
                soundPool.play(roundClearSound, 1f, 1f, 0, 0, 1f)
                delay(levelClearMillis)
                onLevelClearFinished()
            }
            else -> Unit
        }
    }

    if (phase == PerilousPhase.Setup) {
        PerilousSetup(
            modifier = modifier,
            initialMode = mode,
            initialSide = configSide,
            initialBombs = configBombs,
            maxBombsFor = maxBombsFor,
            onStart = onStart
        )
        return
    }

    if (phase == PerilousPhase.GameOver ||
        phase == PerilousPhase.Solved ||
        phase == PerilousPhase.RunEnded
    ) {
        GameResultScreen(
            title = when (phase) {
                PerilousPhase.Solved -> "Solved!"
                PerilousPhase.RunEnded -> "Run ended"
                else -> "Game over"
            },
            score = score,
            elapsedTime = elapsedTime,
            onRestart = onRestart,
            onMenu = onMenu,
            modifier = modifier
        )
        return
    }

    val gridGap = 4.dp
    val tapsEnabled = phase == PerilousPhase.Playing
    val currentOnCellTap by rememberUpdatedState(onCellTap)
    val side = boardState.rows

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(SceneTop, SceneBottom)))
            .padding(horizontal = 8.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (mode == PerilousMode.Fixed) "Round $round/$maxRound" else "Level $round",
                style = MaterialTheme.typography.labelLarge,
                color = TextDim
            )
            if (mode == PerilousMode.Infinite) {
                TextButton(
                    onClick = onEndRun,
                    modifier = Modifier.testTag("end_run_button")
                ) {
                    Text("End run", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Text(
                    text = "Lives $lives",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextDim
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(BoardBackground)
                .padding(gridGap)
                .pointerInput(tapsEnabled, side, gridGap) {
                    if (!tapsEnabled) return@pointerInput

                    val gapPx = gridGap.toPx()
                    val cellPx = (size.width - (side - 1) * gapPx) / side
                    val stepPx = cellPx + gapPx

                    fun cellAt(position: Offset): Pair<Int, Int>? {
                        val x = position.x
                        val y = position.y
                        if (x < 0f || y < 0f) return null

                        val col = (x / stepPx).toInt()
                        val row = (y / stepPx).toInt()
                        if (row !in 0 until side || col !in 0 until side) return null
                        if (x - col * stepPx > cellPx || y - row * stepPx > cellPx) {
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
                            playTapSound()
                        }
                        while (col != to.second) {
                            col += if (to.second > col) 1 else -1
                            currentOnCellTap(row, col)
                            playTapSound()
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var lastCell = cellAt(down.position)
                        lastCell?.let {
                            currentOnCellTap(it.first, it.second)
                            playTapSound()
                        }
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
                                    playTapSound()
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
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(gridGap)
            ) {
                repeat(side) { rowIndex ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(gridGap)
                    ) {
                        repeat(side) { colIndex ->
                            val cell = boardState.cells[rowIndex][colIndex]
                            PerilousCell(
                                value = cell.value,
                                selected = cell.isSelected,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .testTag("cell_${rowIndex}_${colIndex}")
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = TextDim.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PerilousCell(
    value: String?,
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(perilousCellColor(value)),
        contentAlignment = Alignment.Center
    ) {
        when (value) {
            "S", "E" -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.95f)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    CellIconWhite.copy(alpha = if (selected) 0.4f else 0.12f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.42f)
                        .background(
                            color = if (selected) CellIconWhite
                            else CellIconWhite.copy(alpha = 0.55f),
                            shape = CircleShape
                        )
                )
            }
            "X" -> Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Bomb",
                tint = CellIconWhite,
                modifier = Modifier.fillMaxSize(0.45f)
            )
            "●" -> Box(
                modifier = Modifier
                    .fillMaxSize(0.24f)
                    .background(CellIconWhite.copy(alpha = 0.9f), CircleShape)
            )
        }
    }
}

@Composable
private fun PerilousSetup(
    modifier: Modifier,
    initialMode: PerilousMode,
    initialSide: Int,
    initialBombs: Int,
    maxBombsFor: (Int) -> Int,
    onStart: (PerilousMode, Int, Int) -> Unit
) {
    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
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

        Text(text = "Mode", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PerilousMode.entries.forEach { mode ->
                Button(
                    onClick = { selectedMode = mode },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_${mode.name.lowercase()}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (mode == selectedMode) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (mode == selectedMode) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                ) {
                    Text(text = mode.name)
                }
            }
        }
        Text(
            text = when (selectedMode) {
                PerilousMode.Fixed -> "10 levels at a fixed difficulty."
                PerilousMode.Endless -> "Difficulty rises every level. Survive as long as you can."
                PerilousMode.Infinite ->
                    "No lives. Clearing a level raises the difficulty; a bomb lowers it by one."
            },
            style = MaterialTheme.typography.bodySmall
        )

        Text(
            text = if (selectedMode == PerilousMode.Fixed) "Grid size" else "Starting grid size",
            style = MaterialTheme.typography.titleSmall
        )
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

        Text(
            text = if (selectedMode == PerilousMode.Fixed) "Bombs" else "Starting bombs",
            style = MaterialTheme.typography.titleSmall
        )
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
            onClick = { onStart(selectedMode, selectedSide, selectedBombs) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("start_button")
        ) {
            Text("Start")
        }
    }
}

private val SceneTop = Color(0xFF1B2A48)
private val SceneBottom = Color(0xFF2C4067)
private val BoardBackground = Color(0xFF122039)
private val CellSteelBlue = Color(0xFF3A5A74)
private val CellPathBlue = Color(0xFF4F7A98)
private val CellBombRed = Color(0xFF9E2437)
private val CellIconWhite = Color(0xFFFFFFFF)
private val TextDim = Color(0xFFB7C7E0)

private fun perilousCellColor(value: String?): Color = when (value) {
    "X" -> CellBombRed
    "●" -> CellPathBlue
    else -> CellSteelBlue
}
