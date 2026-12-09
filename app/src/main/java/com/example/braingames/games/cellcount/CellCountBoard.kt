package com.example.braingames.games.cellcount

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.braingames.core.BoardState
import com.example.braingames.ui.GameResultScreen
import kotlinx.coroutines.delay

private val GRID_SIZES = listOf(4, 5, 6, 7, 8)
private val KEYPAD_ROWS = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf("⌫", "0", "OK")
)
private const val TAP_TONE_MILLIS = 60
private const val CORRECT_TONE_MILLIS = 150
private const val FAILURE_TONE_MILLIS = 250

@Composable
fun CellCountBoard(
    boardState: BoardState,
    phase: CellCountPhase,
    mode: CellCountMode,
    round: Int,
    maxRound: Int?,
    hearts: Int,
    statusText: String,
    previewMillis: Long,
    failureMillis: Long,
    input: String,
    revealedCount: Int,
    correctSubmissions: Int,
    configSide: Int,
    configMaxTargets: Int,
    maxTargetsFor: (Int) -> Int,
    onStart: (CellCountMode, Int, Int) -> Unit,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    onPreviewFinished: () -> Unit,
    onFailureFinished: () -> Unit,
    onEndRun: () -> Unit,
    score: Int,
    elapsedTime: String,
    onRestart: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    // Follow the media stream so the tones still play when "Touch sounds" is off.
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

    fun playCorrectSound() {
        val generator = toneGenerator
        if (generator == null ||
            !generator.startTone(ToneGenerator.TONE_PROP_ACK, CORRECT_TONE_MILLIS)
        ) {
            audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
        }
    }

    LaunchedEffect(correctSubmissions) {
        if (correctSubmissions > 0) {
            playCorrectSound()
        }
    }

    LaunchedEffect(phase, round) {
        when (phase) {
            CellCountPhase.Preview -> {
                delay(previewMillis)
                onPreviewFinished()
            }
            CellCountPhase.Failed -> {
                playFailureSound()
                delay(failureMillis)
                onFailureFinished()
            }
            CellCountPhase.GameOver -> playFailureSound()
            else -> Unit
        }
    }

    if (phase == CellCountPhase.Setup) {
        CellCountSetup(
            modifier = modifier,
            initialMode = mode,
            initialSide = configSide,
            initialTargets = configMaxTargets,
            maxTargetsFor = maxTargetsFor,
            onStart = onStart
        )
        return
    }

    if (phase == CellCountPhase.GameOver ||
        phase == CellCountPhase.Solved ||
        phase == CellCountPhase.RunEnded
    ) {
        GameResultScreen(
            title = when (phase) {
                CellCountPhase.Solved -> "Solved!"
                CellCountPhase.RunEnded -> "Run ended"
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
    val phaseLabel = when (phase) {
        CellCountPhase.Preview -> "Memorize how many cells are highlighted…"
        CellCountPhase.Answering -> "How many cells were highlighted?"
        CellCountPhase.Failed -> "Missed!"
        else -> ""
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(SceneTop, SceneBottom)))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (mode == CellCountMode.Fixed) "Round $round/$maxRound" else "Level $round",
                style = MaterialTheme.typography.labelLarge,
                color = TextDim
            )
            if (mode == CellCountMode.Infinite) {
                TextButton(
                    onClick = onEndRun,
                    modifier = Modifier.testTag("end_run_button")
                ) {
                    Text("End run", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Text(
                    text = "Lives $hearts",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextDim
                )
            }
        }

        Text(
            text = "Time $elapsedTime",
            style = MaterialTheme.typography.bodySmall,
            color = TextDim.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val boardSide = minOf(maxWidth, maxHeight)
            Box(
                modifier = Modifier
                    .size(boardSide)
                    .clip(RoundedCornerShape(6.dp))
                    .background(SceneBoard)
                    .padding(gridGap)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(gridGap)
                ) {
                    boardState.cells.forEachIndexed { rowIndex, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(gridGap)
                        ) {
                            row.forEachIndexed { colIndex, cell ->
                                val isActive = cell.isHighlighted || cell.value == "●"
                                CellCountCell(
                                    active = isActive,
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
        }

        Text(
            // During the failure pause show the correct count instead of the cleared input.
            text = if (phase == CellCountPhase.Failed) {
                revealedCount.toString()
            } else {
                input.ifEmpty { "—" }
            },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("answer_display"),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            KEYPAD_ROWS.forEach { keyRow ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    keyRow.forEach { key ->
                        val keyEnabled = phase == CellCountPhase.Answering &&
                            (key != "OK" || input.isNotEmpty())
                        KeyButton(
                            text = key,
                            enabled = keyEnabled,
                            tag = keyTag(key),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            playTapSound()
                            when (key) {
                                "⌫" -> onBackspace()
                                "OK" -> onSubmit()
                                else -> onDigit(key.toInt())
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = statusText.ifBlank { phaseLabel },
            style = MaterialTheme.typography.bodyMedium,
            color = TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun keyTag(key: String): String = when (key) {
    "⌫" -> "keypad_backspace"
    "OK" -> "keypad_ok"
    else -> "keypad_$key"
}

@Composable
private fun CellCountCell(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) CellTargetBlue else CellSteelBlue)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (active) 0.35f else 0.04f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

@Composable
private fun KeyButton(
    text: String,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.testTag(tag),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = CellSteelBlue,
            contentColor = TextPrimary,
            disabledContainerColor = CellSteelBlue.copy(alpha = 0.55f),
            disabledContentColor = TextPrimary.copy(alpha = 0.5f)
        ),
        contentPadding = PaddingValues(0.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private val SceneTop = Color(0xFF1B2A48)
private val SceneBottom = Color(0xFF2C4067)
private val SceneBoard = Color(0xFF122039)
private val CellSteelBlue = Color(0xFF3A5A74)
private val CellTargetBlue = Color(0xFF4F7A98)
private val TextPrimary = Color(0xFFE6EEFB)
private val TextDim = Color(0xFFB7C7E0)

@Composable
private fun CellCountSetup(
    modifier: Modifier,
    initialMode: CellCountMode,
    initialSide: Int,
    initialTargets: Int,
    maxTargetsFor: (Int) -> Int,
    onStart: (CellCountMode, Int, Int) -> Unit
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
            text = "Cell Count",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Count the highlighted cells during the preview, then type how many there were.",
            style = MaterialTheme.typography.bodyMedium
        )

        Text(text = "Mode", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CellCountMode.entries.forEach { mode ->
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
                CellCountMode.Fixed -> "10 rounds at a fixed difficulty."
                CellCountMode.Endless ->
                    "Difficulty rises every round. Survive as long as you can."
                CellCountMode.Infinite ->
                    "No hearts. Clearing a round raises the difficulty; a miss lowers it by one."
            },
            style = MaterialTheme.typography.bodySmall
        )

        Text(
            text = if (selectedMode == CellCountMode.Fixed) "Grid size" else "Starting grid size",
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
            text = if (selectedMode == CellCountMode.Fixed) "Max targets" else "Starting max targets",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = "The exact count varies each round, up to this maximum.",
            style = MaterialTheme.typography.bodySmall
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
