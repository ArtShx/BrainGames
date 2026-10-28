package com.example.braingames.ui.games.math

import android.content.Context
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.games.factory.GameFactory
import com.example.braingames.games.math.MathAnswerMode
import com.example.braingames.games.math.MathConfig
import com.example.braingames.games.math.MathController
import com.example.braingames.games.math.MathEngine
import com.example.braingames.games.math.MathPhase
import com.example.braingames.games.math.MathQuestion
import com.example.braingames.ui.BaseGameViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MathViewModel(override val context: Context) : BaseGameViewModel() {
    private val mathEngine =
        GameFactory.engineFor(GameType.Math) as MathEngine

    override val engine: GameRuleEngine = mathEngine
    override val controller = MathController(mathEngine)
    override val _snapshot = MutableStateFlow(GameSnapshot(boardState = controller.initialBoard()))
    override val snapshot: StateFlow<GameSnapshot> = _snapshot.asStateFlow()

    fun startGame(config: MathConfig) {
        resetTimer()
        _snapshot.value = controller.startGame(config)
        startTimer()
    }

    override fun onReset() {
        _snapshot.value = controller.reset()
        resetTimer()
    }

    override fun onCellTap(row: Int, col: Int): MutableStateFlow<GameSnapshot> {
        _snapshot.value = controller.onCellTap(_snapshot.value, row, col)
        if (controller.getPhase() == MathPhase.GameOver) {
            pauseTimer()
        }
        return _snapshot
    }

    fun onMathTimeExpired(questionNumber: Int) {
        _snapshot.value = controller.onTimeExpired(_snapshot.value, questionNumber)
        if (controller.getPhase() == MathPhase.GameOver) {
            pauseTimer()
        }
    }

    fun onMathFailureFinished() {
        _snapshot.value = controller.onFailureFinished(_snapshot.value)
    }

    fun getPhase(): MathPhase = controller.getPhase()
    fun getQuestion(): MathQuestion? = controller.getQuestion()
    fun getPrompt(): String = controller.getPrompt()
    fun getStatement(): String = controller.getStatement()
    fun getTypedInput(): String = controller.getTypedInput()
    fun getConfig(): MathConfig? = controller.getConfig()
    fun getAnswerMode(): MathAnswerMode = controller.getAnswerMode()
    fun getLives(): Int = controller.getLives()
    fun getCorrectCount(): Int = controller.getCorrectCount()
    fun getAnsweredCount(): Int = controller.getAnsweredCount()
    fun getQuestionNumber(): Int = controller.getQuestionNumber()
    fun getStatusText(): String = controller.getStatusText()
    fun getThinkingMillis(): Long = controller.getThinkingMillis()
    fun getFailureMillis(): Long = controller.getFailureMillis()
    fun getMaxInputDigits(): Int = controller.getMaxInputDigits()
}
