package dev.suprex.subwaycoders.player

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ToolWindowType

/**
 * Hides and shows the players of a project, and remembers which ones to bring back.
 * Used by Claude Code events and the boss key. Only call it on the EDT.
 */
@Service(Service.Level.PROJECT)
class PlayerVisibility(private val project: Project) {

    private val hiddenByClaude = LinkedHashSet<String>()
    private var lastHiddenByBossKey = setOf(PlayerWindows.FALLBACK_ID)

    /** True from hiding the players with the boss key until any player is opened again. */
    var bossKeyActive = false
        private set

    val anyVisible: Boolean get() = visible().isNotEmpty()

    /** Shows [banner] and fades the open players out. Returns their ids. */
    fun hideForClaude(banner: String): Set<String> {
        val windows = visible()
        for (window in windows) {
            hiddenByClaude += window.id
            viewOf(window)?.hideAnimated(banner) ?: window.hide()
        }
        return windows.map { it.id }.toSet()
    }

    /** Returns the players hidden by Claude Code events and forgets them, so they are only reopened once. */
    fun takeHiddenByClaude(): Set<String> = hiddenByClaude.toSet().also { hiddenByClaude.clear() }

    /** Fades players in, except those that would take the place of [keepOpen]. */
    fun reveal(ids: Set<String>, keepOpen: ToolWindow?) {
        for (window in windows(ids)) {
            if (!window.isVisible && wouldDisplace(window, keepOpen)) continue
            viewOf(window)?.reveal() ?: window.show(null)
        }
    }

    /** Boss key: hides every open player at once, or brings back the ones hidden last. */
    fun toggleAll() {
        val visible = visible()
        // Taken in both cases, so that Claude Code does not reopen players hidden with the boss key.
        val claudeIds = takeHiddenByClaude()
        if (visible.isEmpty()) {
            windows(claudeIds.ifEmpty { lastHiddenByBossKey }).forEach { it.show(null) }
            return
        }
        bossKeyActive = true
        lastHiddenByBossKey = visible.map { it.id }.toSet()
        visible.forEach { it.hide() }
    }

    /** Called when a player became visible, no matter who opened it. */
    fun onShown(windowId: String) {
        hiddenByClaude -= windowId
        bossKeyActive = false
    }

    private fun windows(ids: Set<String>): List<ToolWindow> {
        val manager = ToolWindowManager.getInstance(project)
        return ids.mapNotNull { manager.getToolWindow(it) }
    }

    private fun visible() = windows(PlayerWindows.IDS).filter { it.isVisible }

    private fun viewOf(window: ToolWindow): PlayerView? =
        window.contentManagerIfCreated?.contents?.firstNotNullOfOrNull { it.getUserData(PlayerView.KEY) }

    private fun wouldDisplace(window: ToolWindow, other: ToolWindow?): Boolean {
        if (other == null || !other.isVisible) return false
        if (!window.isDockedInIde() || !other.isDockedInIde()) return false
        return window.anchor == other.anchor && window.isSplitMode == other.isSplitMode
    }

    private fun ToolWindow.isDockedInIde() = type == ToolWindowType.DOCKED || type == ToolWindowType.SLIDING

    companion object {
        fun of(project: Project): PlayerVisibility = project.service()
    }
}
