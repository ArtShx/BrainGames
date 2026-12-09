package com.example.braingames.ui.games.cellcount

import android.content.Context
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.games.cellcount.CellCountController
import com.example.braingames.games.cellcount.CellCountEngine
import com.example.braingames.games.cellcount.CellCountMode
import com.example.braingames.games.cellcount.CellCountPhase
import com.example.braingames.games.factory.GameFactory
import com.example.braingames.ui.BaseGameViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CellCountViewModel(override val context: Context) : BaseGameViewModel() {
    private val cellCountEngine =
        GameFactory.engineFor(GameType.CellCount) as CellCountEngine

    override val engine: GameRuleEngine = cellCountEngine
    override val controller = CellCountController(cellCountEngine)
    override val _snapshot = MutableStateFlow(GameSnapshot(boardState = controller.initialBoard()))
    override val snapshot: StateFlow<GameSnapshot> = _snapshot.asStateFlow()

    // The typed answer is not part of GameSnapshot, so it is exposed separately.
    private val _input = MutableStateFlow("")
    val input: StateFlow<String> = _input.asStateFlow()

    fun startGame(mode: CellCountMode, side: Int, maxTargets: Int) {
        resetTimer()
        _snapshot.value = controller.startGame(mode, side, maxTargets)
        _input.value = controller.getInput()
        startTimer()
    }

    override fun onReset() {
        _snapshot.value = controller.reset()
        _input.value = controller.getInput()
        resetTimer()
    }

    fun endInfiniteRun() {
        // Capture the score before the controller enters the terminal RunEnded state.
        onGameFinished()
        _snapshot.value = controller.endRun(_snapshot.value)
        _input.value = controller.getInput()
        pauseTimer()
    }

    fun onCellCountPreviewFinished() {
        _snapshot.value = controller.onPreviewFinished(_snapshot.value)
        _input.value = controller.getInput()
    }

    fun onCellCountFailureFinished() {
        _snapshot.value = controller.onFailureFinished(_snapshot.value)
        _input.value = controller.getInput()
    }

    fun onDigitPressed(digit: Int) {
        _snapshot.value = controller.onDigit(_snapshot.value, digit)
        _input.value = controller.getInput()
    }

    fun onBackspacePressed() {
        _snapshot.value = controller.onBackspace(_snapshot.value)
        _input.value = controller.getInput()
    }

    fun onSubmitPressed() {
        _snapshot.value = controller.onSubmit(_snapshot.value)
        _input.value = controller.getInput()
        when (controller.getPhase()) {
            CellCountPhase.GameOver, CellCountPhase.Solved -> pauseTimer()
            else -> Unit
        }
    }

    fun getPhase(): CellCountPhase = controller.getPhase()
    fun getMode(): CellCountMode = controller.getMode()
    fun getCellCountRound(): Int = controller.getRound()
    fun getCellCountMaxRound(): Int? = controller.getMaxRound()
    fun getCellCountHearts(): Int = controller.getHearts()
    fun getClearedLevels(): Int = controller.getClearedLevels()
    fun isCellCountPreviewActive(): Boolean = controller.isPreviewActive()
    fun getCellCountStatusText(): String = controller.getStatusText()
    fun getCellCountPreviewMillis(): Long = controller.getPreviewMillis()
    fun getCellCountFailureMillis(): Long = controller.getFailureMillis()
    fun getConfigSide(): Int = controller.getConfig()?.side ?: 4
    fun getConfigMaxTargets(): Int = controller.getConfig()?.maxTargets ?: 7
    fun getRevealedCount(): Int = controller.getRevealedCount()
    fun getCorrectSubmissions(): Int = controller.getCorrectSubmissions()
    fun getMaxTargetsFor(side: Int): Int = cellCountEngine.maxTargetsFor(side)
}
