package com.example.braingames.games.cellcount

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
 * Keeps all state and transitions for Cell Count.
 *
 * The player never taps the grid; the only input is the numeric keypad. The typed digits live
 * here so they are unit-testable, and the view model mirrors them in a separate StateFlow because
 * [GameSnapshot] has no text field.
 */
class CellCountController(
    override val engine: CellCountEngine,
    private val random: Random = Random.Default
) : GameController {

    data class Config(
        val mode: CellCountMode = CellCountMode.Fixed,
        val side: Int,
        val maxTargets: Int
    )

    private var phase: CellCountPhase = CellCountPhase.Setup
    private var round: Int = 0
    private var hearts: Int = engine.initialHearts
    private var targets: Set<BoardCoordinate> = emptySet()
    private var currentSide: Int = 4
    private var clearedLevels: Int = 0
    private var correctSubmissions: Int = 0
    private var revealedCount: Int = 0
    private var layoutSequence: Int = 0
    override var gameOver: Boolean = false
    private var config: Config? = null
    private var statusText: String = ""
    private var typedInput: String = ""
    var startTime: Long = System.currentTimeMillis()

    fun initialBoard(): BoardState = BoardState.empty(rows = 4, cols = 4)

    override fun reset(): GameSnapshot {
        phase = CellCountPhase.Setup
        round = 0
        hearts = engine.initialHearts
        targets = emptySet()
        currentSide = config?.side ?: 4
        clearedLevels = 0
        correctSubmissions = 0
        revealedCount = 0
        layoutSequence = 0
        gameOver = false
        statusText = ""
        typedInput = ""
        startTime = System.currentTimeMillis()
        return GameSnapshot(boardState = initialBoard())
    }

    fun startGame(
        mode: CellCountMode = CellCountMode.Fixed,
        side: Int,
        maxTargets: Int
    ): GameSnapshot {
        require(side in 4..8) { "side must be between 4 and 8" }
        require(maxTargets in 1..engine.maxTargetsFor(side)) {
            "maxTargets must be between 1 and ${engine.maxTargetsFor(side)}"
        }

        config = Config(mode = mode, side = side, maxTargets = maxTargets)
        round = 1
        hearts = engine.initialHearts
        clearedLevels = 0
        correctSubmissions = 0
        revealedCount = 0
        layoutSequence = 0
        gameOver = false
        typedInput = ""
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
            gameReferenceId = GameType.CellCount.toString(),
            duration = getElapsedTime(),
            difficulty = config?.let {
                when (it.mode) {
                    CellCountMode.Fixed -> "fixed ${it.side}x${it.side} maxTargets=${it.maxTargets}"
                    CellCountMode.Endless ->
                        "endless start ${it.side}x${it.side} maxTargets=${it.maxTargets}"
                    CellCountMode.Infinite ->
                        "infinite start ${it.side}x${it.side} maxTargets=${it.maxTargets}"
                }
            } ?: "Default"
        )
    }

    fun onPreviewFinished(current: GameSnapshot): GameSnapshot {
        if (phase != CellCountPhase.Preview) return current

        phase = CellCountPhase.Answering
        typedInput = ""
        statusText = "How many cells were highlighted?"

        return current.copy(
            boardState = engine.createBoard(
                side = currentSide,
                targets = targets,
                revealed = false
            ),
            gameResult = GameResult.InProgress
        )
    }

    fun onDigit(current: GameSnapshot, digit: Int): GameSnapshot {
        if (phase != CellCountPhase.Answering || digit !in 0..9) return current
        if (typedInput.isEmpty() && digit == 0) return current
        if (typedInput.length >= engine.maxInputDigits) return current

        typedInput += digit
        return current
    }

    fun onBackspace(current: GameSnapshot): GameSnapshot {
        if (phase != CellCountPhase.Answering || typedInput.isEmpty()) return current

        typedInput = typedInput.dropLast(1)
        return current
    }

    fun onSubmit(current: GameSnapshot): GameSnapshot {
        if (phase != CellCountPhase.Answering) return current
        val answer = typedInput.toIntOrNull() ?: return current

        val nextMoveCount = current.moveCount + 1
        if (answer != targets.size) {
            return handleMiss(current, nextMoveCount)
        }

        clearedLevels = max(clearedLevels, round)
        correctSubmissions += 1
        typedInput = ""

        if (getMode() == CellCountMode.Fixed && round >= engine.maxRound) {
            phase = CellCountPhase.Solved
            statusText = "You solved all ${engine.maxRound} rounds!"
            return current.copy(
                boardState = engine.createBoard(
                    side = currentSide,
                    targets = targets,
                    revealed = false
                ),
                moveCount = nextMoveCount,
                gameResult = GameResult.Solved(
                    moveCount = nextMoveCount,
                    elapsedTimeMillis = getElapsedTime()
                )
            )
        }

        round += 1
        return startPreview(level = round, moveCount = nextMoveCount)
    }

    override fun onCellTap(current: GameSnapshot, row: Int, col: Int): GameSnapshot {
        // Cell Count takes numeric input only; the grid is never interactive.
        return current.copy(earlyReturn = true)
    }

    private fun handleMiss(current: GameSnapshot, nextMoveCount: Int): GameSnapshot {
        val correctCount = targets.size
        revealedCount = correctCount
        typedInput = ""

        if (getMode() == CellCountMode.Infinite) {
            round = max(1, round - 1)
            phase = CellCountPhase.Failed
            statusText = "Wrong! There were $correctCount. Difficulty fell to level $round."
            return current.copy(
                boardState = engine.createBoard(
                    side = currentSide,
                    targets = targets,
                    revealed = true
                ),
                moveCount = nextMoveCount,
                gameResult = GameResult.InProgress,
                isMistake = true
            )
        }

        hearts -= 1
        if (hearts <= 0) {
            gameOver = true
            phase = CellCountPhase.GameOver
            statusText = "Game over. There were $correctCount."
            return current.copy(
                boardState = engine.createBoard(
                    side = currentSide,
                    targets = targets,
                    revealed = false
                ),
                moveCount = nextMoveCount,
                gameResult = GameResult.InvalidMove("Game over"),
                isMistake = true
            )
        }

        phase = CellCountPhase.Failed
        statusText = "Wrong! There were $correctCount. Lives left: $hearts. Next layout..."
        return current.copy(
            boardState = engine.createBoard(
                side = currentSide,
                targets = targets,
                revealed = true
            ),
            moveCount = nextMoveCount,
            gameResult = GameResult.InProgress,
            isMistake = true
        )
    }

    fun onFailureFinished(current: GameSnapshot): GameSnapshot {
        if (phase != CellCountPhase.Failed) return current

        // The reveal showed the answer, so a retry always uses a fresh layout: the same round in
        // Fixed/Endless, the already-lowered round in Infinite.
        return startPreview(level = round, moveCount = current.moveCount)
    }

    fun endRun(current: GameSnapshot): GameSnapshot {
        // End run is available in every live phase, including the Failed reveal.
        if (phase == CellCountPhase.Setup ||
            phase == CellCountPhase.GameOver ||
            phase == CellCountPhase.Solved ||
            phase == CellCountPhase.RunEnded
        ) return current

        phase = CellCountPhase.RunEnded
        statusText = "Run ended."
        typedInput = ""
        // Change a snapshot field so the StateFlow emits and the result screen appears.
        return current.copy(gameResult = GameResult.InvalidMove("Run ended"))
    }

    private fun startPreview(level: Int, moveCount: Int): GameSnapshot {
        val config = requireNotNull(config) { "Game has no configuration" }
        currentSide = engine.sideFor(config.mode, config.side, level)
        val upperBound = engine.targetUpperBoundFor(
            mode = config.mode,
            startSide = config.side,
            startMaxTargets = config.maxTargets,
            level = level
        )
        val targetCount = engine.sampleTargetCount(upperBound, random)

        targets = engine.generateTargets(currentSide, targetCount, random)
        layoutSequence += 1
        revealedCount = 0
        typedInput = ""
        phase = CellCountPhase.Preview
        statusText = "Memorize how many cells are highlighted..."

        return GameSnapshot(
            boardState = engine.createBoard(
                side = currentSide,
                targets = targets,
                revealed = true
            ),
            moveCount = moveCount,
            gameResult = GameResult.InProgress
        )
    }

    fun getPhase(): CellCountPhase = phase
    fun getRound(): Int = round
    fun getHearts(): Int = hearts
    fun getClearedLevels(): Int = clearedLevels
    fun getInput(): String = typedInput
    fun getRevealedCount(): Int = revealedCount
    fun getCorrectSubmissions(): Int = correctSubmissions
    fun getLayoutSequence(): Int = layoutSequence
    fun isPreviewActive(): Boolean = phase == CellCountPhase.Preview
    fun getStatusText(): String = statusText
    fun getConfig(): Config? = config
    fun getMode(): CellCountMode = config?.mode ?: CellCountMode.Fixed
    fun isEndless(): Boolean = getMode() == CellCountMode.Endless
    fun isInfinite(): Boolean = getMode() == CellCountMode.Infinite
    fun getCurrentSide(): Int = currentSide
    fun getCurrentTargets(): Int = targets.size
    fun getTargets(): Set<BoardCoordinate> = targets.toSet()
    fun getPreviewMillis(): Long = engine.previewMillisFor(getMode(), max(round, 1))
    fun getFailureMillis(): Long = engine.failureMillis
    fun getMaxRound(): Int? = if (getMode() == CellCountMode.Fixed) engine.maxRound else null
}
