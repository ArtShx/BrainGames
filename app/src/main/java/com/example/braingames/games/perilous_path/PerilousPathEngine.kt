package com.example.braingames.games.perilous_path

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.CellState
import com.example.braingames.core.GameMeta
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

enum class PerilousPhase {
    Setup,
    Preview,
    Playing,
    Failed,
    LevelClear,
    GameOver,
    Solved,
    RunEnded
}

enum class PerilousMode {
    Fixed,
    Endless,
    Infinite
}

data class PerilousLevel(
    val side: Int,
    val bombs: Set<BoardCoordinate>,
    val start: BoardCoordinate,
    val end: BoardCoordinate
)

class PerilousPathEngine : GameRuleEngine {
    override val gameType: GameType = GameType.PerilousPath
    override val meta: GameMeta = GameMeta(title = "Perilous Path", boardRows = 5, boardCols = 5)

    val initialLives: Int = 3
    val maxRound: Int = 10
    val previewMillis: Long = 2_000L
    val levelClearMillis: Long = 1_000L
    val failureMillis: Long = 1_500L

    fun maxBombsFor(side: Int): Int = side * side / 2

    fun sideFor(mode: PerilousMode, startSide: Int, level: Int): Int =
        if (mode == PerilousMode.Fixed) {
            startSide
        } else {
            min(startSide + (level - 1) / 3, MAX_SIDE)
        }

    fun bombsFor(mode: PerilousMode, startSide: Int, startBombs: Int, level: Int): Int {
        if (mode == PerilousMode.Fixed) return startBombs
        val side = sideFor(mode, startSide, level)
        return min(maxBombsFor(side), startBombs + (level - 1))
    }

    fun minDetourFor(mode: PerilousMode, level: Int): Int =
        if (mode == PerilousMode.Fixed) 0 else min((level - 1) / 2, MAX_DETOUR)

    fun previewMillisFor(mode: PerilousMode, level: Int): Long {
        if (mode == PerilousMode.Fixed) return previewMillis
        val effectiveLevel = max(level, 1)
        return max(MIN_PREVIEW_MILLIS, previewMillis - PREVIEW_DECREASE_MILLIS * (effectiveLevel - 1))
    }

    // 1..100 difficulty rating for level `level` of a run started with the given Setup values.
    // Non-decreasing in `level`; constant across levels in Fixed mode.
    fun difficultyRating(
        mode: PerilousMode,
        startSide: Int,
        startBombs: Int,
        level: Int
    ): Int {
        val effectiveLevel = max(level, 1)
        val sizeFactor = ((sideFor(mode, startSide, effectiveLevel) - RATING_MIN_SIDE).toDouble() /
            (MAX_SIDE - RATING_MIN_SIDE)).coerceIn(0.0, 1.0)
        val bombFactor = (bombsFor(mode, startSide, startBombs, effectiveLevel).toDouble() /
            maxBombsFor(startSide)).coerceIn(0.0, 1.0)
        val detourFactor = (minDetourFor(mode, effectiveLevel).toDouble() /
            MAX_DETOUR).coerceIn(0.0, 1.0)
        val memoryFactor = ((previewMillis - previewMillisFor(mode, effectiveLevel)).toDouble() /
            (previewMillis - MIN_PREVIEW_MILLIS)).coerceIn(0.0, 1.0)

        return (sizeFactor * RATING_WEIGHT_SIZE +
            bombFactor * RATING_WEIGHT_BOMBS +
            detourFactor * RATING_WEIGHT_DETOUR +
            memoryFactor * RATING_WEIGHT_PREVIEW)
            .roundToInt()
            .coerceIn(1, 100)
    }

    // Required endpoint separation as a fraction of the board's maximum Mahalanobis distance.
    // Derived from the same 1..100 rating, so it rises with level in Endless/Infinite and stays
    // constant for a Fixed Setup.
    fun minEndpointSeparationFor(
        mode: PerilousMode,
        startSide: Int,
        startBombs: Int,
        level: Int
    ): Double {
        val rating = difficultyRating(mode, startSide, startBombs, level)
        return SEPARATION_RATIO_MIN +
            (SEPARATION_RATIO_MAX - SEPARATION_RATIO_MIN) * (rating - 1) / 99.0
    }

    fun generateLevel(
        side: Int,
        bombCount: Int,
        minDetour: Int = 0,
        random: Random = Random.Default,
        minSeparationRatio: Double = 0.0
    ): PerilousLevel {
        require(side >= 2) { "side must be >= 2" }
        require(bombCount in 1..maxBombsFor(side)) {
            "bombCount must be between 1 and ${maxBombsFor(side)}"
        }
        require(side * side - bombCount >= 2) { "not enough non-bomb cells" }
        require(minDetour >= 0) { "minDetour must be >= 0" }

        val allCells = allCells(side)
        val endpointPairs = endpointPairs(side, minSeparationRatio)
        var best: PerilousLevel? = null
        var bestLength = -1

        repeat(MAX_ATTEMPTS) {
            val (start, end) = endpointPairs[random.nextInt(endpointPairs.size)]

            val bombs = allCells
                .filter { it != start && it != end }
                .shuffled(random)
                .take(bombCount)
                .toSet()

            val shortest = shortestPathLength(side, start, end, bombs) ?: return@repeat
            val candidate = PerilousLevel(side = side, bombs = bombs, start = start, end = end)
            val required = manhattanDistance(start, end) + 1 + minDetour
            if (shortest >= required) return candidate

            if (shortest > bestLength) {
                bestLength = shortest
                best = candidate
            }
        }

        return best ?: fallbackLevel(side, bombCount, allCells, endpointPairs, random)
    }

    // Endpoint pairs that satisfy the Manhattan separation invariant and, when possible, the
    // difficulty's Mahalanobis separation target. If no pair reaches the target (small board),
    // every Manhattan-valid pair is returned as a best-effort fallback.
    private fun endpointPairs(
        side: Int,
        minSeparationRatio: Double
    ): List<Pair<BoardCoordinate, BoardCoordinate>> {
        val cells = allCells(side)
        val threshold = minSeparationRatio * maxMahalanobisDistance(side)
        val valid = mutableListOf<Pair<BoardCoordinate, BoardCoordinate>>()
        val separated = mutableListOf<Pair<BoardCoordinate, BoardCoordinate>>()
        for (i in cells.indices) {
            for (j in i + 1 until cells.size) {
                val start = cells[i]
                val end = cells[j]
                if (manhattanDistance(start, end) < 2) continue
                val pair = start to end
                valid.add(pair)
                if (mahalanobisDistance(side, start, end) >= threshold) separated.add(pair)
            }
        }
        return separated.ifEmpty { valid }
    }

    fun hasPath(
        side: Int,
        start: BoardCoordinate,
        end: BoardCoordinate,
        blocked: Set<BoardCoordinate>
    ): Boolean = shortestPathLength(side, start, end, blocked) != null

    // Number of cells on the shortest 4-connected path, or null if the target is unreachable.
    fun shortestPathLength(
        side: Int,
        start: BoardCoordinate,
        end: BoardCoordinate,
        blocked: Set<BoardCoordinate>
    ): Int? {
        if (start in blocked || end in blocked) return null

        val distances = mutableMapOf(start to 1)
        val queue = ArrayDeque<BoardCoordinate>()
        queue.addLast(start)

        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            val distance = distances.getValue(cell)
            if (cell == end) return distance
            for (neighbour in neighbours(cell, side)) {
                if (neighbour !in blocked && neighbour !in distances) {
                    distances[neighbour] = distance + 1
                    queue.addLast(neighbour)
                }
            }
        }
        return null
    }

    fun createBoard(
        level: PerilousLevel,
        phase: PerilousPhase,
        path: List<BoardCoordinate>,
        revealBombs: Boolean
    ): BoardState {
        val pathCells = path.toSet()
        val showEndpoints = phase != PerilousPhase.Setup && phase != PerilousPhase.Preview
        // Carrying the selection in the board state makes the snapshot differ when a path
        // starts or clears; otherwise StateFlow would drop the equal snapshot and the UI
        // would not repaint the endpoint selection.
        val selectedEndpoint = path.firstOrNull()

        val cells = List(level.side) { row ->
            List(level.side) { col ->
                val coord = BoardCoordinate(row, col)
                val value = when {
                    revealBombs && coord in level.bombs -> "X"
                    showEndpoints && coord == level.start -> "S"
                    showEndpoints && coord == level.end -> "E"
                    coord in pathCells -> "●"
                    else -> ""
                }
                CellState(
                    value = value,
                    isSelected = showEndpoints && coord == selectedEndpoint,
                    isHighlighted = showEndpoints && (coord == level.start || coord == level.end)
                )
            }
        }
        return BoardState(rows = level.side, cols = level.side, cells = cells)
    }

    private fun fallbackLevel(
        side: Int,
        bombCount: Int,
        allCells: List<BoardCoordinate>,
        endpointPairs: List<Pair<BoardCoordinate, BoardCoordinate>>,
        random: Random
    ): PerilousLevel {
        val (start, end) = endpointPairs[random.nextInt(endpointPairs.size)]

        // Lock an L-shaped Manhattan corridor so connectivity is guaranteed.
        val corridor = mutableSetOf<BoardCoordinate>()
        val rowStep = if (end.row >= start.row) 1 else -1
        var row = start.row
        while (row != end.row) {
            corridor.add(BoardCoordinate(row, start.col))
            row += rowStep
        }
        corridor.add(BoardCoordinate(end.row, start.col))

        val colStep = if (end.col >= start.col) 1 else -1
        var col = start.col
        while (col != end.col) {
            corridor.add(BoardCoordinate(end.row, col))
            col += colStep
        }
        corridor.add(end)

        val bombs = allCells
            .filter { it !in corridor }
            .shuffled(random)
            .take(bombCount)
            .toSet()

        return PerilousLevel(side = side, bombs = bombs, start = start, end = end)
    }

    private fun allCells(side: Int): List<BoardCoordinate> = buildList {
        repeat(side) { row ->
            repeat(side) { col ->
                add(BoardCoordinate(row, col))
            }
        }
    }

    private fun neighbours(cell: BoardCoordinate, side: Int): List<BoardCoordinate> {
        val result = mutableListOf<BoardCoordinate>()
        if (cell.row > 0) result.add(BoardCoordinate(cell.row - 1, cell.col))
        if (cell.row < side - 1) result.add(BoardCoordinate(cell.row + 1, cell.col))
        if (cell.col > 0) result.add(BoardCoordinate(cell.row, cell.col - 1))
        if (cell.col < side - 1) result.add(BoardCoordinate(cell.row, cell.col + 1))
        return result
    }

    fun manhattanDistance(a: BoardCoordinate, b: BoardCoordinate): Int =
        abs(a.row - b.row) + abs(a.col - b.col)

    // Distance between two cells under the uniform distribution of board cells. With independent
    // rows/columns of variance (side^2 - 1) / 12, the Mahalanobis distance reduces to the
    // Euclidean separation divided by that per-axis standard deviation.
    fun mahalanobisDistance(side: Int, a: BoardCoordinate, b: BoardCoordinate): Double {
        val variance = (side * side - 1) / 12.0
        val dRow = (a.row - b.row).toDouble()
        val dCol = (a.col - b.col).toDouble()
        return sqrt((dRow * dRow + dCol * dCol) / variance)
    }

    fun maxMahalanobisDistance(side: Int): Double =
        mahalanobisDistance(side, BoardCoordinate(0, 0), BoardCoordinate(side - 1, side - 1))

    private companion object {
        const val MAX_ATTEMPTS = 100
        const val MAX_SIDE = 8
        const val MAX_DETOUR = 3
        const val MIN_PREVIEW_MILLIS = 800L
        const val PREVIEW_DECREASE_MILLIS = 150L
        const val SEPARATION_RATIO_MIN = 0.20
        const val SEPARATION_RATIO_MAX = 0.85
        const val RATING_MIN_SIDE = 4
        const val RATING_WEIGHT_SIZE = 20.0
        const val RATING_WEIGHT_BOMBS = 40.0
        const val RATING_WEIGHT_DETOUR = 25.0
        const val RATING_WEIGHT_PREVIEW = 15.0
    }
}
