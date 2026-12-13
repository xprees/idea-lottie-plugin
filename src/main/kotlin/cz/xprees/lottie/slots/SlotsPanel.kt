package cz.xprees.lottie.slots

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.util.ui.ColorIcon
import com.intellij.ui.JBColor
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import cz.xprees.lottie.LottieBundle
import java.awt.BorderLayout
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.DefaultListModel
import javax.swing.JList
import javax.swing.JPanel

/** The *Slots* tab: the slots of the shown animation with their default values; double-click one to change it. */
class SlotsPanel(private val edit: (Slot) -> Unit) : JPanel(BorderLayout()) {

    private val model = DefaultListModel<Slot>()
    private var writable = true
    private val list = JBList(model).apply {
        emptyText.text = LottieBundle.message("slots.empty")
        cellRenderer = Renderer()
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) selectedValue?.let(::editSlot)
            }
        })
        addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_ENTER) selectedValue?.let(::editSlot)
            }
        })
    }

    init {
        val actions = DefaultActionGroup(object : DumbAwareAction(LottieBundle.message("slots.action.edit"), null, AllIcons.Actions.Edit) {
            override fun getActionUpdateThread() = ActionUpdateThread.EDT
            override fun update(e: AnActionEvent) {
                e.presentation.isEnabled = writable && list.selectedValue?.let(::editable) == true
            }
            override fun actionPerformed(e: AnActionEvent) {
                list.selectedValue?.let(::editSlot)
            }
        })
        val toolbar = ActionManager.getInstance().createActionToolbar("LottieSlots", actions, true).apply { targetComponent = list }
        add(JPanel(BorderLayout()).apply {
            border = JBUI.Borders.customLineBottom(JBColor.border())
            add(JBLabel(LottieBundle.message("slots.hint")).apply {
                border = JBUI.Borders.empty(4, 8)
                foreground = UIUtil.getContextHelpForeground()
            }, BorderLayout.CENTER)
            add(toolbar.component, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(JBScrollPane(list).apply { border = JBUI.Borders.empty() }, BorderLayout.CENTER)
    }

    fun show(slots: List<Slot>, writable: Boolean) {
        this.writable = writable
        val selected = list.selectedValue?.id
        if (slots == (0 until model.size()).map(model::get)) return
        model.clear()
        slots.forEach(model::addElement)
        val index = slots.indexOfFirst { it.id == selected }
        if (index >= 0) list.selectedIndex = index
    }

    private fun editable(slot: Slot) = !slot.animated && slot.kind != SlotKind.OTHER

    private fun editSlot(slot: Slot) {
        if (writable && editable(slot)) edit(slot)
    }

    private inner class Renderer : ColoredListCellRenderer<Slot>() {
        override fun customizeCellRenderer(list: JList<out Slot>, value: Slot, index: Int, selected: Boolean, hasFocus: Boolean) {
            icon = value.color?.let { ColorIcon(JBUI.scale(14), it, true) } ?: when (value.kind) {
                SlotKind.TEXT -> AllIcons.FileTypes.Text
                SlotKind.IMAGE -> AllIcons.FileTypes.Image
                SlotKind.SCALAR, SlotKind.VECTOR -> AllIcons.Debugger.Db_primitive
                else -> AllIcons.Nodes.Property
            }
            append(value.id, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
            append("  " + value.kind.name.lowercase().replaceFirstChar { it.uppercase() }, SimpleTextAttributes.GRAYED_ATTRIBUTES)
            append("  " + value.summary)
            append("  " + LottieBundle.message("slots.uses", value.uses), SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
        }
    }
}
