package cz.xprees.lottie.export

import java.awt.image.BufferedImage
import java.awt.image.IndexColorModel
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode

/**
 * Encodes frames as an animated GIF with the JDK's writer: one palette for all frames (median cut over pixels sampled from every
 * frame, so colors don't flicker between frames), a transparent index when frames have transparent pixels, the frame delay and
 * an endless loop.
 */
object GifEncoder {

    /** Pixels with less alpha than this are transparent (GIF transparency is all or nothing). */
    private const val ALPHA_CUTOFF = 128

    fun encode(frames: List<BufferedImage>, fps: Double, loop: Boolean = true): ByteArray {
        require(frames.isNotEmpty()) { "No frames" }
        val transparent = frames.any { hasTransparency(it) }
        val palette = palette(frames, if (transparent) 255 else 256)
        val colors = (if (transparent) intArrayOf(0) else IntArray(0)) + palette
        val size = colors.size.coerceAtLeast(2)
        val r = ByteArray(size) { (colors.getOrElse(it) { 0 } shr 16).toByte() }
        val g = ByteArray(size) { (colors.getOrElse(it) { 0 } shr 8).toByte() }
        val b = ByteArray(size) { colors.getOrElse(it) { 0 }.toByte() }
        val model = if (transparent) IndexColorModel(8, size, r, g, b, 0) else IndexColorModel(8, size, r, g, b)
        val nearest = HashMap<Int, Int>()

        val writer = ImageIO.getImageWritersByFormatName("gif").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            writer.prepareWriteSequence(null)
            frames.forEachIndexed { i, frame ->
                // centisecond delays that add up to the real time, so 30 fps alternates 3 and 4
                val delay = (Math.round((i + 1) * 100.0 / fps) - Math.round(i * 100.0 / fps)).toInt().coerceAtLeast(2)
                val indexed = BufferedImage(frame.width, frame.height, BufferedImage.TYPE_BYTE_INDEXED, model)
                val raster = indexed.raster
                for (y in 0 until frame.height) for (x in 0 until frame.width) {
                    val argb = frame.getRGB(x, y)
                    val index = if (transparent && (argb ushr 24) < ALPHA_CUTOFF) 0 else nearest.getOrPut(argb and 0xFFFFFF) {
                        nearestIndex(colors, argb and 0xFFFFFF, if (transparent) 1 else 0)
                    }
                    raster.setSample(x, y, 0, index)
                }
                val metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(indexed), null)
                val format = metadata.nativeMetadataFormatName
                val root = metadata.getAsTree(format) as IIOMetadataNode
                child(root, "GraphicControlExtension").apply {
                    // transparent frames replace the previous one instead of drawing over it
                    setAttribute("disposalMethod", if (transparent) "restoreToBackgroundColor" else "none")
                    setAttribute("userInputFlag", "FALSE")
                    setAttribute("transparentColorFlag", if (transparent) "TRUE" else "FALSE")
                    setAttribute("delayTime", delay.toString())
                    setAttribute("transparentColorIndex", "0")
                }
                if (i == 0 && loop) {
                    child(child(root, "ApplicationExtensions"), "ApplicationExtension").apply {
                        setAttribute("applicationID", "NETSCAPE")
                        setAttribute("authenticationCode", "2.0")
                        userObject = byteArrayOf(1, 0, 0)
                    }
                }
                metadata.setFromTree(format, root)
                writer.writeToSequence(IIOImage(indexed, null, metadata), null)
            }
            writer.endWriteSequence()
        }
        writer.dispose()
        return out.toByteArray()
    }

    private fun child(parent: IIOMetadataNode, name: String): IIOMetadataNode {
        for (i in 0 until parent.length) if (parent.item(i).nodeName == name) return parent.item(i) as IIOMetadataNode
        return IIOMetadataNode(name).also { parent.appendChild(it) }
    }

    private fun hasTransparency(image: BufferedImage): Boolean {
        if (!image.colorModel.hasAlpha()) return false
        for (y in 0 until image.height step 2) for (x in 0 until image.width step 2) if ((image.getRGB(x, y) ushr 24) < ALPHA_CUTOFF) return true
        return false
    }

    /** Up to [max] colors for the opaque pixels of [frames] (median cut over a sample). */
    fun palette(frames: List<BufferedImage>, max: Int): IntArray {
        val sample = ArrayList<Int>()
        val budget = 200_000
        val total = frames.sumOf { it.width.toLong() * it.height }
        val step = maxOf(1, (total / budget).toInt())
        var n = 0
        for (frame in frames) for (y in 0 until frame.height) for (x in 0 until frame.width) {
            if (n++ % step != 0) continue
            val argb = frame.getRGB(x, y)
            if ((argb ushr 24) >= ALPHA_CUTOFF) sample += argb and 0xFFFFFF
        }
        if (sample.isEmpty()) return intArrayOf(0)
        val distinct = sample.distinct()
        if (distinct.size <= max) return distinct.toIntArray()
        val boxes = ArrayList<MutableList<Int>>().apply { add(sample) }
        while (boxes.size < max) {
            val (index, channel) = boxes.withIndex().filter { it.value.size > 1 }.map { (i, box) -> i to widest(box) }.maxByOrNull { range(boxes[it.first], it.second) } ?: break
            val box = boxes[index]
            if (range(box, channel) == 0) break
            box.sortBy { (it shr channel) and 0xFF }
            val mid = box.size / 2
            boxes[index] = box.subList(0, mid).toMutableList()
            boxes += box.subList(mid, box.size).toMutableList()
        }
        return boxes.map { box -> average(box) }.toIntArray()
    }

    private fun widest(box: List<Int>): Int = listOf(16, 8, 0).maxBy { range(box, it) }

    private fun range(box: List<Int>, shift: Int): Int {
        var lo = 255
        var hi = 0
        for (c in box) { val v = (c shr shift) and 0xFF; if (v < lo) lo = v; if (v > hi) hi = v }
        return hi - lo
    }

    private fun average(box: List<Int>): Int {
        var r = 0L; var g = 0L; var b = 0L
        for (c in box) { r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF }
        val n = box.size
        return ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
    }

    private fun nearestIndex(colors: IntArray, rgb: Int, from: Int): Int {
        var best = from
        var bestDistance = Int.MAX_VALUE
        val r = (rgb shr 16) and 0xFF; val g = (rgb shr 8) and 0xFF; val b = rgb and 0xFF
        for (i in from until colors.size) {
            val c = colors[i]
            val dr = r - ((c shr 16) and 0xFF); val dg = g - ((c shr 8) and 0xFF); val db = b - (c and 0xFF)
            val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db
            if (d < bestDistance) { bestDistance = d; best = i }
        }
        return best
    }
}
