package dev.suprex.subwaycoders.ui

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAwareAction
import dev.suprex.subwaycoders.player.PlayerVisibility

/** Boss key: hides every open player at once, and brings the same ones back on the next press. */
class TogglePlayersAction : DumbAwareAction() {

    override fun actionPerformed(e: AnActionEvent) {
        PlayerVisibility.of(e.project ?: return).toggleAll()
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = e.project != null
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT
}
