package com.example.braingames.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.sharp.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.braingames.R
import com.example.braingames.core.BoardState
import com.example.braingames.core.Difficulty
import com.example.braingames.core.GameResult
import com.example.braingames.core.GameType
import com.example.braingames.games.cellcount.CellCountBoard
import com.example.braingames.games.math.MathBoard
import com.example.braingames.games.memory.MemoryBoardMapper
import com.example.braingames.games.memory.MemoryRoundBoard
import com.example.braingames.games.perilous_path.PerilousPathBoard
import com.example.braingames.games.simon.SimonSaysRoundBoard
import com.example.braingames.games.queens.QueensBoardMapper
import com.example.braingames.games.tango.TangoBoardMapper
import com.example.braingames.games.zip.ZipBoardMapper
import com.example.braingames.ui.games.cellcount.CellCountViewModel
import com.example.braingames.ui.games.math.MathViewModel
import com.example.braingames.ui.games.memory.MemoryViewModel
import com.example.braingames.ui.games.perilous_path.PerilousPathViewModel
import com.example.braingames.ui.games.simonsays.SimonSaysViewModel

@Composable
fun BrainGamesApp() {
    var selectedGame by remember { mutableStateOf<GameType?>(null) }
    var selectedDifficulty by remember { mutableStateOf(Difficulty.Easy) }
    var highscoreView by remember { mutableStateOf(false) }

    if (selectedGame == null) {
        HomeScreen(
            selectedDifficulty = selectedDifficulty,
            onDifficultySelected = { selectedDifficulty = it },
            onGameSelected = { selectedGame = it }
        )
    } else {
        GameScreen(
            gameType = selectedGame!!,
            difficulty = selectedDifficulty,
            onBack = { if (highscoreView) highscoreView = false else selectedGame = null },
            onHighScoreClick = { highscoreView = true },
            isShowingHighScore = highscoreView

        )
    }
}

@Composable
fun HomeScreen(
    selectedDifficulty: Difficulty,
    onDifficultySelected: (Difficulty) -> Unit,
    onGameSelected: (GameType) -> Unit
) {
    val games = remember { GameType.entries }

    Scaffold(
        topBar = {
            GameTopBar(title = "Brain Games")
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "Pick a game",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
//            item {
//                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
//                    Difficulty.entries.forEach { difficulty ->
//                        AssistChip(
//                            onClick = { onDifficultySelected(difficulty) },
//                            label = { Text(difficulty.name) },
//                            colors = AssistChipDefaults.assistChipColors(
//                                containerColor = if (difficulty == selectedDifficulty) {
//                                    MaterialTheme.colorScheme.primaryContainer
//                                } else {
//                                    MaterialTheme.colorScheme.surfaceVariant
//                                }
//                            )
//                        )
//                    }
//                }
//            }
            items(games) { game ->
                GameCard(game = game, onClick = { onGameSelected(game) })
            }
        }
    }
}

@Composable
private fun GameCard(game: GameType, onClick: () -> Unit) {
    val context = LocalContext.current
    val thumbnail = remember(game) {
        game.rawThumbnailRes()?.let { res ->
            BitmapFactory.decodeResource(context.resources, res)?.asImageBitmap()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("play_${game.name}")
            .clickable(enabled = game.isImplemented()) { onClick() }
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = game.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = game.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = game.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (!game.isImplemented()) {
                    Text(
                        text = "Coming Soon",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun GameType.rawThumbnailRes(): Int? = when (this) {
    GameType.Memory -> R.raw.memory
    GameType.SimonSays -> R.raw.simonsays
    GameType.PerilousPath -> R.raw.perilous_path
    GameType.Queens -> null
    GameType.Zip -> null
    GameType.Tango -> null
    GameType.Math -> R.raw.math
    GameType.CellCount -> null
}

@Composable
fun GameScreen(
    gameType: GameType,
    difficulty: Difficulty,
    onBack: () -> Unit,
    onHighScoreClick: () -> Unit,
    isShowingHighScore: Boolean
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val viewModel = remember(gameType, difficulty) {
        when (gameType) {
            GameType.Memory -> MemoryViewModel(context)
            GameType.SimonSays -> SimonSaysViewModel(context)
            GameType.PerilousPath -> PerilousPathViewModel(context)
            GameType.Math -> MathViewModel(context)
            GameType.CellCount -> CellCountViewModel(context)
            else -> TODO("Not implemented yet")
        }
    }

    val snapshot by viewModel.snapshot.collectAsState()
    val elapsedSeconds by viewModel.elapsedTime.collectAsState()
    val elapsedTime = viewModel.formatTime(elapsedSeconds)
    val hasBuiltInResultScreen = viewModel is MathViewModel ||
        viewModel is MemoryViewModel ||
        viewModel is PerilousPathViewModel ||
        viewModel is SimonSaysViewModel ||
        viewModel is CellCountViewModel
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
//        viewModel.snapshot.collectLatest {
//            if (it.gameResult is GameResult.InvalidMove) {
//                snackbarHostState.showSnackbar("Invalid move for this game.")
//            }
//        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            GameTopBar(
                title = gameType.name,
                onBack = onBack,
                onHighScoreClick = if (isShowingHighScore) null else onHighScoreClick
            )
        }
    ) { innerPadding ->
        if (isShowingHighScore) {
            HighScoreScreen(
                gameType = gameType,
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (viewModel is MemoryViewModel) {
                    MemoryRoundBoard(
                        boardState = snapshot.boardState,
                        phase = viewModel.getPhase(),
                        mode = viewModel.getMode(),
                        round = viewModel.getMemoryRound(),
                        maxRound = viewModel.getMemoryMaxRound(),
                        hearts = viewModel.getMemoryHearts(),
                        statusText = viewModel.getMemoryStatusText(),
                        previewMillis = viewModel.getMemoryPreviewMillis(),
                        failureMillis = viewModel.getMemoryFailureMillis(),
                        configSide = viewModel.getConfigSide(),
                        configTargets = viewModel.getConfigTargets(),
                        maxTargetsFor = viewModel::getMaxTargetsFor,
                        onStart = viewModel::startGame,
                        onCellTap = viewModel::onCellTap,
                        onPreviewFinished = viewModel::onMemoryPreviewFinished,
                        onFailureFinished = viewModel::onMemoryFailureFinished,
                        onEndRun = viewModel::endInfiniteRun,
                        score = viewModel.getClearedLevels(),
                        elapsedTime = elapsedTime,
                        onRestart = viewModel::onReset,
                        onMenu = onBack
                    )
                } else if (viewModel is PerilousPathViewModel) {
                    PerilousPathBoard(
                        boardState = snapshot.boardState,
                        phase = viewModel.getPhase(),
                        mode = viewModel.getMode(),
                        round = viewModel.getPerilousRound(),
                        maxRound = viewModel.getPerilousMaxRound(),
                        lives = viewModel.getPerilousLives(),
                        statusText = viewModel.getPerilousStatusText(),
                        previewMillis = viewModel.getPreviewMillis(),
                        levelClearMillis = viewModel.getLevelClearMillis(),
                        failureMillis = viewModel.getFailureMillis(),
                        configSide = viewModel.getConfigSide(),
                        configBombs = viewModel.getConfigBombs(),
                        maxBombsFor = viewModel::getMaxBombsFor,
                        onStart = viewModel::startGame,
                        onCellTap = viewModel::onCellTap,
                        onPreviewFinished = viewModel::onPerilousPreviewFinished,
                        onFailureFinished = viewModel::onPerilousFailureFinished,
                        onLevelClearFinished = viewModel::onPerilousLevelClearFinished,
                        onEndRun = viewModel::endInfiniteRun,
                        score = viewModel.getClearedLevels(),
                        elapsedTime = elapsedTime,
                        onRestart = viewModel::onReset,
                        onMenu = onBack
                    )
                } else if (viewModel is MathViewModel) {
                    MathBoard(
                        boardState = snapshot.boardState,
                        phase = viewModel.getPhase(),
                        answerMode = viewModel.getAnswerMode(),
                        prompt = viewModel.getPrompt(),
                        statement = viewModel.getStatement(),
                        config = viewModel.getConfig(),
                        lives = viewModel.getLives(),
                        correctCount = viewModel.getCorrectCount(),
                        questionNumber = viewModel.getQuestionNumber(),
                        statusText = viewModel.getStatusText(),
                        elapsedTime = elapsedTime,
                        thinkingMillis = viewModel.getThinkingMillis(),
                        failureMillis = viewModel.getFailureMillis(),
                        onStart = viewModel::startGame,
                        onCellTap = viewModel::onCellTap,
                        onTimeExpired = viewModel::onMathTimeExpired,
                        onFailureFinished = viewModel::onMathFailureFinished,
                        onRestart = viewModel::onReset,
                        onMenu = onBack
                    )
                } else if (viewModel is SimonSaysViewModel) {
                    SimonSaysRoundBoard(
                        boardState = snapshot.boardState,
                        sequence = viewModel.getSimonSequence(),
                        targetLength = viewModel.getSimonRound(),
                        maxLength = viewModel.getSimonMaxRound(),
                        hearts = viewModel.getSimonHearts(),
                        isPlaybackPhase = viewModel.isSimonPlaybackActive(),
                        playbackEpoch = viewModel.getSimonPlaybackEpoch(),
                        highlightStepMillis = viewModel.getSimonStepHighlightMillis(),
                        gapMillis = viewModel.getSimonStepGapMillis(),
                        statusText = viewModel.getSimonStatusText(),
                        onCellTap = viewModel::onCellTap,
                        onPlaybackTick = viewModel::onSimonPlaybackTick,
                        onPlaybackFinished = viewModel::onSimonPlaybackFinished,
                        isFinished = viewModel.isGameFinished(),
                        isSolved = snapshot.gameResult is GameResult.Solved,
                        score = viewModel.getSimonRound(),
                        elapsedTime = elapsedTime,
                        onRestart = viewModel::onReset,
                        onMenu = onBack

                    )
                } else if (viewModel is CellCountViewModel) {
                    val input by viewModel.input.collectAsState()
                    CellCountBoard(
                        boardState = snapshot.boardState,
                        phase = viewModel.getPhase(),
                        mode = viewModel.getMode(),
                        round = viewModel.getCellCountRound(),
                        maxRound = viewModel.getCellCountMaxRound(),
                        hearts = viewModel.getCellCountHearts(),
                        statusText = viewModel.getCellCountStatusText(),
                        previewMillis = viewModel.getCellCountPreviewMillis(),
                        failureMillis = viewModel.getCellCountFailureMillis(),
                        input = input,
                        revealedCount = viewModel.getRevealedCount(),
                        correctSubmissions = viewModel.getCorrectSubmissions(),
                        configSide = viewModel.getConfigSide(),
                        configMaxTargets = viewModel.getConfigMaxTargets(),
                        maxTargetsFor = viewModel::getMaxTargetsFor,
                        onStart = viewModel::startGame,
                        onDigit = viewModel::onDigitPressed,
                        onBackspace = viewModel::onBackspacePressed,
                        onSubmit = viewModel::onSubmitPressed,
                        onPreviewFinished = viewModel::onCellCountPreviewFinished,
                        onFailureFinished = viewModel::onCellCountFailureFinished,
                        onEndRun = viewModel::endInfiniteRun,
                        score = viewModel.getClearedLevels(),
                        elapsedTime = elapsedTime,
                        onRestart = viewModel::onReset,
                        onMenu = onBack
                    )
                } else {
                    BoardGrid(
                        boardState = snapshot.boardState,
                        gameType = gameType,
                        onCellTap = viewModel::onCellTap
                    )
                }

                if (!hasBuiltInResultScreen && snapshot.gameResult is GameResult.Solved) {
                    Text(
                        text = "Solved!",
                        modifier = Modifier.testTag("solved_banner"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (viewModel.isGameFinished()) {
                    viewModel.onGameFinished()
                    // Games with their own end-of-run summary render the restart/menu actions.
                    if (!hasBuiltInResultScreen) {
                        Button(
                            onClick = { viewModel.onPlayAgain() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("play_again_button")
                        ) {
                            Text("Play Again")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    onSettingsClick: (() -> Boolean)? = null,
    onHighScoreClick: (() -> Unit)? = null

) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            }
        },
        actions = {
            if (onHighScoreClick != null) {
                IconButton(onClick = onHighScoreClick) {
                    Icon(
                        imageVector = Icons.Sharp.Star,
                        contentDescription = "HighScore"
                    )

                }
            }
            IconButton(onClick = {}) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings"
                )
            }

        }
    )
}

@Composable
fun BoardGrid(
    boardState: BoardState,
    gameType: GameType,
    onCellTap: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        boardState.cells.forEachIndexed { rowIndex, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                row.forEachIndexed { colIndex, cell ->
                    Card(
                        modifier = Modifier.size(56.dp),
                        onClick = { onCellTap(rowIndex, colIndex) },
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (cell.isHighlighted) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                when (gameType) {
                                    GameType.Memory -> MemoryBoardMapper.mapCellDisplay(cell)
                                    GameType.SimonSays -> ""
                                    GameType.Queens -> QueensBoardMapper.mapCellDisplay(cell)
                                    GameType.Zip -> ZipBoardMapper.mapCellDisplay(cell)
                                    GameType.Tango -> TangoBoardMapper.mapCellDisplay(cell)
                                    GameType.PerilousPath -> ""
                                    GameType.Math -> ""
                                    GameType.CellCount -> ""
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GameActionBar(onReset: () -> Unit, onUndo: () -> Unit, onHint: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(onClick = onReset, modifier = Modifier.weight(1f)) {
            Text("Reset")
        }
        Button(onClick = onHint, modifier = Modifier.weight(1f)) {
            Text("Hint")
        }
        Button(onClick = onUndo, modifier = Modifier.weight(1f)) {
            Text("Undo")
        }
    }
}
