package dev.suprex.subwaycoders.ui

import com.intellij.icons.AllIcons
import com.intellij.ide.BrowserUtil
import com.intellij.ide.ui.LafManagerListener
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionToolbar
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.KeepPopupOnPerform
import com.intellij.openapi.actionSystem.ToggleAction
import com.intellij.openapi.actionSystem.ex.ComboBoxAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.InputValidator
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.IconLoader
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.util.Alarm
import dev.suprex.subwaycoders.config.SubwayCodersSettings
import dev.suprex.subwaycoders.config.VideoConfigListener
import dev.suprex.subwaycoders.config.VideoConfigService
import dev.suprex.subwaycoders.player.PlayerController
import dev.suprex.subwaycoders.player.PlayerView
import dev.suprex.subwaycoders.player.PlayerVisibility
import dev.suprex.subwaycoders.stats.WatchTimeTracker
import dev.suprex.subwaycoders.youtube.extractVideoId
import java.awt.BorderLayout
import javax.swing.JComponent
import javax.swing.JPanel

class SubwayCodersPanel(
    private val project: Project,
    private val windowId: String,
    defaultCategory: String,
) : JPanel(BorderLayout()), PlayerView, Disposable {

    private val config = SubwayCodersSettings.instance.configFor(windowId, defaultCategory)
    private val controller = PlayerController(config, ::openConfig)
    private var lastVisible = true
    private val watchKey = "${project.locationHash}/$windowId"
    private val advanceAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
    private val fadeAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)

    private var actionToolbar: ActionToolbar? = null

    init {
        Disposer.register(this, controller)
        if (controller.supported) {
            ensureValidCategory()
            val bar = buildToolbar().component
            bar.isVisible = !config.controlsHidden
            add(bar, BorderLayout.NORTH)
            add(controller.component, BorderLayout.CENTER)
            val appBus = ApplicationManager.getApplication().messageBus.connect(this)
            appBus.subscribe(LafManagerListener.TOPIC, LafManagerListener { controller.reloadIfThemeFlipped() })
            appBus.subscribe(VideoConfigListener.TOPIC, VideoConfigListener { onConfigChanged() })
            project.messageBus.connect(this)
                .subscribe(
                    ToolWindowManagerListener.TOPIC,
                    object : ToolWindowManagerListener {
                        override fun stateChanged(manager: ToolWindowManager) {
                            val visible = manager.getToolWindow(windowId)?.isVisible == true
                            if (visible != lastVisible) onVisibilityChanged(visible)
                        }
                    },
                )
            controller.reload()
            lastVisible = toolWindow()?.isVisible == true
            WatchTimeTracker.instance.setWatching(watchKey, lastVisible)
            if (lastVisible) PlayerVisibility.of(project).onShown(windowId) else controller.setPlaybackPaused(true)
            scheduleAdvance()
        } else {
            add(controller.component, BorderLayout.CENTER)
        }
    }

    private fun categories() = VideoConfigService.instance.config.categories

    private fun categoryNames() = categories().map { it.name }

    private fun buildToolbar(): ActionToolbar {
        val group = DefaultActionGroup().apply {
            add(CategoryAction())
            add(NextClipAction())
            add(OpenInBrowserAction())
        }
        return ActionManager.getInstance().createActionToolbar(TOOLBAR_PLACE, group, true).also {
            it.targetComponent = this
            actionToolbar = it
        }
    }

    fun openConfig() = openConfigFile()

    private fun onVisibilityChanged(visible: Boolean) {
        lastVisible = visible
        controller.setPlaybackPaused(!visible)
        WatchTimeTracker.instance.setWatching(watchKey, visible)
        if (!visible) return
        fadeAlarm.cancelAllRequests()
        controller.fade(true, FADE_MS)
        PlayerVisibility.of(project).onShown(windowId)
    }

    private fun scheduleAdvance() {
        advanceAlarm.addRequest({
            if (lastVisible) controller.advanceAfter(ADVANCE_TICK_MS.toLong())
            scheduleAdvance()
        }, ADVANCE_TICK_MS)
    }

    override fun hideAnimated(banner: String) {
        fadeAlarm.cancelAllRequests()
        controller.showBanner(banner)
        fadeAlarm.addRequest(::fadeOutAndHide, BANNER_MS)
    }

    private fun fadeOutAndHide() {
        controller.fade(false, FADE_MS)
        fadeAlarm.addRequest({ toolWindow()?.hide() }, FADE_MS)
    }

    override fun reveal() {
        fadeAlarm.cancelAllRequests()
        val window = toolWindow() ?: return
        if (window.isVisible) controller.fade(true, FADE_MS) else window.show(null)
    }

    private fun toolWindow() = ToolWindowManager.getInstance(project).getToolWindow(windowId)

    fun areControlsHidden(): Boolean = config.controlsHidden

    fun setControlsHidden(hidden: Boolean) {
        config.controlsHidden = hidden
        actionToolbar?.component?.let {
            it.isVisible = !hidden
            it.revalidate()
            it.repaint()
        }
    }

    private fun selectCategory(name: String) {
        config.categoryName = name
        config.customUrl = ""
        config.doomscrollEnabled = false
        controller.reload()
        actionToolbar?.updateActionsAsync()
    }

    private fun nextClip() {
        VideoConfigService.instance.reload()
        ensureValidCategory()
        controller.reload()
        actionToolbar?.updateActionsAsync()
    }

    private fun onConfigChanged() {
        ensureValidCategory()
        controller.reloadIfClipRemoved()
        actionToolbar?.updateActionsAsync()
    }

    private fun promptForUrl() {
        val input = Messages.showInputDialog(
            project,
            "Paste a YouTube or direct video URL:",
            "Play Video URL",
            null,
            config.customUrl,
            UrlValidator,
        ) ?: return
        config.customUrl = input.trim()
        config.doomscrollEnabled = false
        controller.reload()
        actionToolbar?.updateActionsAsync()
    }

    private fun addClip() {
        val dialog = AddClipDialog(project, categoryNames(), config.categoryName, config.customUrl)
        if (!dialog.showAndGet()) return
        val category = dialog.category
        val clip = try {
            VideoConfigService.instance.addClip(project, category, dialog.url)
        } catch (e: Exception) {
            Messages.showErrorDialog(project, "categories.json could not be changed.\n${VideoConfigService.instance.describe(e)}", "Add Clip")
            return
        }
        config.categoryName = category
        config.customUrl = ""
        config.doomscrollEnabled = false
        controller.play(clip)
        actionToolbar?.updateActionsAsync()
    }

    private fun clearCustomUrl() {
        config.customUrl = ""
        config.doomscrollEnabled = false
        controller.reload()
        actionToolbar?.updateActionsAsync()
    }

    private fun hasCustomUrl() = config.customUrl.isNotBlank()

    private fun ensureValidCategory() {
        // A broken config must not overwrite the saved choice; it is checked again once the file is fixed.
        if (VideoConfigService.instance.error != null) return
        val names = categoryNames()
        if (config.categoryName !in names) {
            config.categoryName = names.firstOrNull().orEmpty()
        }
    }

    private fun toggleDoomscroll(enabled: Boolean) {
        config.doomscrollEnabled = enabled
        if (enabled) config.customUrl = ""
        controller.reload()
        actionToolbar?.updateActionsAsync()
    }

    private fun openConfigFile() {
        val service = VideoConfigService.instance
        service.ensureUserFile()
        val file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(service.configFile) ?: return
        FileEditorManager.getInstance(project).openFile(file, true)
    }

    override fun dispose() = WatchTimeTracker.instance.setWatching(watchKey, false)

    private inner class CategoryAction : ComboBoxAction() {
        override fun createPopupActionGroup(button: JComponent, dataContext: DataContext): DefaultActionGroup =
            DefaultActionGroup().apply {
                for (name in categoryNames()) {
                    add(object : ToggleAction(name) {
                        init {
                            templatePresentation.keepPopupOnPerform = KeepPopupOnPerform.Never
                        }

                        override fun isSelected(e: AnActionEvent) =
                            !config.doomscrollEnabled && !hasCustomUrl() && config.categoryName == name

                        override fun setSelected(e: AnActionEvent, state: Boolean) = selectCategory(name)

                        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
                    })
                }
                addSeparator()
                add(object : ToggleAction("Doomscroll (YouTube Shorts)", null, AllIcons.Actions.MoveDown) {
                    init {
                        templatePresentation.keepPopupOnPerform = KeepPopupOnPerform.Never
                    }

                    override fun isSelected(e: AnActionEvent) = config.doomscrollEnabled
                    override fun setSelected(e: AnActionEvent, state: Boolean) = toggleDoomscroll(state)
                    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
                })
                addSeparator()
                add(object : AnAction("Paste video URL…", null, AllIcons.Actions.MenuPaste) {
                    override fun actionPerformed(e: AnActionEvent) = promptForUrl()
                })
                add(object : AnAction("Add Clip to Category…", null, AllIcons.General.Add) {
                    override fun actionPerformed(e: AnActionEvent) = addClip()
                })
                if (hasCustomUrl()) {
                    add(object : AnAction("Clear custom URL", null, AllIcons.Actions.Cancel) {
                        override fun actionPerformed(e: AnActionEvent) = clearCustomUrl()
                    })
                }
            }

        override fun update(e: AnActionEvent) {
            e.presentation.text = when {
                config.doomscrollEnabled -> "Doomscroll"
                hasCustomUrl() -> "Custom URL"
                else -> config.categoryName.ifEmpty { "Category" }
            }
            e.presentation.description = config.customUrl.ifBlank { null }
        }

        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
    }

    private inner class NextClipAction : AnAction(
        "Next Clip",
        "Play another clip from this category and re-read the config",
        NEXT_CLIP_ICON,
    ) {
        override fun actionPerformed(e: AnActionEvent) = nextClip()

        override fun update(e: AnActionEvent) {
            e.presentation.isVisible = !config.doomscrollEnabled
            e.presentation.isEnabled = !hasCustomUrl()
        }

        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
    }

    private inner class OpenInBrowserAction : AnAction(
        "Open in Browser",
        "Open the current clip in your browser",
        AllIcons.General.Web,
    ) {
        override fun actionPerformed(e: AnActionEvent) {
            controller.externalUrl()?.let { BrowserUtil.browse(it) }
        }

        override fun update(e: AnActionEvent) {
            e.presentation.isEnabled = controller.externalUrl() != null
        }

        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
    }

    private object UrlValidator : InputValidator {
        override fun checkInput(input: String?): Boolean {
            val s = input?.trim().orEmpty()
            return s.isEmpty() || extractVideoId(s) != null || s.startsWith("https://") || s.startsWith("http://")
        }

        override fun canClose(input: String?): Boolean = checkInput(input)
    }

    private companion object {
        private val NEXT_CLIP_ICON = IconLoader.getIcon("/icons/nextClip.svg", SubwayCodersPanel::class.java)

        private const val TOOLBAR_PLACE = "SubwayCodersToolbar"
        private const val FADE_MS = 350
        private const val BANNER_MS = 1200
        private const val ADVANCE_TICK_MS = 5_000
    }
}
