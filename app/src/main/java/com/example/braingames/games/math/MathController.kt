package com.example.braingames.games.math

import com.example.braingames.core.BoardState
import com.example.braingames.core.GameResult
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.database.entity.HighScore
import com.example.braingames.games.interfaces.GameController
import kotlin.random.Random

class MathController(
    override val engine: MathEngine,
    private val random: Random = Random.Default
) : GameController {

    private var phase: MathPhase = MathPhase.Setup
    private var config: MathConfig? = null
    private var question: MathQuestion? = null
    private val typedInput = StringBuilder()
    private var lives: Int = engine.initialLives
    private var correctCount: Int = 0
    private var answeredCount: Int = 0
    private var questionNumber: Int = 0
    override var gameOver: Boolean = false
    private var statusText: String = ""
    private var startTime: Long = System.currentTimeMillis()

    fun initialBoard(): BoardState = BoardState.empty(
        rows = engine.meta.boardRows,
        cols = engine.meta.boardCols
    )

    override fun reset(): GameSnapshot {
        phase = MathPhase.Setup
        question = null
        typedInput.clear()
        lives = engine.initialLives
        correctCount = 0
        answeredCount = 0
        questionNumber = 0
        gameOver = false
        statusText = ""
        startTime = System.currentTimeMillis()
        return GameSnapshot(boardState = initialBoard())
    }

    fun startGame(config: MathConfig): GameSnapshot {
        engine.validateConfig(config)

        this.config = config
        phase = MathPhase.Playing
        question = engine.generateQuestion(config, random)
        typedInput.clear()
        lives = engine.initialLives
        correctCount = 0
        answeredCount = 0
        questionNumber = 1
        gameOver = false
        statusText = "Solve the formula."
        startTime = System.currentTimeMillis()

        return buildSnapshot(GameResult.InProgress, moveCount = 0)
    }

    override fun onCellTap(current: GameSnapshot, row: Int, col: Int): GameSnapshot {
        if (phase != MathPhase.Playing) {
            return current.copy(earlyReturn = true)
        }

        val config = config ?: return current.copy(earlyReturn = true)
        val question = question ?: return current.copy(earlyReturn = true)
        val board = engine.createBoard(question, config, phase, typedInput.toString())

        if (row !in 0 until board.rows || col !in 0 until board.cols) {
            return current.copy(
                gameResult = GameResult.InvalidMove("Invalid cell"),
                earlyReturn = true
            )
        }

        return when (config.answerMode) {
            MathAnswerMode.TrueFalse -> {
                val answer = when {
                    row == 0 && col == 0 -> true
                    row == 0 && col == 1 -> false
                    else -> return current.copy(earlyReturn = true)
                }
                if (answer == question.isTrueStatement) correctAnswer(current)
                else loseLife(current, timeout = false)
            }

            MathAnswerMode.Choice -> {
                val chosen = question.options[row * 2 + col]
                if (chosen == question.result) correctAnswer(current)
                else loseLife(current, timeout = false)
            }

            MathAnswerMode.Input -> handleInputTap(current, board, question, row, col)
        }
    }

    fun onTimeExpired(current: GameSnapshot): GameSnapshot =
        onTimeExpired(current, questionNumber)

    fun onTimeExpired(current: GameSnapshot, questionNumber: Int): GameSnapshot {
        // A correct answer keeps the phase at Playing but advances the question number, so
        // the formula number guards against an expiry from the previous formula.
        if (phase != MathPhase.Playing || questionNumber != this.questionNumber) return current
        return loseLife(current, timeout = true)
    }

    fun onFailureFinished(current: GameSnapshot): GameSnapshot {
        if (phase != MathPhase.Failed) return current

        questionNumber += 1
        typedInput.clear()
        question = engine.generateQuestion(requireNotNull(config), random)
        phase = MathPhase.Playing
        statusText = "Solve the formula."

        return buildSnapshot(GameResult.InProgress, current.moveCount)
    }

    override fun getElapsedTime(): Long = System.currentTimeMillis() - startTime

    override fun getHighScore(): HighScore {
        val config = config
        return HighScore(
            score = correctCount,
            timestamp = System.currentTimeMillis(),
            gameReferenceId = GameType.Math.toString(),
            duration = getElapsedTime(),
            difficulty = config?.let(::difficultyString) ?: "Default"
        )
    }

    private fun handleInputTap(
        current: GameSnapshot,
        board: BoardState,
        question: MathQuestion,
        row: Int,
        col: Int
    ): GameSnapshot {
        if (row == 0) return current.copy(earlyReturn = true)

        if (row == 4 && col == 0) {
            if (typedInput.isEmpty()) return current.copy(earlyReturn = true)
            typedInput.deleteCharAt(typedInput.length - 1)
            return inputSnapshot(current, question)
        }

        if (row == 4 && col == 2) {
            if (typedInput.isEmpty()) return current.copy(earlyReturn = true)
            val answer = typedInput.toString().toInt()
            return if (answer == question.result) correctAnswer(current)
            else loseLife(current, timeout = false)
        }

        val digit = board.cellAt(row, col).value ?: return current.copy(earlyReturn = true)

        return when {
            typedInput.toString() == "0" -> {
                if (digit == "0") return current.copy(earlyReturn = true)
                typedInput.setLength(0)
                typedInput.append(digit)
                inputSnapshot(current, question)
            }

            typedInput.length >= engine.maxInputDigits -> current.copy(earlyReturn = true)

            else -> {
                typedInput.append(digit)
                inputSnapshot(current, question)
            }
        }
    }

    private fun inputSnapshot(current: GameSnapshot, question: MathQuestion): GameSnapshot {
        val config = requireNotNull(config)
        return GameSnapshot(
            boardState = engine.createBoard(question, config, phase, typedInput.toString()),
            moveCount = current.moveCount,
            gameResult = GameResult.InProgress
        )
    }

    private fun correctAnswer(current: GameSnapshot): GameSnapshot {
        answeredCount += 1
        typedInput.clear()
        correctCount += 1
        questionNumber += 1
        question = engine.generateQuestion(requireNotNull(config), random)
        phase = MathPhase.Playing
        statusText = "Solve the formula."

        return buildSnapshot(GameResult.InProgress, current.moveCount + 1)
    }

    private fun loseLife(current: GameSnapshot, timeout: Boolean): GameSnapshot {
        val question = question ?: return current.copy(earlyReturn = true)
        answeredCount += 1
        typedInput.clear()
        lives -= 1
        val nextMoveCount = current.moveCount + 1

        if (lives <= 0) {
            gameOver = true
            phase = MathPhase.GameOver
            statusText = "Game over. The answer was ${question.result}."
            return buildSnapshot(GameResult.InvalidMove("Game over"), nextMoveCount, isMistake = true)
        }

        phase = MathPhase.Failed
        statusText = if (timeout) {
            "Time's up! The answer was ${question.result}."
        } else {
            "Wrong! The answer was ${question.result}."
        }
        return buildSnapshot(GameResult.InProgress, nextMoveCount, isMistake = true)
    }

    private fun buildSnapshot(
        result: GameResult,
        moveCount: Int,
        isMistake: Boolean? = null
    ): GameSnapshot {
        val config = requireNotNull(config)
        val question = requireNotNull(question)
        return GameSnapshot(
            boardState = engine.createBoard(question, config, phase, typedInput.toString()),
            moveCount = moveCount,
            gameResult = result,
            isMistake = isMistake
        )
    }

    private fun difficultyString(config: MathConfig): String {
        val modeTag = when (config.answerMode) {
            MathAnswerMode.TrueFalse -> "truefalse"
            MathAnswerMode.Input -> "input"
            MathAnswerMode.Choice -> "choice"
        }
        val symbols = MathOperation.entries
            .filter { it in config.operations }
            .joinToString("") { it.symbol }
        return "$modeTag ops=$symbols range=${config.minValue}..${config.maxValue} " +
            "time=${config.thinkingSeconds}s"
    }

    fun getPhase(): MathPhase = phase
    fun getQuestion(): MathQuestion? = question
    fun getPrompt(): String = question?.let(::prompt) ?: ""
    fun getStatement(): String = question?.let(::statement) ?: ""
    fun getTypedInput(): String = typedInput.toString()
    fun getConfig(): MathConfig? = config
    fun getAnswerMode(): MathAnswerMode = config?.answerMode ?: MathAnswerMode.Choice
    fun getLives(): Int = lives
    fun getCorrectCount(): Int = correctCount
    fun getAnsweredCount(): Int = answeredCount
    fun getQuestionNumber(): Int = questionNumber
    fun getStatusText(): String = statusText
    fun getThinkingMillis(): Long = config?.let(engine::thinkingMillis) ?: 0L
    fun getFailureMillis(): Long = engine.failureMillis
    fun getMaxInputDigits(): Int = engine.maxInputDigits
}
