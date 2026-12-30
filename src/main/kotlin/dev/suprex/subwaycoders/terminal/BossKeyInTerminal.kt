package dev.suprex.subwaycoders.terminal

import com.intellij.terminal.frontend.view.TerminalAllowedActionsProvider

/** The Terminal keeps most shortcuts for itself; this lets the boss key through, e.g. while typing to Claude. */
class BossKeyInTerminal : TerminalAllowedActionsProvider {
    override fun getActionIds(): List<String> = listOf("SubwayCoders.TogglePlayers")
}
