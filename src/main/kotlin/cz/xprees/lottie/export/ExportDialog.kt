package cz.xprees.lottie.export

import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.ColorPanel
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.ui.UIUtil
import cz.xprees.lottie.LottieBundle
import cz.xprees.lottie.model.LottieInfo
import java.awt.Color
import java.awt.Component
import javax.swing.JComponent
import javax.swing.JSpinner
import javax.swing.SpinnerNumberModel

/** The options of *Export Animation*: format, size, background, the frame or range and the frame rate. */
class ExportDialog(parent: Component, private val info: LottieInfo, currentFrame: Double, private val themeId: String?) : DialogWrapper(parent, true) {

    private sealed class Range(val label: String) {
        class Whole(label: String) : Range(label)
        class Marker(label: String, val start: Double, val end: Double) : Range(label)
        override fun toString() = label
    }

    private val formatCombo = ComboBox(ExportFormat.entries.toTypedArray()).apply {
        renderer = com.intellij.ui.SimpleListCellRenderer.create("") { LottieBundle.message("export.format.${it.name.lowercase()}") }
        selectedItem = ExportFormat.GIF
    }
    private val sizeSpinner = JSpinner(SpinnerNumberModel(512, 16, 4096, 16))
    private val transparentBox = JBCheckBox(LottieBundle.message("export.transparent"), true)
    private val colorPanel = ColorPanel().apply { selectedColor = Color.WHITE }
    private val frameSpinner = JSpinner(SpinnerNumberModel(currentFrame.coerceIn(info.inPoint, info.outPoint), info.inPoint, info.outPoint, 1.0))
    private val rangeCombo = ComboBox(
        (listOf<Range>(Range.Whole(LottieBundle.message("export.range.whole"))) +
            info.markers.map { Range.Marker(LottieBundle.message("export.range.marker", it.name), it.start, it.end.coerceAtLeast(it.start + 1)) }).toTypedArray(),
    )
    private val fpsSpinner = JSpinner(SpinnerNumberModel(info.frameRate.toInt().coerceIn(1, 60).let { if (it > 30) 30 else it }, 1, 60, 1))
    private val note = JBLabel().apply { foreground = UIUtil.getContextHelpForeground() }

    init {
        title = LottieBundle.message("export.title")
        setOKButtonText(LottieBundle.message("export.ok"))
        formatCombo.addActionListener { update() }
        transparentBox.addActionListener { update() }
        init()
        update()
    }

    override fun createCenterPanel(): JComponent = panel {
        row(LottieBundle.message("export.format")) { cell(formatCombo) }
        row(LottieBundle.message("export.size")) { cell(sizeSpinner); comment(LottieBundle.message("export.size.comment")) }
        row(LottieBundle.message("export.background")) { cell(transparentBox); cell(colorPanel) }
        row(LottieBundle.message("export.frame")) { cell(frameSpinner) }.visibleIf(object : com.intellij.ui.layout.ComponentPredicate() {
            override fun invoke() = format == ExportFormat.PNG
            override fun addListener(listener: (Boolean) -> Unit) = formatCombo.addActionListener { listener(invoke()) }
        })
        row(LottieBundle.message("export.range")) { cell(rangeCombo) }.visibleIf(animated())
        row(LottieBundle.message("export.fps")) { cell(fpsSpinner) }.visibleIf(animated())
        row { cell(note) }
    }

    private fun animated() = object : com.intellij.ui.layout.ComponentPredicate() {
        override fun invoke() = format != ExportFormat.PNG
        override fun addListener(listener: (Boolean) -> Unit) = formatCombo.addActionListener { listener(invoke()) }
    }

    private val format: ExportFormat get() = formatCombo.selectedItem as ExportFormat

    private fun update() {
        // WebM video has no transparency here: it gets a background color
        transparentBox.isEnabled = format != ExportFormat.WEBM
        if (format == ExportFormat.WEBM) transparentBox.isSelected = false
        colorPanel.isEnabled = !transparentBox.isSelected
        note.text = when (format) {
            ExportFormat.GIF -> LottieBundle.message("export.note.gif")
            ExportFormat.WEBM -> LottieBundle.message("export.note.webm")
            ExportFormat.PNG -> ""
        }
    }

    val settings: ExportSettings
        get() {
            val range = rangeCombo.selectedItem as Range
            val (start, end) = if (range is Range.Marker) range.start to range.end else info.inPoint to info.outPoint
            val color = colorPanel.selectedColor ?: Color.WHITE
            return ExportSettings(
                format = format,
                size = sizeSpinner.value as Int,
                background = if (transparentBox.isSelected) null else "#%02x%02x%02x".format(color.red, color.green, color.blue),
                frame = (frameSpinner.value as Number).toDouble(),
                start = start,
                end = end,
                fps = fpsSpinner.value as Int,
                themeId = themeId,
            )
        }
}
