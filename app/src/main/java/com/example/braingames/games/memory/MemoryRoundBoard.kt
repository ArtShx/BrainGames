package com.example.braingames.games.memory

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.braingames.core.BoardState
import com.example.braingames.ui.games.memory.MemoryViewModel
import kotlinx.coroutines.delay

private val GRID_SIZES = listOf(4, 5, 6, 7, 8)
private const val TAP_TONE_MILLIS = 60
private const val FAILURE_TONE_MILLIS = 250

@Composable
fun MemoryRoundBoard(
    boardState: BoardState,
    phase: MemoryPhase,
    mode: MemoryMode,
    round: Int,
    maxRound: Int?,
    hearts: Int,
    statusText: String,
    previewMillis: Long,
    failureMillis: Long,
    configSide: Int,
    configTargets: Int,
    maxTargetsFor: (Int) -> Int,
    onStart: (MemoryMode, Int, Int) -> Unit,
    onCellTap: (Int, Int) -> Unit,
    onPreviewFinished: () -> Unit,
    onFailureFinished: () -> Unit,
    onEndRun: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MemoryViewModel
) {
    val context = LocalContext.current
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    // System keypress effects are gated by the "Touch sounds" setting and the system
    // volume, which are commonly off on physical devices. ToneGenerator plays on the
    // music stream instead, so it follows media volume.
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()
    }
    DisposableEffect(toneGenerator) {
        onDispose { toneGenerator?.release() }
    }

    fun playTapSound() {
        val generator = toneGenerator
        if (generator == null ||
            !generator.startTone(ToneGenerator.TONE_PROP_BEEP, TAP_TONE_MILLIS)
        ) {
            audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
        }
    }

    fun playFailureSound() {
        val generator = toneGenerator
        if (generator == null ||
            !generator.startTone(ToneGenerator.TONE_PROP_NACK, FAILURE_TONE_MILLIS)
        ) {
            audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_INVALID)
        }
    }

    LaunchedEffect(phase, round) {
        when (phase) {
            MemoryPhase.Preview -> {
                delay(previewMillis)
                onPreviewFinished()
            }
            MemoryPhase.Failed -> {
                playFailureSound()
                delay(failureMillis)
                onFailureFinished()
            }
            MemoryPhase.GameOver -> playFailureSound()
            else -> Unit
        }
    }

    if (phase == MemoryPhase.Setup) {
        MemorySetup(
            modifier = modifier,
            initialMode = mode,
            initialSide = configSide,
            initialTargets = configTargets,
            maxTargetsFor = maxTargetsFor,
            onStart = onStart
        )
        return
    }

    val elapsedTime by viewModel.elapsedTime.collectAsState()
    val side = boardState.rows

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (mode == MemoryMode.Fixed) "Round $round/$maxRound" else "Level $round",
                style = MaterialTheme.typography.titleMedium
            )
            if (mode == MemoryMode.Infinite) {
                TextButton(
                    onClick = onEndRun,
                    modifier = Modifier.testTag("end_run_button")
                ) {
                    Text("End run")
                }
            } else {
                Text(
                    text = "Lives $hearts",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Text(
            text = "Elapsed time: $elapsedTime",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = when (phase) {
                MemoryPhase.Preview -> "Preview..."
                MemoryPhase.Playing -> "Your turn"
                MemoryPhase.Failed -> "Missed!"
                MemoryPhase.GameOver -> "Game over"
                MemoryPhase.Solved -> "Solved!"
                MemoryPhase.Setup -> ""
            },
            style = MaterialTheme.typography.bodyMedium
        )
        if (statusText.isNotBlank()) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(side) { rowIndex ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeat(side) { colIndex ->
                        val cell = boardState.cells[rowIndex][colIndex]
                        val isActive = cell.isHighlighted || cell.value == "●"
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .testTag("cell_${rowIndex}_${colIndex}"),
                            onClick = {
                                if (phase == MemoryPhase.Playing) {
                                    onCellTap(rowIndex, colIndex)
                                    playTapSound()
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                        ) {}
                    }
                }
            }
        }
    }
}

@Composable
private fun MemorySetup(
    modifier: Modifier,
    initialMode: MemoryMode,
    initialSide: Int,
    initialTargets: Int,
    maxTargetsFor: (Int) -> Int,
    onStart: (MemoryMode, Int, Int) -> Unit
) {
    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    var selectedSide by remember(initialSide) { mutableStateOf(initialSide) }
    var selectedTargets by remember(initialTargets) { mutableStateOf(initialTargets) }

    LaunchedEffect(selectedSide) {
        val maxTargets = maxTargetsFor(selectedSide)
        if (selectedTargets > maxTargets) selectedTargets = maxTargets
    }

    val maxTargets = maxTargetsFor(selectedSide)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Memory",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Memorize the highlighted cells, then tap them all after the preview.",
            style = MaterialTheme.typography.bodyMedium
        )

        Text(text = "Mode", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MemoryMode.entries.forEach { mode ->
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
                MemoryMode.Fixed -> "10 rounds at a fixed difficulty."
                MemoryMode.Endless -> "Difficulty rises every round. Survive as long as you can."
                MemoryMode.Infinite ->
                    "No hearts. Clearing a round raises the difficulty; a miss lowers it by one."
            },
            style = MaterialTheme.typography.bodySmall
        )

        Text(
            text = if (selectedMode == MemoryMode.Fixed) "Grid size" else "Starting grid size",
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
            text = if (selectedMode == MemoryMode.Fixed) "Targets" else "Starting targets",
            style = MaterialTheme.typography.titleSmall
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { if (selectedTargets > 1) selectedTargets -= 1 },
                enabled = selectedTargets > 1
            ) {
                Text("-")
            }
            Text(
                text = "$selectedTargets (max $maxTargets)",
                modifier = Modifier
                    .weight(1f)
                    .testTag("target_count"),
                style = MaterialTheme.typography.bodyMedium
            )
            Button(
                onClick = { if (selectedTargets < maxTargets) selectedTargets += 1 },
                enabled = selectedTargets < maxTargets
            ) {
                Text("+")
            }
        }

        Button(
            onClick = { onStart(selectedMode, selectedSide, selectedTargets) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("start_button")
        ) {
            Text("Start")
        }
    }
}
