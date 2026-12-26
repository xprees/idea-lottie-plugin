package cz.xprees.lottie.diff

import com.intellij.diff.DiffContext
import com.intellij.diff.FrameDiffTool
import com.intellij.diff.requests.ContentDiffRequest
import com.intellij.diff.requests.DiffRequest
import cz.xprees.lottie.LottieBundle
import cz.xprees.lottie.preview.JcefSupport

/**
 * Shows both versions of a Lottie animation (`.lottie` or Lottie JSON) playing in sync, in VCS diffs, Local History, *Compare
 * Files* and every other two-sided diff: side by side, as the pixels that differ, or one over the other, with a timeline that marks
 * the frames that differ ([LottieDiffViewer]). It is one of the diff's viewers, so the IDE's own viewer switcher changes between it
 * and the text diffs, and remembers the choice.
 */
class LottiePreviewDiffTool : FrameDiffTool {

    override fun getName(): String = LottieBundle.message("diff.preview.name")

    override fun canShow(context: DiffContext, request: DiffRequest): Boolean {
        val contents = (request as? ContentDiffRequest)?.contents ?: return false
        return LottieDiffSide.accepts(contents) && JcefSupport.isAvailable()
    }

    override fun createComponent(context: DiffContext, request: DiffRequest): FrameDiffTool.DiffViewer {
        val contentRequest = request as ContentDiffRequest
        val (left, right) = contentRequest.contents.map(LottieDiffSide::read)
        val titles = contentRequest.contentTitles
        return LottieDiffViewer(left, right, titles.getOrNull(0), titles.getOrNull(1))
    }
}
