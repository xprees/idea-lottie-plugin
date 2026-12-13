package cz.xprees.lottie

import cz.xprees.lottie.export.AnimationExport
import cz.xprees.lottie.export.ExportFormat
import cz.xprees.lottie.export.ExportSettings
import cz.xprees.lottie.export.GifEncoder
import cz.xprees.lottie.model.LottieModel
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataNode

class ExportTest {

    private val info = LottieModel.read(TestData.text("sample.json"))!!

    private fun settings(format: ExportFormat, start: Double = 0.0, end: Double = 60.0, fps: Int = 30, frame: Double = 0.0) =
        ExportSettings(format, 256, null, frame, start, end, fps)

    @Test
    fun `plans the frames of a range at a frame rate`() {
        assertThat(AnimationExport.frames(info, settings(ExportFormat.GIF))).hasSize(60).startsWith(0.0, 1.0)
        assertThat(AnimationExport.frames(info, settings(ExportFormat.GIF, fps = 15))).hasSize(30).startsWith(0.0, 2.0)
        // a marker's segment, counted from the in point
        assertThat(AnimationExport.frames(info, settings(ExportFormat.WEBM, start = 30.0, end = 59.0, fps = 30))).first().isEqualTo(30.0)
        assertThat(AnimationExport.frames(info, settings(ExportFormat.PNG, frame = 42.0))).containsExactly(42.0)
        assertThat(AnimationExport.frames(info, settings(ExportFormat.PNG, frame = 999.0))).containsExactly(60.0)
        assertThat(AnimationExport.dimensions(info, 255)).isEqualTo(254 to 254)
    }

    private fun frame(color: Color, transparentHalf: Boolean): BufferedImage {
        val image = BufferedImage(40, 20, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.color = color
        g.fillRect(0, 0, if (transparentHalf) 20 else 40, 20)
        g.dispose()
        return image
    }

    @Test
    fun `encodes a looping GIF with transparency`() {
        val frames = listOf(frame(Color.RED, true), frame(Color.GREEN, true), frame(Color.BLUE, true))
        val gif = GifEncoder.encode(frames, 30.0)
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        reader.input = ImageIO.createImageInputStream(ByteArrayInputStream(gif))
        assertThat(reader.getNumImages(true)).isEqualTo(3)
        val first = reader.read(0)
        assertThat(Color(first.getRGB(5, 5), true)).isEqualTo(Color.RED)
        assertThat(first.getRGB(30, 5) ushr 24).isEqualTo(0)
        val meta = reader.getImageMetadata(0)
        val root = meta.getAsTree(meta.nativeMetadataFormatName) as IIOMetadataNode
        val control = root.getElementsByTagName("GraphicControlExtension").item(0) as IIOMetadataNode
        assertThat(control.getAttribute("delayTime")).isEqualTo("3")
        val delays = (0 until 3).map { i ->
            val m = reader.getImageMetadata(i)
            ((m.getAsTree(m.nativeMetadataFormatName) as IIOMetadataNode).getElementsByTagName("GraphicControlExtension").item(0) as IIOMetadataNode)
                .getAttribute("delayTime").toInt()
        }
        assertThat(delays.sum()).isEqualTo(10)
        assertThat(control.getAttribute("transparentColorFlag")).isEqualTo("TRUE")
        assertThat((root.getElementsByTagName("ApplicationExtension").item(0) as IIOMetadataNode).getAttribute("applicationID")).isEqualTo("NETSCAPE")
    }

    @Test
    fun `quantizes many colors to one palette`() {
        val gradient = BufferedImage(256, 64, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 256) for (y in 0 until 64) gradient.setRGB(x, y, Color(x, y * 4, 255 - x).rgb)
        val palette = GifEncoder.palette(listOf(gradient), 256)
        assertThat(palette.size).isLessThanOrEqualTo(256).isGreaterThan(100)
        val gif = GifEncoder.encode(listOf(gradient), 10.0)
        val back = ImageIO.read(ByteArrayInputStream(gif))
        val c = Color(back.getRGB(128, 32))
        assertThat(c.red).isBetween(108, 148)
        assertThat(c.blue).isBetween(107, 147)
    }
}
