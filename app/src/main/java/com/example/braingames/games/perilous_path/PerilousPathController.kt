package com.example.braingames.games.perilous_path

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.GameResult
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.database.entity.HighScore
import com.example.braingames.games.interfaces.GameController
import kotlin.random.Random

class PerilousPathController(
    override val engine: PerilousPathEngine,
    private val random: Random = Random.Default
) : GameController {

    data class Config(
        val mode: PerilousMode = PerilousMode.Fixed,
        val side: Int,
        val bombs: Int
    )

    private var phase: PerilousPhase = PerilousPhase.Setup
    private var level: PerilousLevel? = null
    private val path = mutableListOf<BoardCoordinate>()
    private var lives: Int = engine.initialLives
    private var round: Int = 0
    private var clearedLevels: Int = 0
    override var gameOver: Boolean = false
    private var config: Config? = null
    private var statusText: String = ""
    private var startTime: Long = System.currentTimeMillis()

    fun initialBoard(): BoardState = BoardState.empty(rows = 4, cols = 4)

    override fun reset(): GameSnapshot {
        phase = PerilousPhase.Setup
        level = null
        path.clear()
        lives = engine.initialLives
        round = 0
        clearedLevels = 0
        gameOver = false
        statusText = ""
        startTime = System.currentTimeMillis()
        return GameSnapshot(boardState = initialBoard())
    }

    fun startGame(
        mode: PerilousMode = PerilousMode.Fixed,
        side: Int,
        bombs: Int
    ): GameSnapshot {
        config = Config(mode = mode, side = side, bombs = bombs)
        val newLevel = generateForLevel(1)
        level = newLevel
        path.clear()
        lives = engine.initialLives
        round = 1
        clearedLevels = 0
        gameOver = false
        phase = PerilousPhase.Preview
        statusText = "Memorize the bombs..."
        startTime = System.currentTimeMillis()

        return GameSnapshot(
            boardState = engine.createBoard(newLevel, phase, path, revealBombs = true),
            gameResult = GameResult.InProgress
        )
    }

    fun onPreviewFinished(current: GameSnapshot): GameSnapshot {
        val level = level ?: return current
        if (phase != PerilousPhase.Preview) return current

        phase = PerilousPhase.Playing
        path.clear()
        statusText = "Tap either highlighted cell to begin."

        return current.copy(
            boardState = engine.createBoard(level, phase, path, revealBombs = false),
            gameResult = GameResult.InProgress
        )
    }

    override fun onCellTap(current: GameSnapshot, row: Int, col: Int): GameSnapshot {
        val level = level
        if (phase != PerilousPhase.Playing || level == null) {
            return current.copy(earlyReturn = true)
        }

        if (row !in 0 until level.side || col !in 0 until level.side) {
            return current.copy(
                gameResult = GameResult.InvalidMove("Invalid cell"),
                earlyReturn = true
            )
        }

        val coord = BoardCoordinate(row, col)
        val isEndpoint = coord == level.start || coord == level.end

        if (isEndpoint) {
            if (path.isEmpty()) {
                path.add(coord)
                statusText = "Connect this cell to the other endpoint."
                return current.copy(
                    boardState = engine.createBoard(level, phase, path, revealBombs = false),
                    gameResult = GameResult.InProgress
                )
            }

            if (coord == path.first()) {
                path.clear()
                statusText = "Path cleared. Tap either endpoint to start again."
                return current.copy(
                    boardState = engine.createBoard(level, phase, path, revealBombs = false),
                    gameResult = GameResult.InProgress
                )
            }
            // Otherwise this endpoint is the target; the normal draw rules below apply.
        }

        if (path.isEmpty()) {
            return current.copy(earlyReturn = true)
        }

        if (coord in path) {
            return current.copy(earlyReturn = true)
        }

        if (!areAdjacent(path.last(), coord)) {
            return current.copy(
                gameResult = GameResult.InvalidMove("Cells must be adjacent"),
                earlyReturn = true
            )
        }

        path.add(coord)
        val nextMoveCount = current.moveCount + 1
        val target = if (path.first() == level.start) level.end else level.start

        if (coord != target) {
            return current.copy(
                boardState = engine.createBoard(level, phase, path, revealBombs = false),
                moveCount = nextMoveCount,
                gameResult = GameResult.InProgress
            )
        }

        if (path.any { it in level.bombs }) {
            if (getMode() == PerilousMode.Infinite) {
                round = maxOf(1, round - 1)
                phase = PerilousPhase.Failed
                statusText = "Path crossed a bomb! Difficulty fell to level $round."
                return current.copy(
                    boardState = engine.createBoard(level, phase, path, revealBombs = true),
                    moveCount = nextMoveCount,
                    gameResult = GameResult.InProgress,
                    isMistake = true
                )
            }

            lives -= 1

            if (lives <= 0) {
                gameOver = true
                phase = PerilousPhase.GameOver
                statusText = "Game over. You ran out of lives."
                return current.copy(
                    boardState = engine.createBoard(level, phase, path, revealBombs = true),
                    moveCount = nextMoveCount,
                    gameResult = GameResult.InvalidMove("Game over"),
                    isMistake = true
                )
            }

            phase = PerilousPhase.Failed
            statusText = "Path crossed a bomb! Lives left: $lives."
            return current.copy(
                boardState = engine.createBoard(level, phase, path, revealBombs = true),
                moveCount = nextMoveCount,
                gameResult = GameResult.InProgress,
                isMistake = true
            )
        }

        clearedLevels = maxOf(clearedLevels, round)
        phase = PerilousPhase.LevelClear
        statusText = "Level cleared!"
        return current.copy(
            boardState = engine.createBoard(level, phase, path, revealBombs = true),
            moveCount = nextMoveCount,
            gameResult = GameResult.InProgress
        )
    }

    fun onFailureFinished(current: GameSnapshot): GameSnapshot {
        if (phase != PerilousPhase.Failed) return current

        val newLevel = generateForLevel(round)
        level = newLevel
        path.clear()
        phase = PerilousPhase.Preview
        statusText = "Memorize the bombs..."

        return current.copy(
            boardState = engine.createBoard(newLevel, phase, path, revealBombs = true),
            gameResult = GameResult.InProgress
        )
    }

    fun onLevelClearFinished(current: GameSnapshot): GameSnapshot {
        val level = level ?: return current
        if (phase != PerilousPhase.LevelClear) return current

        if (getMode() == PerilousMode.Fixed && round >= engine.maxRound) {
            phase = PerilousPhase.Solved
            statusText = "You solved all ${engine.maxRound} levels!"
            return current.copy(
                boardState = engine.createBoard(level, phase, path, revealBombs = true),
                gameResult = GameResult.Solved(
                    moveCount = current.moveCount,
                    elapsedTimeMillis = getElapsedTime()
                )
            )
        }

        round += 1
        val newLevel = generateForLevel(round)
        this.level = newLevel
        path.clear()
        phase = PerilousPhase.Preview
        statusText = "Memorize the bombs..."

        return current.copy(
            boardState = engine.createBoard(newLevel, phase, path, revealBombs = true),
            gameResult = GameResult.InProgress
        )
    }

    fun endRun(current: GameSnapshot): GameSnapshot {
        // End run is available in every live phase (including Failed/LevelClear), so any
        // non-terminal phase ends the run. Setup and terminal phases are ignored.
        if (phase == PerilousPhase.Setup ||
            phase == PerilousPhase.GameOver ||
            phase == PerilousPhase.Solved ||
            phase == PerilousPhase.RunEnded
        ) return current

        phase = PerilousPhase.RunEnded
        statusText = "Run ended."
        // Change a snapshot field so the StateFlow emits and the result screen appears.
        return current.copy(gameResult = GameResult.InvalidMove("Run ended"))
    }

    override fun getElapsedTime(): Long = System.currentTimeMillis() - startTime

    override fun getHighScore(): HighScore {
        val config = config
        return HighScore(
            score = clearedLevels,
            timestamp = System.currentTimeMillis(),
            gameReferenceId = GameType.PerilousPath.toString(),
            duration = getElapsedTime(),
            difficulty = config?.let {
                when (it.mode) {
                    PerilousMode.Fixed -> "fixed ${it.side}x${it.side} bombs=${it.bombs}"
                    PerilousMode.Endless -> "endless start ${it.side}x${it.side} bombs=${it.bombs}"
                    PerilousMode.Infinite -> "infinite start ${it.side}x${it.side} bombs=${it.bombs}"
                }
            } ?: "Default"
        )
    }

    fun getPhase(): PerilousPhase = phase
    fun getLives(): Int = lives
    fun getRound(): Int = round
    fun getClearedLevels(): Int = clearedLevels
    fun getStatusText(): String = statusText
    fun getConfig(): Config? = config
    fun getMode(): PerilousMode = config?.mode ?: PerilousMode.Fixed
    fun isEndless(): Boolean = getMode() == PerilousMode.Endless
    fun isInfinite(): Boolean = getMode() == PerilousMode.Infinite
    fun getCurrentSide(): Int = level?.side ?: config?.side ?: 4
    fun getCurrentBombs(): Int = level?.bombs?.size ?: config?.bombs ?: 1
    fun getLevel(): PerilousLevel? = level
    fun getPath(): List<BoardCoordinate> = path.toList()
    fun isPreviewActive(): Boolean = phase == PerilousPhase.Preview
    fun getPreviewMillis(): Long = engine.previewMillisFor(getMode(), maxOf(round, 1))
    fun getLevelClearMillis(): Long = engine.levelClearMillis
    fun getFailureMillis(): Long = engine.failureMillis
    fun getMaxRound(): Int? = if (getMode() == PerilousMode.Fixed) engine.maxRound else null

    private fun generateForLevel(levelNumber: Int): PerilousLevel {
        val config = requireNotNull(config) { "Game has no configuration" }
        val side = engine.sideFor(config.mode, config.side, levelNumber)
        val bombs = engine.bombsFor(config.mode, config.side, config.bombs, levelNumber)
        val minDetour = engine.minDetourFor(config.mode, levelNumber)
        val minSeparation = engine.minEndpointSeparationFor(
            config.mode,
            config.side,
            config.bombs,
            levelNumber
        )
        return engine.generateLevel(side, bombs, minDetour, random, minSeparation)
    }

    private fun areAdjacent(a: BoardCoordinate, b: BoardCoordinate): Boolean =
        engine.manhattanDistance(a, b) == 1
}
