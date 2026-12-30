package dev.suprex.subwaycoders.ui

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.wm.ToolWindowManager
import dev.suprex.subwaycoders.claude.ClaudeFocus

/** Boss key: hides every open player at once, and brings the same ones back on the next press. */
class TogglePlayersAction : DumbAwareAction() {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val windows = SubwayCodersToolWindowFactory.WINDOW_IDS
            .mapNotNull { ToolWindowManager.getInstance(project).getToolWindow(it) }
        val visible = windows.filter { it.isVisible }
        // Taken in both cases, so that Claude Code does not reopen players hidden with the boss key.
        val hiddenByClaude = ClaudeFocus.takeHidden(project)
        if (visible.isNotEmpty()) {
            project.putUserData(HIDING, true)
            project.putUserData(HIDDEN, visible.map { it.id }.toSet())
            visible.forEach { it.hide() }
            return
        }
        val ids = hiddenByClaude.ifEmpty { hiddenPlayers(project) }
        windows.filter { it.id in ids }.forEach { it.show(null) }
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = e.project != null
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    private fun hiddenPlayers(project: Project): Set<String> =
        project.getUserData(HIDDEN) ?: setOf(SubwayCodersToolWindowFactory.FALLBACK_WINDOW_ID)

    companion object {
        private val HIDDEN = Key.create<Set<String>>("SubwayCoders.hiddenByBossKey")
        private val HIDING = Key.create<Boolean>("SubwayCoders.bossKeyActive")

        /** True from hiding the players with the boss key until any player is opened again. */
        fun isHiding(project: Project): Boolean = project.getUserData(HIDING) == true

        fun playerShown(project: Project) = project.putUserData(HIDING, null)
    }
}
