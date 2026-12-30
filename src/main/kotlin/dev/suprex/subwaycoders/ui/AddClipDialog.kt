package dev.suprex.subwaycoders.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import dev.suprex.subwaycoders.youtube.extractVideoId
import javax.swing.JComponent
import javax.swing.event.DocumentEvent
import javax.swing.text.JTextComponent

class AddClipDialog(
    project: Project,
    categories: List<String>,
    category: String,
    url: String,
) : DialogWrapper(project) {

    private val urlField = JBTextField(url, 40)
    private val categoryBox = ComboBox(categories.toTypedArray()).apply {
        isEditable = true
        selectedItem = category
    }

    val url: String get() = urlField.text.trim()
    val category: String get() = categoryBox.editor.item?.toString().orEmpty().trim()

    init {
        title = "Add Clip"
        setOKButtonText("Add")
        init()
        // Without this, "Add" stays disabled after an invalid link has been corrected.
        val revalidate = object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) = initValidation()
        }
        urlField.document.addDocumentListener(revalidate)
        (categoryBox.editor.editorComponent as? JTextComponent)?.document?.addDocumentListener(revalidate)
    }

    override fun createCenterPanel(): JComponent = panel {
        row("Video URL:") { cell(urlField).align(AlignX.FILL).comment("YouTube link or direct video URL") }
        row("Category:") { cell(categoryBox).align(AlignX.FILL).comment("Type a new name to create a category") }
    }

    override fun getPreferredFocusedComponent(): JComponent = urlField

    override fun doValidate(): ValidationInfo? = when {
        url.isEmpty() -> ValidationInfo("Enter a video URL", urlField)
        extractVideoId(url) == null && !isDirectUrl(url) -> ValidationInfo("This is not a link to a video", urlField)
        category.isEmpty() -> ValidationInfo("Enter a category", categoryBox)
        else -> null
    }

    // A YouTube link without a video id is a channel or playlist, which the player can't show.
    private fun isDirectUrl(url: String) =
        Regex("https?://\\S+").matches(url) && !Regex("https?://([\\w-]+\\.)*(youtube\\.com|youtu\\.be)(/.*)?").matches(url)
}
