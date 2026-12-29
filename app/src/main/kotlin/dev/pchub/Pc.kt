package dev.pchub

enum class Power { On, Waking, Off }

data class Pc(
    val id: String,
    val name: String,
    val power: Power,
    /** Replaces the usual status line, for example while Remote Desktop is opening. */
    val note: String? = null,
)
