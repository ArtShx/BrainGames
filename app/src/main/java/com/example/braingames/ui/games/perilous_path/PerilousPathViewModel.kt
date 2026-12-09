package com.example.braingames.ui.games.perilous_path

import android.content.Context
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.games.factory.GameFactory
import com.example.braingames.games.perilous_path.PerilousMode
import com.example.braingames.games.perilous_path.PerilousPathController
import com.example.braingames.games.perilous_path.PerilousPathEngine
import com.example.braingames.games.perilous_path.PerilousPhase
import com.example.braingames.ui.BaseGameViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PerilousPathViewModel(
    override val context: Context
) : BaseGameViewModel() {
    private val perilousEngine =
        GameFactory.engineFor(GameType.PerilousPath) as PerilousPathEngine

    override val engine: GameRuleEngine = perilousEngine
    override val controller = PerilousPathController(perilousEngine)
    override val _snapshot = MutableStateFlow(GameSnapshot(boardState = controller.initialBoard()))
    override val snapshot: StateFlow<GameSnapshot> = _snapshot.asStateFlow()

    fun startGame(mode: PerilousMode, side: Int, bombs: Int) {
        resetTimer()
        _snapshot.value = controller.startGame(mode, side, bombs)
        startTimer()
    }

    override fun onReset() {
        _snapshot.value = controller.reset()
        resetTimer()
    }

    fun endInfiniteRun() {
        // Capture the score before the controller enters the terminal RunEnded state.
        onGameFinished()
        _snapshot.value = controller.endRun(_snapshot.value)
        pauseTimer()
    }

    override fun onCellTap(row: Int, col: Int): MutableStateFlow<GameSnapshot> {
        _snapshot.value = controller.onCellTap(_snapshot.value, row, col)
        if (controller.getPhase() == PerilousPhase.GameOver) {
            pauseTimer()
        }
        return _snapshot
    }

    fun onPerilousPreviewFinished() {
        _snapshot.value = controller.onPreviewFinished(_snapshot.value)
    }

    fun onPerilousFailureFinished() {
        _snapshot.value = controller.onFailureFinished(_snapshot.value)
    }

    fun onPerilousLevelClearFinished() {
        _snapshot.value = controller.onLevelClearFinished(_snapshot.value)

        when (controller.getPhase()) {
            PerilousPhase.Solved, PerilousPhase.GameOver -> pauseTimer()
            else -> Unit
        }
    }

    fun getPhase(): PerilousPhase = controller.getPhase()
    fun getPerilousRound(): Int = controller.getRound()
    fun getPerilousLives(): Int = controller.getLives()
    fun getClearedLevels(): Int = controller.getClearedLevels()
    fun getPerilousStatusText(): String = controller.getStatusText()
    fun getPerilousMaxRound(): Int? = controller.getMaxRound()
    fun getMode(): PerilousMode = controller.getMode()
    fun isEndless(): Boolean = controller.isEndless()
    fun getPreviewMillis(): Long = controller.getPreviewMillis()
    fun getLevelClearMillis(): Long = controller.getLevelClearMillis()
    fun getFailureMillis(): Long = controller.getFailureMillis()
    fun getConfigSide(): Int = controller.getConfig()?.side ?: 4
    fun getConfigBombs(): Int = controller.getConfig()?.bombs ?: 4
    fun getMaxBombsFor(side: Int): Int = perilousEngine.maxBombsFor(side)
}
