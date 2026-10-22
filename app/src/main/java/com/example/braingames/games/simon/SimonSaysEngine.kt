package com.example.braingames.games.simon

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.CellState
import com.example.braingames.core.Difficulty
import com.example.braingames.core.GameMeta
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameType

class SimonSaysEngine : GameRuleEngine {
    override val gameType: GameType = GameType.SimonSays
    override val meta: GameMeta = GameMeta(title = "Simon Says", boardRows = 5, boardCols = 5)

    val maxRound: Int = 10
    val initialHearts: Int = 3
    val stepHighlightMillis: Long = 420L
    val stepGapMillis: Long = 200L

    fun gridSide(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.Easy -> 2
        Difficulty.Medium -> 2
        Difficulty.Hard -> 3
    }

    fun createBoard(
        difficulty: Difficulty,
        sequence: List<BoardCoordinate>,
        playbackHighlight: BoardCoordinate?,
        inputProgress: Int
    ): BoardState {
        val side = gridSide(difficulty)
        val cells = List(side) { row ->
            List(side) { col ->
                val coord = BoardCoordinate(row, col)
                val inPrefix = (0 until inputProgress.coerceAtMost(sequence.size)).any { sequence[it] == coord }
                CellState(
                    value = if (inPrefix) "●" else "",
                    isHighlighted = coord == playbackHighlight
                )
            }
        }
        return BoardState(rows = side, cols = side, cells = cells)
    }
}
