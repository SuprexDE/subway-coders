package dev.suprex.subwaycoders.claude

import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ToolWindowType
import dev.suprex.subwaycoders.config.SubwayCodersSettings
import dev.suprex.subwaycoders.ui.SubwayCodersPanel
import dev.suprex.subwaycoders.ui.SubwayCodersToolWindowFactory
import dev.suprex.subwaycoders.ui.TogglePlayersAction

object ClaudeFocus {

    private val log = logger<ClaudeFocus>()

    private const val TERMINAL_ID = "Terminal"

    private val HIDDEN_BY_CLAUDE = Key.create<MutableSet<String>>("SubwayCoders.hiddenByClaude")

    /** The Claude Code session that asked for something and hasn't continued since. */
    private val WAITING_SESSION = Key.create<String>("SubwayCoders.waitingSession")

    fun onEvent(type: String, cwd: String?, session: String?) {
        if (!SubwayCodersSettings.instance.claudeFocusEnabled) return
        val project = resolveProject(cwd) ?: run {
            log.info("Claude event '$type' ignored: no matching open project for cwd=$cwd")
            return
        }
        if (project.isDisposed) return
        when (type) {
            "notification" -> {
                collapse(project, "Claude needs you")
                project.putUserData(WAITING_SESSION, session.orEmpty())
            }
            "stop" -> {
                collapse(project, "Claude is done")
                project.putUserData(WAITING_SESSION, null)
            }
            "prompt" -> expand(project, newPrompt = true)
            // Sent after every tool. Only the first one after a question matters: Claude got its answer.
            "working" -> if (project.getUserData(WAITING_SESSION) == session.orEmpty()) expand(project, newPrompt = false)
        }
    }

    fun forget(project: Project, windowId: String) {
        project.getUserData(HIDDEN_BY_CLAUDE)?.remove(windowId)
    }

    /** Returns the players hidden by Claude Code events and forgets them, so the next prompt won't reopen them. */
    fun takeHidden(project: Project): Set<String> {
        project.putUserData(WAITING_SESSION, null)
        val hidden = project.getUserData(HIDDEN_BY_CLAUDE) ?: return emptySet()
        return hidden.toSet().also { hidden.clear() }
    }

    private fun collapse(project: Project, banner: String) {
        val twm = ToolWindowManager.getInstance(project)
        val hidden = hiddenSet(project)
        val visible = SubwayCodersToolWindowFactory.WINDOW_IDS
            .mapNotNull { id -> twm.getToolWindow(id)?.takeIf { it.isVisible } }
        // Without a visible player there is nothing to snap back from, so leave the focus alone.
        if (visible.isEmpty()) return
        SubwayCodersSettings.instance.claudeModePlayers = visible.mapTo(ArrayList()) { it.id }
        for (window in visible) {
            hidden += window.id
            panelOf(window)?.hideAnimated(banner) ?: window.hide()
        }
        twm.getToolWindow(TERMINAL_ID)?.activate(null)
    }

    private fun expand(project: Project, newPrompt: Boolean) {
        val settings = SubwayCodersSettings.instance
        val claudeMode = settings.claudeModeEnabled
        var ids = takeHidden(project)
        if (!claudeMode && !settings.claudeReopenEnabled) return
        val twm = ToolWindowManager.getInstance(project)
        if (claudeMode && newPrompt && ids.isEmpty()) {
            val anyVisible = SubwayCodersToolWindowFactory.WINDOW_IDS.any { twm.getToolWindow(it)?.isVisible == true }
            if (anyVisible || TogglePlayersAction.isHiding(project)) return
            ids = settings.claudeModePlayers.toSet().ifEmpty { setOf(SubwayCodersToolWindowFactory.FALLBACK_WINDOW_ID) }
        }
        val terminal = twm.getToolWindow(TERMINAL_ID)
        for (id in ids) {
            val window = twm.getToolWindow(id) ?: continue
            if (!window.isVisible && wouldDisplace(window, terminal)) continue
            panelOf(window)?.reveal() ?: window.show(null)
        }
    }

    private fun wouldDisplace(window: ToolWindow, terminal: ToolWindow?): Boolean {
        if (terminal == null || !terminal.isVisible) return false
        if (!window.isDockedInIde() || !terminal.isDockedInIde()) return false
        return window.anchor == terminal.anchor && window.isSplitMode == terminal.isSplitMode
    }

    private fun ToolWindow.isDockedInIde() = type == ToolWindowType.DOCKED || type == ToolWindowType.SLIDING

    private fun hiddenSet(project: Project): MutableSet<String> =
        project.getUserData(HIDDEN_BY_CLAUDE) ?: LinkedHashSet<String>().also { project.putUserData(HIDDEN_BY_CLAUDE, it) }

    private fun panelOf(window: ToolWindow): SubwayCodersPanel? =
        window.contentManagerIfCreated?.contents?.firstNotNullOfOrNull { it.getUserData(SubwayCodersPanel.KEY) }

    private fun resolveProject(cwd: String?): Project? {
        val open = ProjectManager.getInstance().openProjects.filterNot { it.isDisposed }
        if (cwd.isNullOrBlank()) return open.singleOrNull()
        open.firstOrNull { it.basePath != null && FileUtil.pathsEqual(it.basePath, cwd) }?.let { return it }
        open.firstOrNull { it.basePath != null && FileUtil.isAncestor(it.basePath!!, cwd, false) }?.let { return it }
        return open.singleOrNull()
    }
}
