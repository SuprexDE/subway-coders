package dev.suprex.subwaycoders.youtube

fun buildEmbedUrl(videoId: String, muted: Boolean, origin: String): String {
    val mute = if (muted) 1 else 0
    return "https://www.youtube-nocookie.com/embed/$videoId" +
        "?autoplay=1&mute=$mute&loop=1&playlist=$videoId" +
        "&controls=1&modestbranding=1&rel=0&playsinline=1&fs=1" +
        "&enablejsapi=1&origin=$origin"
}

fun buildWatchUrl(videoId: String): String =
    "https://www.youtube.com/watch?v=$videoId"

private val VIDEO_URL = Regex(
    "(?<![\\w.-])(?:[\\w-]+\\.)*" +
        "(?:youtu\\.be/|youtube(?:-nocookie)?\\.com/(?:(?:embed|shorts|live|v)/|[^\\s?#]*\\?(?:[^\\s#]*&)?v=))" +
        "([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])",
    RegexOption.IGNORE_CASE,
)

fun extractVideoId(raw: String?): String? {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return null
    VIDEO_URL.find(s)?.let { return it.groupValues[1] }
    return if (Regex("^[A-Za-z0-9_-]{11}$").matches(s)) s else null
}

/** The same for every link to the same video. */
fun clipKey(clip: String): String = extractVideoId(clip) ?: clip
