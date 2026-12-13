package cz.xprees.lottie.export

import cz.xprees.lottie.model.LottieInfo
import cz.xprees.lottie.preview.FrameRenderRequest
import cz.xprees.lottie.preview.FrameRenderer
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** What *Export Animation* writes: one frame as PNG, or a range of frames as an animated GIF or a WebM video. */
enum class ExportFormat(val extension: String) { PNG("png"), GIF("gif"), WEBM("webm") }

/**
 * An export of the animation: [format], longest side [size], [background] (`#rrggbb`, null: transparent; WebM always has one),
 * dotLottie [themeId], and the composition frames: [frame] for PNG, [start]..[end] at [fps] for GIF and WebM.
 */
data class ExportSettings(
    val format: ExportFormat,
    val size: Int,
    val background: String?,
    val frame: Double,
    val start: Double,
    val end: Double,
    val fps: Int,
    val themeId: String? = null,
)

object AnimationExport {

    /** The player frames (counted from the in point) to render for [settings]. */
    fun frames(info: LottieInfo, settings: ExportSettings): List<Double> {
        if (settings.format == ExportFormat.PNG) return listOf((settings.frame - info.inPoint).coerceIn(0.0, info.frames))
        val start = settings.start.coerceIn(info.inPoint, info.outPoint)
        val end = settings.end.coerceIn(start, info.outPoint)
        val step = info.frameRate / settings.fps.coerceAtLeast(1)
        val frames = ArrayList<Double>()
        var f = start
        while (f < end - 1e-6 || frames.isEmpty()) {
            frames += f - info.inPoint
            f += step
        }
        return frames
    }

    /** The width and height for the longest side [size]. */
    fun dimensions(info: LottieInfo, size: Int): Pair<Int, Int> {
        val scale = size / maxOf(info.width, info.height, 1.0)
        // even sizes: video encoders want them
        fun even(v: Double) = (v.toInt() / 2 * 2).coerceAtLeast(2)
        return even(info.width * scale) to even(info.height * scale)
    }

    /** Renders and encodes the export (blocks; off the EDT). [data] is the animation: JSON text bytes when [json], else a `.lottie`. */
    fun export(data: ByteArray, json: Boolean, animationId: String?, info: LottieInfo, settings: ExportSettings): ByteArray {
        val (w, h) = dimensions(info, settings.size)
        val background = settings.background ?: if (settings.format == ExportFormat.WEBM) "#ffffff" else null
        val request = FrameRenderRequest(
            data = data,
            json = json,
            animationId = animationId,
            frames = frames(info, settings),
            width = w,
            height = h,
            background = background,
            themeId = settings.themeId,
            videoFps = settings.fps.takeIf { settings.format == ExportFormat.WEBM },
        )
        val rendered = FrameRenderer.render(request)
        return when (settings.format) {
            ExportFormat.PNG, ExportFormat.WEBM -> rendered.single()
            ExportFormat.GIF -> GifEncoder.encode(rendered.map { ImageIO.read(ByteArrayInputStream(it)) }, settings.fps.toDouble())
        }
    }
}
