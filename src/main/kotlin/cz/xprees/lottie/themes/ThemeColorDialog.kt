package cz.xprees.lottie.themes

import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.ColorPicker
import cz.xprees.lottie.LottieBundle
import java.awt.Color
import java.awt.Component
import javax.swing.JComponent

/** Picks the new color of a theme rule (the IDE's color picker with an OK button). */
class ThemeColorDialog(parent: Component, slot: String, initial: Color?) : DialogWrapper(parent, true) {
    private val picker = ColorPicker(disposable, initial ?: Color.WHITE, true)

    val color: Color get() = picker.color

    init {
        title = LottieBundle.message("themes.rule.color", slot)
        init()
    }

    override fun createCenterPanel(): JComponent = picker

    override fun getPreferredFocusedComponent(): JComponent = picker
}
