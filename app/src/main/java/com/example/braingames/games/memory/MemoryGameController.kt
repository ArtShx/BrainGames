package com.example.braingames.games.memory

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.GameResult
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.database.entity.HighScore
import com.example.braingames.games.interfaces.GameController
import kotlin.math.max
import kotlin.random.Random

/**
 * Keeps all state and transitions for the Memory game.
 * The UI/view model can delegate to this controller to stay generic.
 */
class MemoryGameController(
    override val engine: MemoryEngine,
    private val random: Random = Random.Default
) : GameController {

    data class Config(
        val mode: MemoryMode = MemoryMode.Fixed,
        val side: Int,
        val targets: Int
    )

    private var phase: MemoryPhase = MemoryPhase.Setup
    private var round: Int = 0
    private var hearts: Int = engine.initialHearts
    private var targets: Set<BoardCoordinate> = emptySet()
    private val tapped: MutableSet<BoardCoordinate> = mutableSetOf()
    private var currentSide: Int = 4
    private var clearedLevels: Int = 0
    override var gameOver: Boolean = false
    private var config: Config? = null
    private var statusText: String = ""
    var startTime: Long = System.currentTimeMillis()

    fun initialBoard(): BoardState = BoardState.empty(rows = 4, cols = 4)

    override fun reset(): GameSnapshot {
        phase = MemoryPhase.Setup
        round = 0
        hearts = engine.initialHearts
        targets = emptySet()
        tapped.clear()
        currentSide = config?.side ?: 4
        clearedLevels = 0
        gameOver = false
        statusText = ""
        startTime = System.currentTimeMillis()
        return GameSnapshot(boardState = initialBoard())
    }

    fun startGame(
        mode: MemoryMode = MemoryMode.Fixed,
        side: Int,
        targets: Int
    ): GameSnapshot {
        require(side in 4..8) { "side must be between 4 and 8" }
        require(targets in 1..engine.maxTargetsFor(side)) {
            "targets must be between 1 and ${engine.maxTargetsFor(side)}"
        }

        config = Config(mode = mode, side = side, targets = targets)
        round = 1
        hearts = engine.initialHearts
        clearedLevels = 0
        gameOver = false
        tapped.clear()
        startTime = System.currentTimeMillis()

        return startPreview(level = 1, moveCount = 0)
    }

    override fun getElapsedTime(): Long {
        return System.currentTimeMillis() - startTime
    }

    override fun getHighScore(): HighScore {
        val config = config
        return HighScore(
            score = clearedLevels,
            timestamp = System.currentTimeMillis(),
            gameReferenceId = GameType.Memory.toString(),
            duration = getElapsedTime(),
            difficulty = config?.let {
                when (it.mode) {
                    MemoryMode.Fixed -> "fixed ${it.side}x${it.side} targets=${it.targets}"
                    MemoryMode.Endless -> "endless start ${it.side}x${it.side} targets=${it.targets}"
                    MemoryMode.Infinite -> "infinite start ${it.side}x${it.side} targets=${it.targets}"
                }
            } ?: "Default"
        )
    }

    fun onPreviewFinished(current: GameSnapshot): GameSnapshot {
        if (phase != MemoryPhase.Preview) return current

        phase = MemoryPhase.Playing
        statusText = "Tap every cell that was highlighted."

        return current.copy(
            boardState = engine.createRoundBoard(
                side = currentSide,
                targets = targets,
                revealed = false,
                tapped = tapped
            ),
            gameResult = GameResult.InProgress
        )
    }

    override fun onCellTap(current: GameSnapshot, row: Int, col: Int): GameSnapshot {
        if (phase != MemoryPhase.Playing) {
            return current.copy(earlyReturn = true)
        }

        if (row !in 0 until currentSide || col !in 0 until currentSide) {
            return current.copy(
                gameResult = GameResult.InvalidMove("Invalid cell"),
                earlyReturn = true
            )
        }

        val coord = BoardCoordinate(row, col)
        if (coord !in targets) {
            return handleMiss(current)
        }

        tapped.add(coord)
        val nextMoveCount = current.moveCount + 1

        if (tapped.size == targets.size) {
            clearedLevels = max(clearedLevels, round)
            return if (getMode() == MemoryMode.Fixed && round >= engine.maxRound) {
                phase = MemoryPhase.Solved
                statusText = "You solved all ${engine.maxRound} rounds!"
                current.copy(
                    boardState = engine.createRoundBoard(
                        side = currentSide,
                        targets = targets,
                        revealed = false,
                        tapped = tapped
                    ),
                    moveCount = nextMoveCount,
                    gameResult = GameResult.Solved(
                        moveCount = nextMoveCount,
                        elapsedTimeMillis = getElapsedTime()
                    )
                )
            } else {
                round += 1
                startPreview(level = round, moveCount = nextMoveCount)
            }
        }

        return current.copy(
            boardState = engine.createRoundBoard(
                side = currentSide,
                targets = targets,
                revealed = false,
                tapped = tapped
            ),
            moveCount = nextMoveCount,
            gameResult = GameResult.InProgress
        )
    }

    private fun handleMiss(current: GameSnapshot): GameSnapshot {
        if (getMode() == MemoryMode.Infinite) {
            round = max(1, round - 1)
            tapped.clear()
            phase = MemoryPhase.Failed
            statusText = "Missed! Difficulty fell to level $round."
            return current.copy(
                boardState = engine.createRoundBoard(
                    side = currentSide,
                    targets = targets,
                    revealed = true
                ),
                gameResult = GameResult.InProgress,
                isMistake = true
            )
        }

        hearts -= 1
        if (hearts <= 0) {
            gameOver = true
            phase = MemoryPhase.GameOver
            statusText = "Game over. You ran out of hearts."
            return current.copy(
                boardState = engine.createRoundBoard(
                    side = currentSide,
                    targets = targets,
                    revealed = false,
                    tapped = tapped
                ),
                moveCount = current.moveCount + 1,
                gameResult = GameResult.InvalidMove("Game over"),
                isMistake = true
            )
        }

        tapped.clear()
        phase = MemoryPhase.Failed
        statusText = "Missed! Lives left: $hearts. Retrying level $round..."
        return current.copy(
            boardState = engine.createRoundBoard(
                side = currentSide,
                targets = targets,
                revealed = true
            ),
            gameResult = GameResult.InProgress,
            isMistake = true
        )
    }

    fun onFailureFinished(current: GameSnapshot): GameSnapshot {
        if (phase != MemoryPhase.Failed) return current

        if (getMode() == MemoryMode.Infinite) {
            return startPreview(level = round, moveCount = current.moveCount)
        }

        // Fixed and Endless replay the same round with the same targets.
        tapped.clear()
        phase = MemoryPhase.Preview
        statusText = "Memorize the cells..."
        return current.copy(
            boardState = engine.createRoundBoard(
                side = currentSide,
                targets = targets,
                revealed = true
            ),
            gameResult = GameResult.InProgress,
            isMistake = false
        )
    }

    fun endRun(current: GameSnapshot): GameSnapshot {
        // End run is available in every live phase (including the Failed reveal), so any
        // non-terminal phase ends the run. Setup and terminal phases are ignored.
        if (phase == MemoryPhase.Setup ||
            phase == MemoryPhase.GameOver ||
            phase == MemoryPhase.Solved ||
            phase == MemoryPhase.RunEnded
        ) return current

        phase = MemoryPhase.RunEnded
        statusText = "Run ended."
        // Change a snapshot field so the StateFlow emits and the result screen appears.
        return current.copy(gameResult = GameResult.InvalidMove("Run ended"))
    }

    private fun startPreview(level: Int, moveCount: Int): GameSnapshot {
        val config = requireNotNull(config) { "Game has no configuration" }
        currentSide = engine.sideFor(config.mode, config.side, level)
        val targetCount = engine.targetsFor(config.mode, config.side, config.targets, level)

        targets = engine.generateTargets(currentSide, targetCount, random)
        tapped.clear()
        phase = MemoryPhase.Preview
        statusText = "Memorize the cells..."

        return GameSnapshot(
            boardState = engine.createRoundBoard(
                side = currentSide,
                targets = targets,
                revealed = true
            ),
            moveCount = moveCount,
            gameResult = GameResult.InProgress
        )
    }

    fun getPhase(): MemoryPhase = phase
    fun getRound(): Int = round
    fun getHearts(): Int = hearts
    fun getClearedLevels(): Int = clearedLevels
    fun isPreviewActive(): Boolean = phase == MemoryPhase.Preview
    fun getStatusText(): String = statusText
    fun getConfig(): Config? = config
    fun getMode(): MemoryMode = config?.mode ?: MemoryMode.Fixed
    fun isEndless(): Boolean = getMode() == MemoryMode.Endless
    fun isInfinite(): Boolean = getMode() == MemoryMode.Infinite
    fun getCurrentSide(): Int = currentSide
    fun getCurrentTargets(): Int = targets.size
    fun getTargets(): Set<BoardCoordinate> = targets.toSet()
    fun getPreviewMillis(): Long = engine.previewMillisFor(getMode(), max(round, 1))
    fun getFailureMillis(): Long = engine.failureMillis
    fun getMaxRound(): Int? = if (getMode() == MemoryMode.Fixed) engine.maxRound else null
}
