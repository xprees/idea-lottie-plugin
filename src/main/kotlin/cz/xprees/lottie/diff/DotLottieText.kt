package cz.xprees.lottie.diff

import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.json.MiniJson
import java.security.MessageDigest

/**
 * A `.lottie` archive as text that diffs well: the manifest, then every animation, state machine and theme pretty-printed (one
 * section per entry, headed by a `//` line with its path and kind), and one line per binary entry (image, font, audio) with its
 * size and a short hash, so a changed image shows up as one changed line.
 */
object DotLottieText {

    /** One entry of an archive as [render] lists it: its path, kind and a fingerprint of its content. */
    data class Entry(val path: String, val kind: String, val hash: String)

    /** What changed between two archives, by entry path. */
    data class Summary(val added: List<String>, val removed: List<String>, val changed: List<String>) {
        val isEmpty: Boolean get() = added.isEmpty() && removed.isEmpty() && changed.isEmpty()
    }

    /** The text of [bytes] (null: no file on this side, e.g. a new or deleted file). */
    fun render(bytes: ByteArray?): String {
        if (bytes == null) return ""
        val archive = try {
            DotLottieArchive.read(bytes)
        } catch (e: Exception) {
            return "// Not a readable dotLottie archive (${e.message ?: e.javaClass.simpleName}), ${bytes.size} bytes, sha256 ${hash(bytes)}\n"
        }
        return buildString {
            for (path in ordered(archive)) {
                val data = archive.bytes(path) ?: continue
                val kind = kind(path)
                if (path.endsWith(".json", ignoreCase = true)) {
                    append("// ").append(path).append(" · ").append(kind)
                    if (path == "manifest.json") append(" · dotLottie ").append(archive.specVersion)
                    append('\n')
                    val text = data.toString(Charsets.UTF_8)
                    append(MiniJson.parseOrNull(text)?.let { MiniJson.write(it, pretty = true) } ?: text.trimEnd())
                    append("\n\n")
                } else {
                    append("// ").append(path).append(" · ").append(kind).append(" · ").append(size(data.size.toLong()))
                        .append(" · sha256 ").append(hash(data)).append("\n\n")
                }
            }
        }
    }

    /** The entries of [bytes] with a hash of each, for [summary]; empty when there is no archive. */
    fun entries(bytes: ByteArray?): List<Entry> {
        val archive = bytes?.let { runCatching { DotLottieArchive.read(it) }.getOrNull() } ?: return emptyList()
        return ordered(archive).mapNotNull { path -> archive.bytes(path)?.let { Entry(path, kind(path), hash(normalized(path, it))) } }
    }

    /** The entries added, removed and changed from [before] to [after]; JSON entries count as changed only when their content does. */
    fun summary(before: ByteArray?, after: ByteArray?): Summary {
        val old = entries(before).associateBy { it.path }
        val new = entries(after).associateBy { it.path }
        return Summary(
            added = new.keys.filter { it !in old },
            removed = old.keys.filter { it !in new },
            changed = new.keys.filter { it in old && old.getValue(it).hash != new.getValue(it).hash },
        )
    }

    /** The manifest first, then animations, state machines, themes and the rest, each group by path. */
    private fun ordered(archive: DotLottieArchive): List<String> {
        val rank = mapOf("Manifest" to 0, "Animation" to 1, "State machine" to 2, "Theme" to 3)
        return archive.entries.map { it.path }.sortedWith(compareBy<String> { rank[kind(it)] ?: 4 }.thenBy { it })
    }

    private fun kind(path: String) = cz.xprees.lottie.dotlottie.DotLottieEntry(path, 0).kind

    /** JSON compared by content, not formatting. */
    private fun normalized(path: String, data: ByteArray): ByteArray =
        if (path.endsWith(".json", ignoreCase = true)) MiniJson.parseOrNull(data.toString(Charsets.UTF_8))?.let { MiniJson.write(it).toByteArray() } ?: data else data

    private fun hash(data: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(data).take(6).joinToString("") { "%02x".format(it) }

    private fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f kB".format(java.util.Locale.ROOT, bytes / 1024.0)
        else -> "%.1f MB".format(java.util.Locale.ROOT, bytes / 1024.0 / 1024.0)
    }
}
