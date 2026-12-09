package com.example.braingames.ui.games.memory

import android.content.Context
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.games.factory.GameFactory
import com.example.braingames.games.memory.MemoryEngine
import com.example.braingames.games.memory.MemoryGameController
import com.example.braingames.games.memory.MemoryMode
import com.example.braingames.games.memory.MemoryPhase
import com.example.braingames.ui.BaseGameViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MemoryViewModel(override val context: Context) : BaseGameViewModel() {
    private val memoryEngine =
        GameFactory.engineFor(GameType.Memory) as MemoryEngine

    override val engine: GameRuleEngine = memoryEngine
    override val controller = MemoryGameController(memoryEngine)
    override val _snapshot = MutableStateFlow(GameSnapshot(boardState = controller.initialBoard()))
    override val snapshot: StateFlow<GameSnapshot> = _snapshot.asStateFlow()

    fun startGame(mode: MemoryMode, side: Int, targets: Int) {
        resetTimer()
        _snapshot.value = controller.startGame(mode, side, targets)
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
        when (controller.getPhase()) {
            MemoryPhase.GameOver, MemoryPhase.Solved -> pauseTimer()
            else -> Unit
        }
        return _snapshot
    }

    fun onMemoryPreviewFinished() {
        _snapshot.value = controller.onPreviewFinished(_snapshot.value)
    }

    fun onMemoryFailureFinished() {
        _snapshot.value = controller.onFailureFinished(_snapshot.value)
    }

    fun getPhase(): MemoryPhase = controller.getPhase()
    fun getMode(): MemoryMode = controller.getMode()
    fun getMemoryRound(): Int = controller.getRound()
    fun getMemoryMaxRound(): Int? = controller.getMaxRound()
    fun getMemoryHearts(): Int = controller.getHearts()
    fun getClearedLevels(): Int = controller.getClearedLevels()
    fun isMemoryPreviewActive(): Boolean = controller.isPreviewActive()
    fun getMemoryStatusText(): String = controller.getStatusText()
    fun getMemoryPreviewMillis(): Long = controller.getPreviewMillis()
    fun getMemoryFailureMillis(): Long = controller.getFailureMillis()
    fun getConfigSide(): Int = controller.getConfig()?.side ?: 4
    fun getConfigTargets(): Int = controller.getConfig()?.targets ?: 2
    fun getMaxTargetsFor(side: Int): Int = memoryEngine.maxTargetsFor(side)
}
