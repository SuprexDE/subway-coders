package dev.suprex.subwaycoders.config

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.core.util.DefaultIndenter
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter
import com.fasterxml.jackson.core.util.Separators
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.intellij.notification.Notification
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.util.messages.Topic
import dev.suprex.subwaycoders.youtube.clipKey
import java.nio.file.Files
import java.nio.file.Path

data class ClipCategory(
    val name: String = "",
    val clips: List<String> = emptyList(),
)

data class VideoConfig(
    val categories: List<ClipCategory> = emptyList(),
)

fun interface VideoConfigListener {
    fun configChanged()

    companion object {
        @Topic.AppLevel
        val TOPIC = Topic(VideoConfigListener::class.java)
    }
}

@Service(Service.Level.APP)
class VideoConfigService : Disposable {

    private val mapper = ObjectMapper()
    private val log = logger<VideoConfigService>()

    @Volatile
    var config: VideoConfig = VideoConfig()
        private set

    /** Why the user's config could not be loaded, or null if it is fine. [config] is then the last valid one. */
    @Volatile
    var error: String? = null
        private set

    private var errorNotification: Notification? = null

    init {
        reload()
        val app = ApplicationManager.getApplication()
        app.messageBus.connect(this).subscribe(
            VirtualFileManager.VFS_CHANGES,
            object : BulkFileListener {
                override fun after(events: List<VFileEvent>) {
                    if (events.none { isConfigFile(it.path) }) return
                    app.executeOnPooledThread {
                        reload()
                        app.invokeLater { app.messageBus.syncPublisher(VideoConfigListener.TOPIC).configChanged() }
                    }
                }
            },
        )
    }

    override fun dispose() = Unit

    @Synchronized
    fun reload() {
        val previousError = error
        runCatching { parse(readConfigJson()) }
            .onSuccess {
                config = it
                error = null
            }
            .onFailure {
                log.info("Invalid Subway Coders config at $configFile", it)
                if (config.categories.isEmpty()) config = bundledConfig()
                error = describe(it)
            }
        if (error != previousError) updateErrorNotification()
    }

    fun describe(t: Throwable): String {
        val location = (t as? JsonProcessingException)?.location ?: return t.message ?: t.javaClass.simpleName
        return "Line ${location.lineNr}, column ${location.columnNr}: ${t.originalMessage}"
    }

    private fun updateErrorNotification() {
        errorNotification?.expire()
        errorNotification = error?.let {
            NotificationGroupManager.getInstance()
                .getNotificationGroup("Subway Coders")
                .createNotification(
                    "categories.json is invalid",
                    "${StringUtil.escapeXmlEntities(it)}<br>Your last valid categories stay active until it is fixed.",
                    NotificationType.WARNING,
                )
                .also { notification -> notification.notify(null) }
        }
    }

    fun ensureUserFile() {
        if (Files.exists(configFile)) return
        runCatching {
            Files.createDirectories(configFile.parent)
            bundledJson()?.let { Files.writeString(configFile, it) }
        }.onFailure { log.warn("Could not write default Subway Coders config", it) }
    }

    /** The user's config file, created from the default one if needed. */
    fun userFile(): VirtualFile? {
        ensureUserFile()
        return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(configFile)
    }

    /**
     * Adds [clip] to [category] in the user's config, creating the category if needed.
     * Goes through the document, so unsaved edits in an open editor are kept. Throws if the config is invalid.
     * Returns the clip as it is in the config, which can be another link to the same video if it was already there.
     */
    fun addClip(project: Project, category: String, clip: String): String {
        val file = checkNotNull(userFile()) { "$configFile not found." }
        // Pick up changes made outside the IDE, which would otherwise conflict with this edit.
        file.refresh(false, false)
        val documents = FileDocumentManager.getInstance()
        val document = checkNotNull(documents.getDocument(file)) { "$configFile can't be edited." }
        val existing = parse(document.text).categories.firstOrNull { it.name == category }?.clips?.firstOrNull { clipKey(it) == clipKey(clip) }
        WriteCommandAction.writeCommandAction(project).withName("Add Clip").run<RuntimeException> {
            if (existing == null) document.setText(withClip(document.text, category, clip))
            documents.saveDocument(document)
        }
        reload()
        return existing ?: clip
    }

    private fun withClip(json: String, category: String, clip: String): String {
        val root = mapper.readTree(json) as ObjectNode
        val categories = root.get("categories") as ArrayNode
        val target = categories.firstOrNull { it.path("name").asText() == category } as? ObjectNode
            ?: categories.addObject().put("name", category)
        (target.get("clips") as? ArrayNode ?: target.putArray("clips")).add(clip)
        return mapper.writer(PRINTER).writeValueAsString(root) + "\n"
    }

    private fun readConfigJson(): String =
        if (Files.exists(configFile)) Files.readString(configFile) else bundledJson().orEmpty()

    private fun parse(json: String): VideoConfig =
        toConfig(mapper.readTree(json)).also { require(it.categories.isNotEmpty()) { "No categories found." } }

    private fun bundledConfig(): VideoConfig =
        runCatching { parse(bundledJson().orEmpty()) }.getOrDefault(VideoConfig())

    private fun toConfig(root: JsonNode) = VideoConfig(
        categories = root.path("categories").map { category ->
            ClipCategory(
                name = category.path("name").asText(""),
                clips = category.path("clips").filter { it.isTextual }.map { it.asText() },
            )
        },
    )

    private fun bundledJson(): String? =
        javaClass.getResourceAsStream("/config/default-categories.json")?.use { it.readBytes().decodeToString() }

    companion object {
        private val INDENTER = DefaultIndenter("  ", "\n")
        private val PRINTER = DefaultPrettyPrinter()
            .withSeparators(Separators.createDefaultInstance().withObjectFieldValueSpacing(Separators.Spacing.AFTER))
            .apply {
                indentArraysWith(INDENTER)
                indentObjectsWith(INDENTER)
            }

        private val configFile: Path = Path.of(PathManager.getConfigPath(), "subway-coders", "categories.json")

        /** Doesn't start the service, because the IDE also asks this about files that have nothing to do with it. */
        fun isConfigFile(path: String): Boolean = FileUtil.pathsEqual(path, configFile.toString())

        val instance: VideoConfigService get() = service()
    }
}