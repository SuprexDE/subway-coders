package dev.suprex.subwaycoders.ui

import com.intellij.icons.AllIcons
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.ToggleAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory
import dev.suprex.subwaycoders.claude.ClaudeHookInstaller
import dev.suprex.subwaycoders.claude.ClaudeNotifyServer
import dev.suprex.subwaycoders.config.SubwayCodersSettings
import dev.suprex.subwaycoders.config.VideoConfigService

class SubwayCodersToolWindowFactory : ToolWindowFactory, DumbAware {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val service = VideoConfigService.instance
        service.ensureUserFile()

        val categories = service.config.categories.map { it.name }
        val preferred = DEFAULT_CATEGORY[toolWindow.id]
        val defaultCategory = preferred?.takeIf { it in categories } ?: categories.firstOrNull().orEmpty()

        val panel = SubwayCodersPanel(project, toolWindow.id, defaultCategory)
        val content = ContentFactory.getInstance().createContent(panel, "", false)
        content.setDisposer(panel)
        content.putUserData(SubwayCodersPanel.KEY, panel)
        toolWindow.contentManager.addContent(content)

        val settings = SubwayCodersSettings.instance
        val gearActions = DefaultActionGroup().apply {
            add(toggle("Show Controls", { !panel.areControlsHidden() }) { panel.setControlsHidden(!it) })
            add(toggle("Start Clips at a Random Position", { settings.randomStartEnabled }) { settings.randomStartEnabled = it })
            add(autoAdvanceMenu(settings))
            add(claudeMenu(project, settings))
            addSeparator()
            add(object : AnAction("Edit Config…", "Edit categories and clips", AllIcons.General.Settings) {
                override fun actionPerformed(e: AnActionEvent) = panel.openConfig()
            })
        }
        toolWindow.setAdditionalGearActions(gearActions)
    }

    private fun autoAdvanceMenu(settings: SubwayCodersSettings) = DefaultActionGroup("Next Clip After", true).apply {
        for (minutes in AUTO_ADVANCE_MINUTES) {
            val label = when (minutes) {
                0 -> "Never"
                1 -> "1 Minute"
                else -> "$minutes Minutes"
            }
            add(choice(label, { settings.autoAdvanceMinutes == minutes }) { settings.autoAdvanceMinutes = minutes })
        }
    }

    private fun claudeMenu(project: Project, settings: SubwayCodersSettings) = DefaultActionGroup("Claude Code", true).apply {
        val off = { !settings.claudeFocusEnabled }
        val onlyWhileWorking = { settings.claudeFocusEnabled && settings.claudeModeEnabled }
        val hideWhenNeeded = { settings.claudeFocusEnabled && !settings.claudeModeEnabled }
        add(choice("Off", off) { setClaudeEvents(project, false) })
        add(choice("Hide Players When Claude Needs Me", hideWhenNeeded) {
            settings.claudeModeEnabled = false
            setClaudeEvents(project, true)
        })
        add(choice("Show Players Only While Claude Works", onlyWhileWorking) {
            settings.claudeModeEnabled = true
            setClaudeEvents(project, true)
        })
        addSeparator()
        // The other two choices leave nothing to decide here.
        add(toggle("Reopen After Replying", { settings.claudeReopenEnabled }, enabled = hideWhenNeeded) {
            settings.claudeReopenEnabled = it
        })
    }

    private fun setClaudeEvents(project: Project, enabled: Boolean) {
        val settings = SubwayCodersSettings.instance
        if (settings.claudeFocusEnabled == enabled) return
        settings.claudeFocusEnabled = enabled
        ApplicationManager.getApplication().executeOnPooledThread {
            ClaudeHookInstaller.sync(enabled)
            if (enabled && ClaudeNotifyServer.instance.ensureStarted() == null) notifyPortBusy(project)
        }
    }

    /** One of several options in a submenu; picking the selected one again keeps it selected. */
    private fun choice(text: String, isSelected: () -> Boolean, select: () -> Unit) = toggle(text, isSelected) { select() }

    private fun toggle(
        text: String,
        isSelected: () -> Boolean,
        enabled: () -> Boolean = { true },
        setSelected: (Boolean) -> Unit,
    ) = object : ToggleAction(text) {
        override fun isSelected(e: AnActionEvent): Boolean = isSelected()
        override fun setSelected(e: AnActionEvent, state: Boolean) = setSelected(state)
        override fun update(e: AnActionEvent) {
            super.update(e)
            e.presentation.isEnabled = enabled()
        }
        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
    }

    private fun notifyPortBusy(project: Project) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP)
            .createNotification(
                "Claude Code events not available",
                "Port ${ClaudeNotifyServer.PORT} is already in use, probably by another IDE window. " +
                    "That window will handle Claude Code events instead.",
                NotificationType.INFORMATION,
            )
            .notify(project)
    }

    companion object {
        private val AUTO_ADVANCE_MINUTES = listOf(0, 1, 5, 10, 30)

        private const val NOTIFICATION_GROUP = "Subway Coders"

        private val DEFAULT_CATEGORY = mapOf(
            "Subway Coders (Left)" to "Minecraft Parkour",
            "Subway Coders (Right)" to "Subway Surfers",
            "Subway Coders (Top)" to "Temple Run",
            "Subway Coders (Bottom)" to "Minecraft Story",
        )

        const val FALLBACK_WINDOW_ID = "Subway Coders (Right)"

        val WINDOW_IDS: Set<String> = DEFAULT_CATEGORY.keys
    }
}
