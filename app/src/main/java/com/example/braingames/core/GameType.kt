package com.example.braingames.core

enum class GameType {
    Memory,
    SimonSays,
    PerilousPath,
    Math,
    Queens,
    Zip,
    Tango;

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
