package cz.xprees.lottie.diff

import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffContext
import com.intellij.diff.DiffManager
import com.intellij.diff.FrameDiffTool
import com.intellij.diff.contents.DiffContent
import com.intellij.diff.contents.EmptyContent
import com.intellij.diff.contents.FileContent
import com.intellij.diff.requests.ContentDiffRequest
import com.intellij.diff.requests.DiffRequest
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.json.JsonFileType
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import cz.xprees.lottie.LottieBundle
import cz.xprees.lottie.lang.LottieFiles
import java.awt.BorderLayout
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * Shows the difference between two `.lottie` files as text instead of "binary files differ": in VCS diffs (Git, local history),
 * *Compare Files* and every other diff of dotLottie archives. Both sides become [DotLottieText] (manifest, animations, state
 * machines and themes pretty-printed, images as size and hash) in the IDE's own text diff, under a summary of the entries added,
 * removed and changed. The binary viewer stays available in the diff's viewer list.
 */
class DotLottieDiffTool : FrameDiffTool {

    override fun getName(): String = LottieBundle.message("diff.tool.name")

    override fun canShow(context: DiffContext, request: DiffRequest): Boolean {
        val contents = (request as? ContentDiffRequest)?.contents ?: return false
        if (contents.size != 2) return false
        return contents.any { dotLottie(it) != null } && contents.all { it is EmptyContent || dotLottie(it) != null }
    }

    override fun createComponent(context: DiffContext, request: DiffRequest): FrameDiffTool.DiffViewer {
        val contentRequest = request as ContentDiffRequest
        val (left, right) = contentRequest.contents.map { content -> dotLottie(content)?.let { runCatching { it.contentsToByteArray() }.getOrNull() } }
        return Viewer(context, contentRequest, left, right)
    }

    private class Viewer(context: DiffContext, private val request: ContentDiffRequest, private val left: ByteArray?, private val right: ByteArray?) :
        FrameDiffTool.DiffViewer {
        private val panel = DiffManager.getInstance().createRequestPanel(context.project, this, null)
        private val root = JPanel(BorderLayout())

        init {
            val factory = DiffContentFactory.getInstance()
            val titles = request.contentTitles
            val inner = SimpleDiffRequest(
                request.title,
                factory.create(context.project, DotLottieText.render(left), JsonFileType.INSTANCE),
                factory.create(context.project, DotLottieText.render(right), JsonFileType.INSTANCE),
                titles.getOrNull(0),
                titles.getOrNull(1),
            )
            panel.setRequest(inner)
            root.add(summaryLabel(DotLottieText.summary(left, right)), BorderLayout.NORTH)
            root.add(panel.component, BorderLayout.CENTER)
        }

        private fun summaryLabel(summary: DotLottieText.Summary): JComponent {
            val parts = buildList {
                if (summary.changed.isNotEmpty()) add(LottieBundle.message("diff.summary.changed", summary.changed.joinToString(", ")))
                if (summary.added.isNotEmpty()) add(LottieBundle.message("diff.summary.added", summary.added.joinToString(", ")))
                if (summary.removed.isNotEmpty()) add(LottieBundle.message("diff.summary.removed", summary.removed.joinToString(", ")))
            }
            val text = if (parts.isEmpty()) LottieBundle.message("diff.summary.same") else parts.joinToString(" · ")
            return JBLabel(text).apply {
                border = JBUI.Borders.empty(6, 10)
                componentStyle = com.intellij.util.ui.UIUtil.ComponentStyle.SMALL
            }
        }

        override fun getComponent(): JComponent = root
        override fun getPreferredFocusedComponent(): JComponent? = panel.preferredFocusedComponent
        override fun init(): FrameDiffTool.ToolbarComponents = FrameDiffTool.ToolbarComponents()
        override fun dispose() {
            Disposer.dispose(panel)
        }
    }

    companion object {
        /** The `.lottie` file behind [content], or null when it isn't one. */
        fun dotLottie(content: DiffContent): VirtualFile? {
            val file = (content as? FileContent)?.file ?: return null
            return file.takeIf { LottieFiles.isDotLottie(it) || it.name.endsWith(".lottie", ignoreCase = true) }
        }
    }
}
