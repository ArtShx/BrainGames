package com.example.braingames.core

enum class GameType {
    Memory,
    SimonSays,
    PerilousPath,
    Math,
    CellCount,
    Queens,
    Zip,
    Tango;

    fun isImplemented(): Boolean {
        return when (this) {
            Memory -> true
            SimonSays -> true
            PerilousPath -> true
            Math -> true
            CellCount -> true
            else -> false
        }
    }
}

enum class Difficulty {
    Easy,
    Medium,
    Hard
}
