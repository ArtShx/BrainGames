package com.example.braingames.core

enum class GameType {
    Memory,
    SimonSays,
    PerilousPath,
    Queens,
    Zip,
    Tango,
    Math;

    fun isImplemented(): Boolean {
        return when (this) {
            Memory -> true
            SimonSays -> true
            PerilousPath -> true
            Math -> true
            else -> false
        }
    }
}

enum class Difficulty {
    Easy,
    Medium,
    Hard
}
