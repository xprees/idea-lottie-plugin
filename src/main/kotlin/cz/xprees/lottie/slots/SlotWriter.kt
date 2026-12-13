package cz.xprees.lottie.slots

import com.intellij.json.psi.JsonFile
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Computable
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.dotlottie.DotLottieFiles
import cz.xprees.lottie.dotlottie.DotLottieWriter
import cz.xprees.lottie.editor.LottiePsi
import cz.xprees.lottie.json.MiniJson

/** Writes slot edits into a Lottie JSON document (only the values change) or an animation of a `.lottie` file, as one undoable command. */
object SlotWriter {

    fun toDocument(project: Project, document: Document, edits: List<SlotEdit>, command: String) {
        val manager = PsiDocumentManager.getInstance(project)
        val psi = ApplicationManager.getApplication().runReadAction(Computable { manager.getPsiFile(document) as? JsonFile }) ?: return
        WriteCommandAction.writeCommandAction(project, psi).withName(command).run<RuntimeException> {
            manager.commitDocument(document)
            edits.mapNotNull { edit -> LottiePsi.findByPath(psi, edit.path)?.textRange?.let { it to edit.text } }
                .sortedByDescending { it.first.startOffset }
                .forEach { (range, text) -> document.replaceString(range.startOffset, range.endOffset, text) }
            manager.commitDocument(document)
        }
    }

    fun toDotLottie(project: Project, file: VirtualFile, animationId: String, edits: List<SlotEdit>, command: String) {
        DotLottieFiles.rewrite(project, file, command) { bytes ->
            val archive = DotLottieArchive.read(bytes)
            val path = listOf("a/$animationId.json", "animations/$animationId.json").firstOrNull { archive.bytes(it) != null } ?: return@rewrite bytes
            val root = MiniJson.parse(archive.bytes(path)!!.toString(Charsets.UTF_8))
            LottieSlots.apply(root, edits)
            DotLottieWriter.replace(bytes, mapOf(path to MiniJson.write(root).toByteArray(Charsets.UTF_8)))
        }
    }
}
