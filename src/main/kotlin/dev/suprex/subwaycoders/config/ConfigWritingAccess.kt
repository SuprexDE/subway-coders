package dev.suprex.subwaycoders.config

import com.intellij.openapi.fileEditor.impl.NonProjectFileWritingAccessExtension
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.VirtualFile

/** Lets categories.json be edited without the "file does not belong to the project" prompt. */
class ConfigWritingAccess : NonProjectFileWritingAccessExtension {
    override fun isWritable(file: VirtualFile): Boolean =
        FileUtil.pathsEqual(file.path, VideoConfigService.instance.configFile.toString())
}
