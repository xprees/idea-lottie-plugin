package cz.xprees.lottie.themes

import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.json.MiniJson
import cz.xprees.lottie.json.arr
import cz.xprees.lottie.json.obj
import cz.xprees.lottie.json.str
import cz.xprees.lottie.palette.LottieColor

/**
 * The themes of a dotLottie 2.0 archive (`t/<id>.json`, listed in the manifest) and the edits of them. A theme is a list of rules,
 * each setting one slot of the animations (`id`) to a value of its `type` (`Color`, `Scalar`, `Position`, `Vector`, `Text`,
 * `Image`, `Gradient`), optionally only in some `animations`. Every edit returns the archive entries to replace (null: remove).
 */
object DotLottieThemes {

    data class Rule(
        val index: Int,
        val slot: String,
        val type: String,
        val value: Any?,
        val animations: List<String>,
        val animated: Boolean,
        /** The distinct colors of a keyframed `Color` rule, in keyframe order. */
        val keyframeColors: List<LottieColor> = emptyList(),
    ) {
        /** The color of a `Color` rule: its value, or for keyframes the first one. */
        val color: LottieColor? get() = if (type != "Color") null else if (animated) keyframeColors.firstOrNull() else toColor(value)

        /** The value as one short line. */
        val summary: String
            get() = when {
                animated && keyframeColors.isNotEmpty() -> keyframeColors.joinToString(" → ") { it.hex } + " (animated)"
                animated -> "animated"
                color != null -> color!!.hex
                type == "Text" -> "\"${value.toString().take(40)}\""
                value is List<*> -> value.joinToString(", ", "[", "]") { (it as? Number)?.let(::number) ?: it.toString() }
                value is Number -> number(value)
                value is Map<*, *> -> value["src"]?.toString() ?: value["id"]?.toString() ?: "{…}"
                else -> value?.toString() ?: ""
            }
    }

    data class Theme(val id: String, val name: String?, val rules: List<Rule>, val animations: List<String>, val listed: Boolean) {
        val label: String get() = name?.takeIf { it.isNotBlank() } ?: id
    }

    /** The themes of [archive]: those in the manifest, then `t/` files the manifest doesn't list. */
    fun list(archive: DotLottieArchive): List<Theme> {
        val listed = archive.manifest.themes.map { it.id }
        val files = archive.entries.map { it.path }.filter { it.startsWith("t/") && it.endsWith(".json") }.map { it.removePrefix("t/").removeSuffix(".json") }
        return (listed + files.filter { it !in listed }).distinct().map { id ->
            val doc = archive.themeText(id)?.let(MiniJson::parseOrNull).obj()
            Theme(
                id = id,
                name = archive.manifest.themes.firstOrNull { it.id == id }?.name,
                rules = doc?.get("rules").arr().orEmpty().mapIndexedNotNull { i, r -> r.obj()?.let { rule(i, it) } },
                animations = archive.manifest.animations.filter { id in it.themes || it.initialTheme == id }.map { it.id },
                listed = id in listed,
            )
        }
    }

    private fun rule(index: Int, r: Map<String, Any?>): Rule {
        val keyframes = r["keyframes"].arr()
        val colors = if (r["type"] == "Color") keyframes.orEmpty().mapNotNull { toColor(it.obj()?.get("value")) }.distinctBy { it.hex } else emptyList()
        return Rule(index, r["id"].str().orEmpty(), r["type"].str().orEmpty(), r["value"], r["animations"].arr().orEmpty().mapNotNull { it.str() }, keyframes != null, colors)
    }

    private fun toColor(value: Any?): LottieColor? = (value as? List<*>)?.mapNotNull { (it as? Number)?.toDouble() }?.let(LottieColor::fromComponents)

    /**
     * Color rule [index] of theme [id]: [from] becomes [to]. A static rule takes [to]; a keyframed one keeps its animation and only
     * the keyframes of color [from] change.
     */
    @Suppress("UNCHECKED_CAST")
    fun setRuleColor(archive: DotLottieArchive, id: String, index: Int, from: LottieColor?, to: LottieColor): Map<String, ByteArray?> = editRules(archive, id) { rules ->
        val rule = rules.getOrNull(index) as? MutableMap<String, Any?> ?: return@editRules
        val keyframes = rule["keyframes"] as? List<Any?>
        if (keyframes == null || from == null) {
            rule.remove("keyframes")
            rule["value"] = colorValue(to)
            return@editRules
        }
        for (k in keyframes) {
            val keyframe = k as? MutableMap<String, Any?> ?: continue
            if (toColor(keyframe["value"])?.hex == from.hex) keyframe["value"] = colorValue(to)
        }
    }

    /**
     * A valid new theme id from [name]: letters, digits, `_` and `-`, not taken (ignoring case: `t/Dark.json` and `t/dark.json`
     * would collide when the archive is extracted on macOS or Windows).
     */
    fun idFor(archive: DotLottieArchive, name: String): String {
        val base = name.trim().replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "theme" }
        val taken = list(archive).map { it.id.lowercase() }.toSet()
        var id = base
        var n = 2
        while (id.lowercase() in taken) id = "$base-${n++}"
        return id
    }

    /** A new theme [id] named [name]: empty, or with the rules of theme [copyOf]. */
    fun create(archive: DotLottieArchive, id: String, name: String?, copyOf: String? = null): Map<String, ByteArray?> {
        require(list(archive).none { it.id.equals(id, ignoreCase = true) }) { "Theme '$id' exists" }
        val doc = copyOf?.let(archive::themeText)?.let(MiniJson::parseOrNull).obj() ?: linkedMapOf<String, Any?>("rules" to emptyList<Any?>())
        val manifest = manifest(archive)
        themesOf(manifest) += linkedMapOf<String, Any?>("id" to id).apply { if (!name.isNullOrBlank() && name != id) put("name", name) }
        return mapOf("t/$id.json" to json(doc), "manifest.json" to json(manifest))
    }

    /** Theme [from] as [to] (its file, the manifest, the animations that list it and `SetTheme` actions of state machines), named [name]. */
    fun rename(archive: DotLottieArchive, from: String, to: String, name: String?): Map<String, ByteArray?> {
        val text = archive.themeText(from) ?: throw IllegalArgumentException("No theme '$from'")
        if (to != from) require(list(archive).none { it.id != from && it.id.equals(to, ignoreCase = true) }) { "Theme '$to' exists" }
        val manifest = manifest(archive)
        val themes = themesOf(manifest)
        val entry = themes.firstOrNull { it.obj()?.get("id") == from } as? MutableMap<String, Any?>
        if (entry != null) {
            entry["id"] = to
            if (name.isNullOrBlank() || name == to) entry.remove("name") else entry["name"] = name
        } else {
            themes += linkedMapOf<String, Any?>("id" to to).apply { if (!name.isNullOrBlank() && name != to) put("name", name) }
        }
        replaceInAnimations(manifest, from, to)
        val changes = LinkedHashMap<String, ByteArray?>()
        if (to != from) {
            changes["t/$from.json"] = null
            changes["t/$to.json"] = text.toByteArray(Charsets.UTF_8)
            changes += stateMachines(archive) { machine -> renameSetTheme(machine, from, to) }
        }
        changes["manifest.json"] = json(manifest)
        return changes
    }

    /** Removes theme [id]: its file, its manifest entry and the animations' references (state machines that set it are left as they are). */
    fun delete(archive: DotLottieArchive, id: String): Map<String, ByteArray?> {
        val manifest = manifest(archive)
        themesOf(manifest).removeIf { it.obj()?.get("id") == id }
        if (themesOf(manifest).isEmpty()) manifest.remove("themes")
        replaceInAnimations(manifest, id, null)
        return mapOf("t/$id.json" to null, "manifest.json" to json(manifest))
    }

    /** Rule [index] of theme [id] set to the static [value]. */
    fun setRuleValue(archive: DotLottieArchive, id: String, index: Int, value: Any?): Map<String, ByteArray?> = editRules(archive, id) { rules ->
        val rule = rules.getOrNull(index) as? MutableMap<String, Any?> ?: return@editRules
        rule.remove("keyframes")
        rule["value"] = value
    }

    fun removeRule(archive: DotLottieArchive, id: String, index: Int): Map<String, ByteArray?> = editRules(archive, id) { rules ->
        if (index in rules.indices) rules.removeAt(index)
    }

    /** A color as a theme rule value: `[r, g, b, a]` in 0..1 with 3 decimals. */
    fun colorValue(c: LottieColor): List<Any> = listOf(c.r, c.g, c.b, c.a).map { v -> Math.round(v * 1000) / 1000.0 }.map { if (it == Math.rint(it)) it.toLong() else it }

    @Suppress("UNCHECKED_CAST")
    private fun editRules(archive: DotLottieArchive, id: String, change: (MutableList<Any?>) -> Unit): Map<String, ByteArray?> {
        val doc = archive.themeText(id)?.let(MiniJson::parse) as? MutableMap<String, Any?> ?: throw IllegalArgumentException("No theme '$id'")
        val rules = doc["rules"] as? MutableList<Any?> ?: ArrayList<Any?>().also { doc["rules"] = it }
        change(rules)
        return mapOf("t/$id.json" to json(doc))
    }

    @Suppress("UNCHECKED_CAST")
    private fun manifest(archive: DotLottieArchive): MutableMap<String, Any?> =
        archive.bytes("manifest.json")?.toString(Charsets.UTF_8)?.let(MiniJson::parse) as? MutableMap<String, Any?> ?: linkedMapOf("version" to "2")

    @Suppress("UNCHECKED_CAST")
    private fun themesOf(manifest: MutableMap<String, Any?>): MutableList<Any?> =
        manifest["themes"] as? MutableList<Any?> ?: ArrayList<Any?>().also { manifest["themes"] = it }

    /** Replaces (or with null removes) [from] in the animations' `initialTheme` and `themes`. */
    @Suppress("UNCHECKED_CAST")
    private fun replaceInAnimations(manifest: MutableMap<String, Any?>, from: String, to: String?) {
        manifest["animations"].arr()?.forEach { a ->
            val animation = a as? MutableMap<String, Any?> ?: return@forEach
            if (animation["initialTheme"] == from) if (to == null) animation.remove("initialTheme") else animation["initialTheme"] = to
            val list = animation["themes"] as? MutableList<Any?> ?: return@forEach
            val i = list.indexOf(from)
            if (i >= 0) if (to == null) list.removeAt(i) else list[i] = to
        }
    }

    private fun stateMachines(archive: DotLottieArchive, change: (Any?) -> Boolean): Map<String, ByteArray?> =
        archive.entries.map { it.path }.filter { it.startsWith("s/") && it.endsWith(".json") }.mapNotNull { path ->
            val root = archive.bytes(path)?.toString(Charsets.UTF_8)?.let(MiniJson::parseOrNull) ?: return@mapNotNull null
            if (change(root)) path to (MiniJson.write(root, pretty = true) + "\n").toByteArray(Charsets.UTF_8) else null
        }.toMap()

    /** Points `SetTheme` actions at [to]; true when one changed. */
    @Suppress("UNCHECKED_CAST")
    private fun renameSetTheme(node: Any?, from: String, to: String): Boolean = when (node) {
        is MutableMap<*, *> -> {
            val m = node as MutableMap<String, Any?>
            var changed = false
            if (m["type"] == "SetTheme" && m["value"] == from) { m["value"] = to; changed = true }
            m.values.fold(changed) { acc, v -> renameSetTheme(v, from, to) || acc }
        }
        is List<*> -> node.fold(false) { acc, v -> renameSetTheme(v, from, to) || acc }
        else -> false
    }

    private fun json(value: Any?): ByteArray = MiniJson.write(value, pretty = true).toByteArray(Charsets.UTF_8)

    private fun number(n: Number): String = n.toDouble().let { if (it == Math.rint(it)) it.toLong().toString() else "%.3f".format(java.util.Locale.ROOT, it).trimEnd('0').trimEnd('.') }

}
