package com.example.braingames.games.perilous_path

import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameSnapshot
import com.example.braingames.database.entity.HighScore
import com.example.braingames.games.interfaces.GameController

class PerilousPathController() : GameController {
    override val engine: PerilousPathEngine = PerilousPathEngine()
    override var gameOver: Boolean = false

    override fun onCellTap(current: GameSnapshot, row: Int, col: Int): GameSnapshot {
        TODO("Not yet implemented")
    }

    override fun reset(): GameSnapshot {
        TODO("Not yet implemented")
    }

    override fun getElapsedTime(): Long {
        TODO("Not yet implemented")
    }

    override fun getHighScore(): HighScore {
        TODO("Not yet implemented")
    }
}