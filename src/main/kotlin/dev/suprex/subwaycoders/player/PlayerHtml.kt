package dev.suprex.subwaycoders.player

import com.intellij.openapi.util.text.StringUtil
import dev.suprex.subwaycoders.youtube.buildEmbedUrl

internal object PlayerHtml {

    // Short clips play from the start; the last tenth is left out so a clip doesn't end right away.
    private const val RANDOM_START = "function randomStart(d){ return isFinite(d) && d > 60 ? Math.random() * d * 0.9 : 0; }"

    // PlayerController defines onClipFailed once the page has loaded, which can be after the error.
    private const val REPORT_FAILURE = """function clipFailed(clip){
            window.failedClip = clip;
            if (window.onClipFailed) window.onClipFailed(clip);
        }"""

    // 3 and 4: the file can't be decoded, or is missing, not a video, or unreachable.
    private fun videoScript(randomStart: Boolean) = """<script>$RANDOM_START $REPORT_FAILURE
        var v = document.querySelector('video');
        v.addEventListener('error', function(){
            if (v.error && v.error.code >= 3) clipFailed(v.getAttribute('src')); });
        if ($randomStart) v.addEventListener('loadedmetadata', function(){
            v.currentTime = randomStart(v.duration); }, {once: true});</script>"""

    // The duration is only known once the player is ready, so the embed is then loaded again with a start time.
    // 2, 100, 101 and 150: the video doesn't exist, is private or may not be embedded.
    private fun embedScript(videoId: String, randomStart: Boolean) = """<script>$RANDOM_START $REPORT_FAILURE
        var done = !$randomStart;
        function restart(e){
            var p = e.target, d = p.getDuration();
            if (done || !d) return;
            done = true;
            if (p.getVideoData && p.getVideoData().isLive) return;
            var start = Math.floor(randomStart(d));
            if (start) document.getElementById('player').src += '&start=' + start;
        }
        // A pause is lost while the embed is still loading, so playback that starts anyway is stopped here.
        function stateChanged(e){
            if (window.scPaused && e.data === YT.PlayerState.PLAYING) e.target.pauseVideo();
            restart(e);
        }
        function onYouTubeIframeAPIReady(){
            new YT.Player('player', {events: {onReady: restart, onStateChange: stateChanged, onError: function(e){
                if ([2, 100, 101, 150].indexOf(e.data) >= 0) clipFailed('$videoId');
            }}});
        }</script><script src="https://www.youtube.com/iframe_api"></script>"""

    fun videoPage(src: String, randomStart: Boolean): String =
        """
            <!DOCTYPE html><html><head><meta charset="utf-8">
            <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}
            video{position:fixed;inset:0;width:100%;height:100%;object-fit:cover}</style></head>
            <body><video src="${escapeAttr(src)}" autoplay loop muted controls playsinline></video>${videoScript(randomStart)}</body></html>
        """.trimIndent()

    fun emptyPage(): String =
        messagePage("No clips in this category", "Add a link to the list to get started.", editConfig = true)

    fun nothingPlayablePage(): String =
        messagePage("No clip can be played", "The videos may be gone or not embeddable, or you are offline. Next Clip tries again.", editConfig = true)

    fun customUrlFailedPage(): String =
        messagePage("This video can't be played here", "Open in Browser above may still work.", editConfig = false)

    /** Shown instead of a video. PlayerController defines window.editConfig once the page has loaded. */
    private fun messagePage(title: String, text: String, editConfig: Boolean): String {
        val button = if (editConfig) """<button onclick="window.editConfig && window.editConfig()">Edit Config…</button>""" else ""
        return """
            <!DOCTYPE html><html><head><meta charset="utf-8">
            <style>html,body{margin:0;height:100%;background:#000;color:#9da0a8;
            font:13px/1.5 system-ui,sans-serif;display:flex;align-items:center;justify-content:center;text-align:center}
            div{padding:16px} h1{margin:0 0 4px;font-size:15px;font-weight:600;color:#dfe1e5} p{margin:0}
            button{margin-top:16px;padding:6px 14px;border:1px solid #5a5d63;border-radius:4px;background:none;color:#dfe1e5;font:inherit;cursor:pointer}
            button:hover{background:#2b2d30} button:focus-visible{outline:2px solid #3574f0}</style></head>
            <body><div><h1>$title</h1><p>$text</p>$button</div><script>var messagePage = true;</script></body></html>
        """.trimIndent()
    }

    private fun escapeAttr(s: String): String =
        s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    fun embedPage(videoId: String, muted: Boolean, origin: String, randomStart: Boolean): String =
        """
        <!DOCTYPE html><html><head><meta charset="utf-8">
        <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}
        iframe{position:fixed;inset:0;width:100%;height:100%;border:0}</style></head>
        <body><iframe id="player" src="${buildEmbedUrl(videoId, muted, origin)}"
        referrerpolicy="strict-origin-when-cross-origin"
        allow="autoplay; fullscreen; encrypted-media" allowfullscreen></iframe>${embedScript(videoId, randomStart)}</body></html>
        """.trimIndent()

    private const val REMOVE_BANNER = "var old = document.getElementById('sc-banner'); if (old) old.remove();"

    fun fadeScript(visible: Boolean, durationMs: Int): String {
        val opacity = if (visible) "1" else "0"
        val clear = if (visible) REMOVE_BANNER else ""
        return """
            (function(){ $clear var s = document.documentElement.style;
                s.transition = 'opacity ${durationMs}ms ease'; s.opacity = '$opacity'; })();
        """.trimIndent()
    }

    fun bannerScript(text: String): String =
        """
            (function(){ $REMOVE_BANNER
                var b = document.createElement('div'); b.id = 'sc-banner';
                b.textContent = "${StringUtil.escapeStringCharacters(text)}";
                b.style.cssText = 'position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:2147483647;' +
                    'padding:12px 22px;border-radius:999px;background:rgba(0,0,0,.78);color:#fff;' +
                    'font:600 16px system-ui,sans-serif;box-shadow:0 4px 24px rgba(0,0,0,.5);pointer-events:none';
                document.documentElement.appendChild(b); })();
        """.trimIndent()

    fun pauseScript(pause: Boolean): String {
        val method = if (pause) "pause" else "play"
        val command = if (pause) "pauseVideo" else "playVideo"
        return """
            window.scPaused = $pause;
            document.querySelectorAll('video').forEach(function(v){ try{ v.$method(); }catch(e){} });
            document.querySelectorAll('iframe').forEach(function(fr){
                try{ fr.contentWindow.postMessage(
                    JSON.stringify({event:'command',func:'$command',args:''}), '*'); }catch(e){}
            });
        """.trimIndent()
    }
}