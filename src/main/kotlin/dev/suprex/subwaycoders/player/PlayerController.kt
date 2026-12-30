package dev.suprex.subwaycoders.player

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.Disposer
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.ui.jcef.JBCefBrowserBase
import com.intellij.ui.jcef.JBCefJSQuery
import com.intellij.util.Alarm
import dev.suprex.subwaycoders.config.SubwayCodersSettings
import dev.suprex.subwaycoders.config.VideoConfigService
import dev.suprex.subwaycoders.youtube.buildWatchUrl
import dev.suprex.subwaycoders.youtube.clipKey
import dev.suprex.subwaycoders.youtube.extractVideoId
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.network.CefCookie
import java.util.Date
import javax.swing.JComponent
import javax.swing.SwingConstants
import kotlin.random.Random

class PlayerController(
    private val config: SubwayCodersSettings.WindowConfig,
    private val editConfig: () -> Unit,
) : Disposable {

    private val browser: JBCefBrowser? = if (JBCefApp.isSupported()) JBCefBrowser() else null
    private var currentClip: String? = null
    private var lastBright = JBColor.isBright()
    private var playedMs = 0L
    private val advanceAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
    private val failedClips = HashSet<String>()
    private var disposed = false

    @Volatile
    private var paused = false

    val supported: Boolean get() = browser != null

    val component: JComponent = browser?.component ?: unsupportedLabel()

    init {
        browser?.let(::listenToPage)
    }

    /** Loads what the user picked. Clips that failed before get another chance. */
    fun reload() {
        failedClips.clear()
        load()
    }

    private fun load() {
        val b = browser ?: return
        if (config.doomscrollEnabled) {
            currentClip = null
            applyYouTubeTheme()
            b.loadURL(YOUTUBE_SHORTS_URL)
            return
        }
        val clip = pickClip()
        if (clip != null) {
            play(clip)
            return
        }
        currentClip = null
        b.loadHTML(PlayerHtml.emptyPage())
    }

    fun play(clip: String) {
        val b = browser ?: return
        currentClip = clip
        playedMs = 0
        val id = extractVideoId(clip)
        // A pasted link is something the user picked to watch, so that one starts at the beginning.
        val randomStart = config.customUrl.isBlank() && SubwayCodersSettings.instance.randomStartEnabled
        if (id != null) b.loadURL(EmbedServer.instance.pageUrl(id, muted = true, randomStart))
        else b.loadHTML(PlayerHtml.videoPage(clip, randomStart))
    }

    private fun scheduleAdvance() {
        advanceAlarm.addRequest({
            countPlayback()
            scheduleAdvance()
        }, ADVANCE_TICK_MS)
    }

    /** Moves on to the next clip when it's time. */
    private fun countPlayback() {
        val minutes = SubwayCodersSettings.instance.autoAdvanceMinutes
        if (minutes <= 0 || !playsCategory()) return
        playedMs += ADVANCE_TICK_MS
        if (playedMs >= minutes * 60_000L && hasOtherClip()) load()
    }

    private fun skipFailed(source: String) {
        val clip = currentClip ?: return
        // A late report from the previous page must not skip the clip that replaced it.
        if (disposed || source != clipKey(clip)) return
        if (!playsCategory()) {
            browser?.loadHTML(PlayerHtml.customUrlFailedPage())
            return
        }
        failedClips += clip
        if (hasOtherClip()) {
            load()
            return
        }
        // Without a current clip, the next change to the config tries the category again.
        currentClip = null
        browser?.loadHTML(PlayerHtml.nothingPlayablePage())
    }

    private fun playsCategory() = !config.doomscrollEnabled && config.customUrl.isBlank()

    private fun hasOtherClip() = categoryClips().any { it != currentClip && it !in failedClips }

    private fun createQuery(b: JBCefBrowser, handle: (String) -> Unit): JBCefJSQuery {
        val query = JBCefJSQuery.create(b as JBCefBrowserBase)
        Disposer.register(this, query)
        query.addHandler { argument ->
            ApplicationManager.getApplication().invokeLater { handle(argument) }
            null
        }
        return query
    }

    private fun listenToPage(b: JBCefBrowser) {
        val failed = createQuery(b, ::skipFailed)
        val edit = createQuery(b) { if (!disposed) editConfig() }
        b.jbCefClient.addLoadHandler(
            object : CefLoadHandlerAdapter() {
                override fun onLoadEnd(browser: CefBrowser, frame: CefFrame, httpStatusCode: Int) {
                    if (!frame.isMain) return
                    // Only our own pages define clipFailed or messagePage; the Shorts feed is left alone.
                    browser.executeJavaScript(
                        "if (window.clipFailed) { window.onClipFailed = function(clip){ ${failed.inject("clip")} };" +
                            " if (window.failedClip) window.onClipFailed(window.failedClip); }" +
                            " if (window.messagePage) window.editConfig = function(){ ${edit.inject("''")} };",
                        frame.url,
                        0,
                    )
                    // Pages start playing on their own, also when they were loaded while the player is hidden.
                    if (paused) browser.executeJavaScript(PlayerHtml.pauseScript(true), frame.url, 0)
                }
            },
            b.cefBrowser,
        )
    }

    fun reloadIfThemeFlipped() {
        val bright = JBColor.isBright()
        if (bright == lastBright) return
        lastBright = bright
        if (config.doomscrollEnabled) reload()
    }

    fun setPlaybackPaused(pause: Boolean) {
        paused = pause
        advanceAlarm.cancelAllRequests()
        if (!pause) scheduleAdvance()
        runScript(PlayerHtml.pauseScript(pause))
    }

    fun fade(visible: Boolean, durationMs: Int) = runScript(PlayerHtml.fadeScript(visible, durationMs))

    fun showBanner(text: String) = runScript(PlayerHtml.bannerScript(text))

    private fun runScript(script: String) {
        val b = browser ?: return
        b.cefBrowser.executeJavaScript(script, b.cefBrowser.url ?: "", 0)
    }

    fun externalUrl(): String? =
        if (config.doomscrollEnabled) YOUTUBE_SHORTS_URL else currentClip?.let { watchOrDirect(it) }

    fun reloadIfClipRemoved() {
        if (!playsCategory()) return
        val clips = categoryClips()
        val clip = currentClip
        val outdated = if (clip == null) clips.isNotEmpty() else clip !in clips
        if (outdated) reload()
    }

    private fun categoryClips(): List<String> =
        VideoConfigService.instance.config.categories
            .firstOrNull { it.name == config.categoryName }?.clips.orEmpty()

    private fun pickClip(): String? {
        val custom = config.customUrl.trim()
        if (custom.isNotEmpty()) return custom
        val clips = categoryClips()
        val playable = clips.filter { it !in failedClips }.ifEmpty { clips }
        val candidates = playable.filter { it != currentClip }.ifEmpty { playable }
        return if (candidates.isEmpty()) null else candidates[Random.nextInt(candidates.size)]
    }

    private fun watchOrDirect(clip: String): String {
        val id = extractVideoId(clip)
        return if (id != null) buildWatchUrl(id) else clip
    }

    private fun applyYouTubeTheme() {
        val manager = browser?.jbCefCookieManager?.cefCookieManager ?: return
        val pref = if (JBColor.isBright()) "f6=0" else "f6=400"
        val now = Date()
        val expires = Date(System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000)
        val cookie = CefCookie("PREF", pref, ".youtube.com", "/", false, false, now, now, true, expires)
        runCatching { manager.setCookie("https://www.youtube.com", cookie) }
    }

    private fun unsupportedLabel(): JComponent =
        JBLabel(
            "<html><center>The embedded browser (JCEF) is not available in this runtime,<br>" +
                "so Subway Coders can't render the player.</center></html>",
        ).apply {
            horizontalAlignment = SwingConstants.CENTER
            verticalAlignment = SwingConstants.CENTER
        }

    override fun dispose() {
        disposed = true
        browser?.let { Disposer.dispose(it) }
    }

    private companion object {
        const val ADVANCE_TICK_MS = 5_000
        const val YOUTUBE_SHORTS_URL = "https://www.youtube.com/shorts"
    }
}