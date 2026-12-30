package dev.suprex.subwaycoders.config

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.xmlb.annotations.XMap

@State(name = "SubwayCodersSettings", storages = [Storage("subwayCoders.xml")])
@Service(Service.Level.APP)
class SubwayCodersSettings : PersistentStateComponent<SubwayCodersSettings.State> {

    class WindowConfig {
        var categoryName: String = ""
        var customUrl: String = ""
        var controlsHidden: Boolean = false
        var doomscrollEnabled: Boolean = false
    }

    class State {
        @XMap
        var windows: MutableMap<String, WindowConfig> = HashMap()

        var claudeFocusEnabled: Boolean = true

        var claudeReopenEnabled: Boolean = true

        var randomStartEnabled: Boolean = true

        var autoAdvanceMinutes: Int = 0
    }

    private var state = State()

    override fun getState(): State = state

    override fun loadState(loaded: State) {
        state = loaded
    }

    var claudeFocusEnabled: Boolean
        get() = state.claudeFocusEnabled
        set(value) {
            state.claudeFocusEnabled = value
        }

    var claudeReopenEnabled: Boolean
        get() = state.claudeReopenEnabled
        set(value) {
            state.claudeReopenEnabled = value
        }

    var randomStartEnabled: Boolean
        get() = state.randomStartEnabled
        set(value) {
            state.randomStartEnabled = value
        }

    /** Minutes of visible playback after which the next clip starts; 0 means never. */
    var autoAdvanceMinutes: Int
        get() = state.autoAdvanceMinutes
        set(value) {
            state.autoAdvanceMinutes = value
        }

    fun configFor(windowId: String, defaultCategory: String): WindowConfig =
        state.windows.getOrPut(windowId) {
            WindowConfig().apply {
                categoryName = defaultCategory
            }
        }

    companion object {
        val instance: SubwayCodersSettings get() = service()
    }
}