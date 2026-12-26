package cz.xprees.lottie.diff

import com.intellij.diff.contents.DiffContent
import com.intellij.diff.contents.DocumentContent
import com.intellij.diff.contents.EmptyContent
import com.intellij.diff.contents.FileContent
import com.intellij.json.JsonFileType
import cz.xprees.lottie.detect.LottieSniffer
import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.lang.LottieFiles
import cz.xprees.lottie.settings.LottieSettings

/**
 * One side of a Lottie diff: the animation's bytes, whether it is Lottie JSON (else a `.lottie` archive), and for an archive the ids
 * of its animations and the one it starts with.
 */
internal class LottieDiffSide(val bytes: ByteArray, val json: Boolean, val animationIds: List<String>, val defaultAnimation: String?) {

    enum class Kind { DOTLOTTIE, JSON }

    companion object {

        /**
         * What [content] is: a `.lottie` archive (by file type or name), Lottie JSON (a `.lottie.json` name, or JSON whose text looks like
         * Lottie when sniffing is on, see [LottieFiles]), or null for anything else. A file in VCS history comes as a document, so its
         * own text is sniffed rather than the file on disk.
         */
        fun kind(content: DiffContent): Kind? = when (content) {
            is EmptyContent -> null
            is FileContent -> when {
                DotLottieDiffTool.dotLottie(content) != null -> Kind.DOTLOTTIE
                LottieFiles.isLottieJson(content.file) -> Kind.JSON
                else -> null
            }
            is DocumentContent -> documentKind(content)
            else -> null
        }

        private fun documentKind(content: DocumentContent): Kind? {
            val file = content.highlightFile
            if (file?.name?.endsWith(LottieFiles.JSON_SUFFIX, ignoreCase = true) == true) return Kind.JSON
            val json = content.contentType == JsonFileType.INSTANCE || file?.extension.equals("json", ignoreCase = true)
            if (!json || !LottieSettings.getInstance().state.sniffJson) return null
            val text = content.document.immutableCharSequence
            val head = text.subSequence(0, minOf(text.length, LottieSniffer.WINDOW)).toString().toByteArray(Charsets.UTF_8)
            return if (LottieSniffer.looksLikeLottie(head)) Kind.JSON else null
        }

        /** The side behind [content], or null when it isn't a Lottie animation or can't be read. */
        fun read(content: DiffContent): LottieDiffSide? {
            val kind = kind(content) ?: return null
            val bytes = try {
                when (content) {
                    is DocumentContent -> content.document.immutableCharSequence.toString().toByteArray(Charsets.UTF_8)
                    is FileContent -> content.file.contentsToByteArray()
                    else -> return null
                }
            } catch (_: Exception) {
                return null
            }
            return of(bytes, kind == Kind.JSON)
        }

        fun of(bytes: ByteArray, json: Boolean): LottieDiffSide {
            if (json) return LottieDiffSide(bytes, true, emptyList(), null)
            val archive = runCatching { DotLottieArchive.read(bytes) }.getOrNull()
            return LottieDiffSide(bytes, false, archive?.manifest?.animations?.map { it.id }.orEmpty(), archive?.defaultAnimationId)
        }

        /** Whether a diff of [contents] is one the Lottie preview can show: two sides, at least one Lottie and none anything else. */
        fun accepts(contents: List<DiffContent>): Boolean =
            contents.size == 2 && contents.any { kind(it) != null } && contents.all { it is EmptyContent || kind(it) != null }
    }
}
