package com.example.braingames.ui.games.perilous_path

import android.content.Context
import com.example.braingames.core.BoardState
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameSnapshot
import com.example.braingames.core.GameType
import com.example.braingames.games.factory.GameFactory
import com.example.braingames.games.interfaces.GameController
import com.example.braingames.games.memory.MemoryEngine
import com.example.braingames.games.memory.MemoryGameController
import com.example.braingames.ui.BaseGameViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PerilousPathViewModel(
    override val context: Context
) : BaseGameViewModel() {
    override val engine = GameFactory.engineFor(GameType.Memory)
    override val controller = MemoryGameController(engine as MemoryEngine)
    override val _snapshot = MutableStateFlow(GameSnapshot(boardState = controller.initialBoard()))
    override val snapshot: StateFlow<GameSnapshot> = _snapshot.asStateFlow()
}