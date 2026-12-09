package com.example.braingames.games.simon

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.example.braingames.R
import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.GameSnapshot
import com.example.braingames.ui.GameResultScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue

private val SceneTop = Color(0xFF1B2A48)
private val SceneBottom = Color(0xFF2C4067)
private val SceneBoard = Color(0xFF122039)
private val TextDim = Color(0xFFB7C7E0)

private fun simonLitColor(row: Int, col: Int): Color = when {
    row == 0 && col == 0 -> Color(0xFF3FB950) // green, top-left
    row == 0 -> Color(0xFFE5484D) // red, top-right
    col == 0 -> Color(0xFFF2C94C) // yellow, bottom-left
    else -> Color(0xFF4A90E2) // blue, bottom-right
}

private fun simonDimColor(row: Int, col: Int): Color = when {
    row == 0 && col == 0 -> Color(0xFF1B3B29) // green
    row == 0 -> Color(0xFF4A1A22) // red
    col == 0 -> Color(0xFF4C3E16) // yellow
    else -> Color(0xFF1A3550) // blue
}

@Composable
fun SimonSaysRoundBoard(
    boardState: BoardState,
    sequence: List<BoardCoordinate>,
    targetLength: Int,
    maxLength: Int,
    hearts: Int,
    isPlaybackPhase: Boolean,
    playbackEpoch: Int,
    highlightStepMillis: Long,
    gapMillis: Long,
    statusText: String,
    onCellTap: (Int, Int) -> MutableStateFlow<GameSnapshot>,
    onPlaybackTick: (Int?) -> Unit,
    onPlaybackFinished: () -> Unit,
    isFinished: Boolean,
    isSolved: Boolean,
    score: Int,
    elapsedTime: String,
    onRestart: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val phaseState = rememberUpdatedState(isPlaybackPhase)
    val scope = rememberCoroutineScope() // Get a scope tied to this Composable's lifecycle
    var cellClickEnabled by remember { mutableStateOf(true) }

    // Audio
    // remember the SoundPool
    val context = LocalContext.current
    val soundPool = remember {
        SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
    }
    val sound1 = remember { soundPool.load(context, R.raw.simon1, 1) }
    val sound2 = remember { soundPool.load(context, R.raw.simon2, 1) }
    val sound3 = remember { soundPool.load(context, R.raw.simon3, 1) }
    val sound4 = remember { soundPool.load(context, R.raw.simon4, 1) }
    val sound_pass = remember { soundPool.load(context, R.raw.up, 1) }


    //val users: List<User> = userDao.getAll()


    LaunchedEffect(cellClickEnabled) {
        Log.d("SimonSaysRoundBoard", "LaunchedEffect cellClickEnabled $cellClickEnabled")
    }

    LaunchedEffect(phaseState) {
        Log.d("SimonSaysRoundBoard", "LaunchedEffect phaseState ${phaseState.value}")
    }

    LaunchedEffect(playbackEpoch) {
        // playback cells
        Log.d("SimonSaysRoundBoard", "LaunchedEffect playbackEpoch ${phaseState.value}")
        if (!phaseState.value) return@LaunchedEffect
        if (sequence.isEmpty()) {
            onPlaybackFinished()
            return@LaunchedEffect
        }
        cellClickEnabled = false

        delay(500)
        if (sequence.size > 1)
            soundPool.play(sound_pass, 1f, 1f, 0, 0, 1f)

        Log.d("SimonSaysRoundBoard", "Playback")
        delay(600)
        for ((i, cell) in sequence.withIndex()) {
            onPlaybackTick(i)

            val sound: Int
            if (cell.row == 0 && cell.col == 0) {
                sound = sound1
            } else if (cell.row == 0 && cell.col == 1) {
                sound = sound2
            } else if (cell.row == 1 && cell.col == 0) {
                sound = sound3
            } else {
                sound = sound4
            }
            soundPool.play(sound, 1f, 1f, 0, 0, 1f)
            delay(highlightStepMillis)
            onPlaybackTick(null)
            delay(gapMillis)
        }
        onPlaybackFinished()
        cellClickEnabled = true
    }

    DisposableEffect(Unit) {
        onDispose {
            soundPool.release()
        }
    }

    if (isFinished) {
        GameResultScreen(
            title = if (isSolved) "Solved!" else "Game over",
            score = score,
            elapsedTime = elapsedTime,
            onRestart = onRestart,
            onMenu = onMenu,
            modifier = modifier
        )
        return
    }

    val gridGap = 6.dp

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
                text = "Round $targetLength/$maxLength",
                style = MaterialTheme.typography.labelLarge,
                color = TextDim
            )
            Text(
                text = "Hearts $hearts",
                style = MaterialTheme.typography.labelLarge,
                color = TextDim
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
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
                            SimonCell(
                                row = rowIndex,
                                col = colIndex,
                                active = isActive,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                onClick = {
                                    scope.launch {
                                        if (cellClickEnabled) {
                                            cellClickEnabled = false
                                            val snapshot = onCellTap(rowIndex, colIndex)
                                            if (!snapshot.value.earlyReturn) {
                                                val sound: Int
                                                if (rowIndex == 0 && colIndex == 0) {
                                                    sound = sound1
                                                } else if (rowIndex == 0 && colIndex == 1) {
                                                    sound = sound2
                                                } else if (rowIndex == 1 && colIndex == 0) {
                                                    sound = sound3
                                                } else {
                                                    sound = sound4
                                                }
                                                soundPool.play(sound, 1f, 1f, 0, 0, 1f)
                                                delay(420)
                                                Log.d(
                                                    "SimonSaysRoundBoard",
                                                    "mistake ${snapshot.value.isMistake} $sound"
                                                )
                                                if (snapshot.value.isMistake == false) {
                                                    delay(100)
                                                    soundPool.play(sound_pass, 1f, 1f, 0, 0, 1f)
                                                    delay(500)
                                                }
                                            }
                                            cellClickEnabled = true
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = statusText.ifBlank {
                if (isPlaybackPhase) "Watch the pattern…" else "Your turn — tap in order"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SimonCell(
    row: Int,
    col: Int,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) simonLitColor(row, col) else simonDimColor(row, col))
            .clickable(onClick = onClick)
    ) {
        if (active) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.26f)
                    .background(Color.White.copy(alpha = 0.9f), CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.05f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
    }
}
