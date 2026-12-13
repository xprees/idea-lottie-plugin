package cz.xprees.lottie.slots

import cz.xprees.lottie.json.MiniJson
import cz.xprees.lottie.json.arr
import cz.xprees.lottie.json.obj
import cz.xprees.lottie.json.str
import cz.xprees.lottie.model.JsonPath
import java.awt.Color
import java.util.Base64
import java.util.Locale

/** What a Lottie slot holds, read from the properties that use it and from its value. */
enum class SlotKind { COLOR, SCALAR, VECTOR, TEXT, IMAGE, OTHER }

/**
 * A slot of a Lottie animation (`slots.<id>`): its [kind], its default value [value] (a color as 0–1 numbers, a number, a vector, a
 * text or an image's file name / size), whether that value is [animated], and how many properties and assets use it.
 */
data class Slot(val id: String, val kind: SlotKind, val value: Any?, val animated: Boolean, val uses: Int) {
    val color: Color?
        get() = (value as? List<*>)?.takeIf { kind == SlotKind.COLOR }?.let(LottieSlots::toColor)

    val summary: String
        get() = when {
            animated -> "animated"
            kind == SlotKind.COLOR -> color?.let { "#%02x%02x%02x".format(it.red, it.green, it.blue) + if (it.alpha < 255) " · ${it.alpha * 100 / 255}%" else "" } ?: "?"
            kind == SlotKind.TEXT -> "\"$value\""
            kind == SlotKind.IMAGE -> value.toString()
            value is List<*> -> value.joinToString(", ") { LottieSlots.number(it) }
            value is Number -> LottieSlots.number(value)
            else -> value?.let { MiniJson.write(it) }.orEmpty().take(60)
        }
}

/** A change of one JSON value: the value at [path] becomes [value], written as [text]. */
data class SlotEdit(val path: JsonPath, val value: Any?, val text: String)

/** Reads the slots of a Lottie animation and computes the edits that set their default values. */
object LottieSlots {

    fun list(root: Any?): List<Slot> {
        val slots = root.obj()?.get("slots").obj() ?: return emptyList()
        val uses = HashMap<String, MutableList<String>>()
        // which property names use each slot: "c" of a fill or stroke is a color, "o" an opacity, an asset an image ...
        fun walk(node: Any?, key: String?) {
            when (node) {
                is Map<*, *> -> {
                    node["sid"].str()?.let { uses.getOrPut(it) { ArrayList() } += (if (node["p"] is String && node["w"] != null) "asset" else key ?: "") }
                    node.forEach { (k, v) -> walk(v, k.toString()) }
                }
                is List<*> -> node.forEach { walk(it, key) }
            }
        }
        walk(root.obj()?.filterKeys { it != "slots" }, null)
        return slots.map { (id, slot) ->
            val p = slot.obj()?.get("p")
            val used = uses[id].orEmpty()
            val kind = kind(p, used)
            val (value, animated) = value(kind, p)
            Slot(id, kind, value, animated, used.size)
        }
    }

    private val COLOR_KEYS = setOf("c", "fc", "sc")

    private fun kind(p: Any?, uses: List<String>): SlotKind {
        val o = p.obj()
        return when {
            "asset" in uses || (o != null && o["p"] is String && (o["w"] != null || o["e"] != null)) -> SlotKind.IMAGE
            uses.any { it == "t" } || o?.get("k").arr()?.firstOrNull().obj()?.get("s").obj()?.get("t") != null -> SlotKind.TEXT
            uses.any { it in COLOR_KEYS } -> SlotKind.COLOR
            else -> {
                val k = staticValue(o)
                when {
                    k is Number -> SlotKind.SCALAR
                    k is List<*> && k.size in 3..4 && k.all { it is Number && it.toDouble() in 0.0..1.0 } && uses.isEmpty() -> SlotKind.COLOR
                    k is List<*> && k.all { it is Number } -> SlotKind.VECTOR
                    else -> SlotKind.OTHER
                }
            }
        }
    }

    private fun isAnimated(o: Map<String, Any?>?) = o?.get("a") == 1 || o?.get("a") == 1.0 || o?.get("k").arr()?.firstOrNull() is Map<*, *>

    private fun staticValue(o: Map<String, Any?>?): Any? = o?.get("k")?.takeUnless { isAnimated(o) }

    private fun value(kind: SlotKind, p: Any?): Pair<Any?, Boolean> {
        val o = p.obj()
        return when (kind) {
            SlotKind.IMAGE -> {
                val name = o?.get("p").str().orEmpty()
                val label = if (name.startsWith("data:")) "embedded" else (o?.get("u").str().orEmpty() + name)
                val size = listOf(o?.get("w"), o?.get("h")).takeIf { it.all { v -> v is Number } }?.joinToString("×") { number(it) }
                listOfNotNull(label, size).joinToString(" · ") to false
            }
            SlotKind.TEXT -> {
                val frames = o?.get("k").arr().orEmpty()
                frames.firstOrNull().obj()?.get("s").obj()?.get("t").str() to (frames.size > 1)
            }
            else -> if (isAnimated(o)) null to true else staticValue(o) to false
        }
    }

    // ---- edits ------------------------------------------------------------------------------------------------------------

    /** Sets color slot [id] to [color] (4 components when the slot has 4 or the color is translucent). */
    fun setColor(root: Any?, id: String, color: Color): List<SlotEdit> {
        val current = staticValue(slotP(root, id)) as? List<*> ?: throw IllegalArgumentException("Slot '$id' has no static color")
        val c = listOf(color.red, color.green, color.blue).map { round(it / 255.0) }
        val value = if (current.size >= 4 || color.alpha < 255) c + round(color.alpha / 255.0) else c
        return listOf(SlotEdit(listOf("slots", id, "p", "k"), value, MiniJson.write(value)))
    }

    /** Sets number slot [id] to [value]. */
    fun setScalar(root: Any?, id: String, value: Double): List<SlotEdit> {
        require(staticValue(slotP(root, id)) is Number) { "Slot '$id' has no static number" }
        val v: Any = if (value == Math.rint(value) && kotlin.math.abs(value) < 1e15) value.toLong() else value
        return listOf(SlotEdit(listOf("slots", id, "p", "k"), v, number(v)))
    }

    /** Sets vector slot [id] to [values]. */
    fun setVector(root: Any?, id: String, values: List<Double>): List<SlotEdit> {
        val current = staticValue(slotP(root, id)) as? List<*> ?: throw IllegalArgumentException("Slot '$id' has no static vector")
        require(values.size == current.size) { "Slot '$id' holds ${current.size} numbers" }
        val v = values.map { if (it == Math.rint(it)) it.toLong() else it }
        return listOf(SlotEdit(listOf("slots", id, "p", "k"), v, MiniJson.write(v)))
    }

    /** Sets the text of text slot [id] (its first keyframe; the style stays). */
    fun setText(root: Any?, id: String, text: String): List<SlotEdit> {
        val frames = slotP(root, id)?.get("k").arr()
        require(frames?.firstOrNull().obj()?.get("s").obj() != null) { "Slot '$id' is not a text" }
        return listOf(SlotEdit(listOf("slots", id, "p", "k", 0, "s", "t"), text, MiniJson.write(text)))
    }

    /** Replaces image slot [id] with an embedded image ([bytes] of a PNG/JPEG/WebP of [width]×[height]). */
    fun setImage(root: Any?, id: String, bytes: ByteArray, mime: String, width: Int, height: Int): List<SlotEdit> {
        require(slotP(root, id) != null) { "No slot '$id'" }
        val data = "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)
        val p = linkedMapOf<String, Any?>()
        slotP(root, id)?.forEach { (k, v) -> if (k !in setOf("p", "u", "e", "w", "h")) p[k] = v }
        p["w"] = width
        p["h"] = height
        p["u"] = ""
        p["p"] = data
        p["e"] = 1
        return listOf(SlotEdit(listOf("slots", id, "p"), p, MiniJson.write(p)))
    }

    /** Applies [edits] to the parsed animation [root] (for `.lottie` files, whose JSON is rewritten). */
    @Suppress("UNCHECKED_CAST")
    fun apply(root: Any?, edits: List<SlotEdit>) {
        for (edit in edits) {
            var node: Any? = root
            for (step in edit.path.dropLast(1)) node = when (step) {
                is Int -> (node as? List<*>)?.getOrNull(step)
                else -> (node as? Map<*, *>)?.get(step)
            }
            when (val last = edit.path.last()) {
                is Int -> (node as? MutableList<Any?>)?.set(last, edit.value)
                else -> (node as? MutableMap<String, Any?>)?.put(last.toString(), edit.value)
            }
        }
    }

    private fun slotP(root: Any?, id: String): Map<String, Any?>? = root.obj()?.get("slots").obj()?.get(id).obj()?.get("p").obj()

    internal fun toColor(values: List<*>): Color? {
        val n = values.map { (it as? Number)?.toDouble() ?: return null }
        if (n.size < 3) return null
        // some exporters write 0–255
        val scale = if (n.take(3).any { it > 1.0 }) 1.0 else 255.0
        fun c(v: Double) = Math.round(v * scale).toInt().coerceIn(0, 255)
        return Color(c(n[0]), c(n[1]), c(n[2]), if (n.size > 3) c(n[3]) else 255)
    }

    private fun round(v: Double) = Math.round(v * 10000) / 10000.0

    fun number(v: Any?): String {
        val d = (v as? Number)?.toDouble() ?: return v.toString()
        return if (d == Math.rint(d)) d.toLong().toString() else "%.4f".format(Locale.ROOT, d).trimEnd('0').trimEnd('.')
    }
}
