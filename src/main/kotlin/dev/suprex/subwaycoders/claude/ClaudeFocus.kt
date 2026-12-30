package dev.suprex.subwaycoders.claude

import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.wm.ToolWindowManager
import dev.suprex.subwaycoders.config.SubwayCodersSettings
import dev.suprex.subwaycoders.player.PlayerVisibility
import dev.suprex.subwaycoders.player.PlayerWindows

object ClaudeFocus {

    private val log = logger<ClaudeFocus>()

    private const val TERMINAL_ID = "Terminal"

    /** Claude Code sessions that asked for something and haven't continued since, with the time they asked. */
    private val WAITING_SESSIONS = Key.create<MutableMap<String, Long>>("SubwayCoders.waitingSessions")

    /** [toolStartedAt] is only meaningful for "working", which is sent after a tool. */
    fun onEvent(type: String, cwd: String?, session: String, toolStartedAt: Long) {
        if (!SubwayCodersSettings.instance.claudeFocusEnabled) return
        val project = resolveProject(cwd) ?: run {
            log.info("Claude event '$type' ignored: no matching open project for cwd=$cwd")
            return
        }
        if (project.isDisposed) return
        val waiting = project.getUserData(WAITING_SESSIONS)
            ?: HashMap<String, Long>().also { project.putUserData(WAITING_SESSIONS, it) }
        when (type) {
            "notification" -> {
                collapse(project, "Claude needs you")
                waiting[session] = System.currentTimeMillis()
            }
            "stop" -> {
                collapse(project, "Claude is done")
                waiting -= session
            }
            "prompt" -> {
                waiting -= session
                expand(project, newPrompt = true)
            }
            // A tool that started after the question means Claude got its answer. One that ran alongside doesn't.
            "working" -> {
                if (toolStartedAt < (waiting[session] ?: return)) return
                waiting -= session
                expand(project, newPrompt = false)
            }
        }
    }

    private fun collapse(project: Project, banner: String) {
        val hidden = PlayerVisibility.of(project).hideForClaude(banner)
        // Without a visible player there is nothing to snap back from, so leave the focus alone.
        if (hidden.isEmpty()) return
        SubwayCodersSettings.instance.claudeModePlayers = ArrayList(hidden)
        terminal(project)?.activate(null)
    }

    private fun expand(project: Project, newPrompt: Boolean) {
        val settings = SubwayCodersSettings.instance
        val players = PlayerVisibility.of(project)
        var ids = players.takeHiddenByClaude()
        if (!settings.claudeModeEnabled && !settings.claudeReopenEnabled) return
        if (settings.claudeModeEnabled && newPrompt && ids.isEmpty()) {
            if (players.anyVisible || players.bossKeyActive) return
            ids = settings.claudeModePlayers.toSet().ifEmpty { setOf(PlayerWindows.FALLBACK_ID) }
        }
        players.reveal(ids, keepOpen = terminal(project))
    }

    private fun terminal(project: Project) = ToolWindowManager.getInstance(project).getToolWindow(TERMINAL_ID)

    private fun resolveProject(cwd: String?): Project? {
        val open = ProjectManager.getInstance().openProjects.filterNot { it.isDisposed }
        if (cwd.isNullOrBlank()) return open.singleOrNull()
        open.firstOrNull { it.basePath != null && FileUtil.pathsEqual(it.basePath, cwd) }?.let { return it }
        open.firstOrNull { it.basePath != null && FileUtil.isAncestor(it.basePath!!, cwd, false) }?.let { return it }
        return open.singleOrNull()
    }
}
