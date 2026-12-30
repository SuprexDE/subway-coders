package dev.suprex.subwaycoders.player

import com.intellij.openapi.util.Key

/** What a tool window's content offers for hiding and showing it smoothly. */
interface PlayerView {
    fun hideAnimated(banner: String)
    fun reveal()

    companion object {
        val KEY = Key.create<PlayerView>("SubwayCoders.playerView")
    }
}

/** The tool windows registered in plugin.xml. */
object PlayerWindows {

    val DEFAULT_CATEGORIES = mapOf(
        "Subway Coders (Left)" to "Minecraft Parkour",
        "Subway Coders (Right)" to "Subway Surfers",
        "Subway Coders (Top)" to "Temple Run",
        "Subway Coders (Bottom)" to "Minecraft Story",
    )

    val IDS: Set<String> = DEFAULT_CATEGORIES.keys

    /** Opened when no player was open before. */
    const val FALLBACK_ID = "Subway Coders (Right)"
}
