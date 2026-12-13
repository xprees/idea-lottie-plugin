package cz.xprees.lottie.themes

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.Messages
import com.intellij.ui.CollectionListModel
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.ui.JBSplitter
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.util.ui.ColorIcon
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import cz.xprees.lottie.LottieBundle
import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.palette.LottieColor
import java.awt.BorderLayout
import java.awt.Color
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListSelectionModel

/**
 * The *Themes* tab of a dotLottie 2.0 file: its themes (select one to show it in the preview, add an empty one, duplicate, rename,
 * delete) and the rules of the selected theme (double-click to change a color, number or text; remove a rule). Every change is
 * one undoable edit of the archive.
 */
class ThemesPanel(private val callbacks: Callbacks) : JPanel(BorderLayout()) {

    interface Callbacks {
        /** Shows theme [id] in the preview (null: none). */
        fun showTheme(id: String?)
        /** Writes the entries [edit] returns for the current archive, as one undoable command named [command]. */
        fun edit(command: String, edit: (DotLottieArchive) -> Map<String, ByteArray?>)
    }

    private val themeModel = CollectionListModel<DotLottieThemes.Theme>()
    private val themeList = JBList(themeModel).apply {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        emptyText.text = LottieBundle.message("themes.empty")
        emptyText.appendSecondaryText(LottieBundle.message("themes.empty.hint"), SimpleTextAttributes.GRAYED_ATTRIBUTES, null)
        cellRenderer = object : ColoredListCellRenderer<DotLottieThemes.Theme>() {
            override fun customizeCellRenderer(list: JList<out DotLottieThemes.Theme>, value: DotLottieThemes.Theme, index: Int, selected: Boolean, focus: Boolean) {
                append(value.label)
                if (value.name != null && value.name != value.id) append("  ${value.id}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                append("  " + LottieBundle.message("themes.rules", value.rules.size), SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
                if (value.id == shown) append("  " + LottieBundle.message("themes.shown"), SimpleTextAttributes.GRAY_ITALIC_ATTRIBUTES)
                if (!value.listed) append("  " + LottieBundle.message("themes.unlisted"), SimpleTextAttributes.ERROR_ATTRIBUTES)
            }
        }
    }
    private val ruleModel = CollectionListModel<DotLottieThemes.Rule>()
    private val ruleList = JBList(ruleModel).apply {
        emptyText.text = LottieBundle.message("themes.rules.empty")
        cellRenderer = object : ColoredListCellRenderer<DotLottieThemes.Rule>() {
            override fun customizeCellRenderer(list: JList<out DotLottieThemes.Rule>, value: DotLottieThemes.Rule, index: Int, selected: Boolean, focus: Boolean) {
                value.color?.let { icon = ColorIcon(JBUI.scale(12), Color(it.red, it.green, it.blue, it.alpha), true) }
                append(value.slot.ifEmpty { "?" })
                append("  ${value.type}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                append("  ${value.summary}")
                if (value.animations.isNotEmpty()) append("  " + LottieBundle.message("themes.rule.animations", value.animations.joinToString()), SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
            }
        }
    }
    private val header = JBLabel().apply {
        border = JBUI.Borders.empty(6, 10, 2, 10)
        componentStyle = UIUtil.ComponentStyle.SMALL
        foreground = UIUtil.getContextHelpForeground()
    }

    private var archive: DotLottieArchive? = null
    private var shown: String? = null
    private var editable = true
    private var updating = false

    init {
        themeList.addListSelectionListener {
            if (updating || it.valueIsAdjusting) return@addListSelectionListener
            showRules()
            selectedTheme()?.let { theme -> if (theme.id != shown) callbacks.showTheme(theme.id) }
        }
        ruleList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2 && editable) ruleList.selectedValue?.let(::editRule)
            }
        })
        val themes = ToolbarDecorator.createDecorator(themeList)
            .setAddAction { addTheme(copy = false) }
            .setRemoveAction { deleteTheme() }
            .setEditAction { renameTheme() }
            .setAddActionUpdater { editable }
            .setRemoveActionUpdater { editable && selectedTheme() != null }
            .setEditActionUpdater { editable && selectedTheme() != null }
            .addExtraAction(object : DumbAwareAction(LottieBundle.message("themes.duplicate"), null, AllIcons.Actions.Copy) {
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
                override fun update(e: AnActionEvent) { e.presentation.isEnabled = editable && selectedTheme() != null }
                override fun actionPerformed(e: AnActionEvent) = addTheme(copy = true)
            })
            .addExtraAction(object : DumbAwareAction(LottieBundle.message("themes.none"), null, AllIcons.Actions.Cancel) {
                override fun getActionUpdateThread() = ActionUpdateThread.EDT
                override fun update(e: AnActionEvent) { e.presentation.isEnabled = shown != null }
                override fun actionPerformed(e: AnActionEvent) { themeList.clearSelection(); callbacks.showTheme(null) }
            })
            .disableUpDownActions()
            .createPanel()
        val rules = ToolbarDecorator.createDecorator(ruleList)
            .disableAddAction()
            .setRemoveAction { removeRule() }
            .setEditAction { ruleList.selectedValue?.let(::editRule) }
            .setRemoveActionUpdater { editable && ruleList.selectedValue != null }
            .setEditActionUpdater { editable && ruleList.selectedValue != null }
            .disableUpDownActions()
            .createPanel()
        add(header, BorderLayout.NORTH)
        add(JBSplitter(true, "cz.xprees.lottie.themes.proportion", 0.4f).apply {
            firstComponent = themes
            secondComponent = JPanel(BorderLayout()).apply {
                add(JBLabel(LottieBundle.message("themes.rules.title")).apply { border = JBUI.Borders.empty(6, 10, 4, 10) }, BorderLayout.NORTH)
                add(rules, BorderLayout.CENTER)
            }
        }, BorderLayout.CENTER)
    }

    /** Shows the themes of [archive], [shownTheme] being the one in the preview. */
    fun show(archive: DotLottieArchive, shownTheme: String?, editable: Boolean) {
        this.archive = archive
        this.shown = shownTheme
        this.editable = editable && archive.specVersion >= 2
        header.text = if (archive.specVersion < 2) LottieBundle.message("themes.v1") else LottieBundle.message("themes.header")
        val selectedId = selectedTheme()?.id ?: shownTheme
        updating = true
        try {
            themeModel.replaceAll(DotLottieThemes.list(archive))
            val index = themeModel.items.indexOfFirst { it.id == selectedId }
            if (index >= 0) themeList.selectedIndex = index else themeList.clearSelection()
        } finally {
            updating = false
        }
        showRules()
        themeList.repaint()
    }

    private fun selectedTheme(): DotLottieThemes.Theme? = themeList.selectedValue

    private fun showRules() {
        val selectedRule = ruleList.selectedIndex
        ruleModel.replaceAll(selectedTheme()?.rules.orEmpty())
        if (selectedRule in 0 until ruleModel.size) ruleList.selectedIndex = selectedRule
    }

    private fun addTheme(copy: Boolean) {
        val archive = archive ?: return
        val source = if (copy) selectedTheme() ?: return else null
        val suggested = source?.let { LottieBundle.message("themes.copy.name", it.label) } ?: "Dark"
        val name = Messages.showInputDialog(this, LottieBundle.message("themes.name.prompt"), LottieBundle.message(if (copy) "themes.duplicate" else "themes.add"), null, suggested, null)
            ?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val id = DotLottieThemes.idFor(archive, name)
        callbacks.edit(LottieBundle.message("themes.command.add", name)) { DotLottieThemes.create(it, DotLottieThemes.idFor(it, name), name, source?.id) }
        callbacks.showTheme(id)
    }

    private fun renameTheme() {
        val theme = selectedTheme() ?: return
        val name = Messages.showInputDialog(this, LottieBundle.message("themes.rename.prompt", theme.id), LottieBundle.message("themes.rename"), null, theme.label, null)
            ?.trim()?.takeIf { it.isNotEmpty() && it != theme.label } ?: return
        val archive = archive ?: return
        val newId = name.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { theme.id }.let { if (DotLottieThemes.list(archive).any { t -> t.id != theme.id && t.id.equals(it, ignoreCase = true) }) DotLottieThemes.idFor(archive, name) else it }
        callbacks.edit(LottieBundle.message("themes.command.rename", theme.label)) { DotLottieThemes.rename(it, theme.id, newId, name) }
        if (shown == theme.id) callbacks.showTheme(newId)
    }

    private fun deleteTheme() {
        val theme = selectedTheme() ?: return
        if (Messages.showYesNoDialog(this, LottieBundle.message("themes.delete.prompt", theme.label), LottieBundle.message("themes.delete"), null) != Messages.YES) return
        if (shown == theme.id) callbacks.showTheme(null)
        callbacks.edit(LottieBundle.message("themes.command.delete", theme.label)) { DotLottieThemes.delete(it, theme.id) }
    }

    private fun removeRule() {
        val theme = selectedTheme() ?: return
        val rule = ruleList.selectedValue ?: return
        callbacks.edit(LottieBundle.message("themes.command.rule.remove", rule.slot)) { DotLottieThemes.removeRule(it, theme.id, rule.index) }
    }

    private fun editRule(rule: DotLottieThemes.Rule) {
        val theme = selectedTheme() ?: return
        val value: Any = when (rule.type) {
            "Color" -> {
                val c = rule.color
                val dialog = ThemeColorDialog(this, rule.slot, c?.let { Color(it.red, it.green, it.blue, it.alpha) })
                if (!dialog.showAndGet()) return
                val picked = dialog.color
                val to = LottieColor(picked.red / 255.0, picked.green / 255.0, picked.blue / 255.0, picked.alpha / 255.0, hasAlpha = picked.alpha < 255)
                callbacks.edit(LottieBundle.message("themes.command.rule", rule.slot)) { DotLottieThemes.setRuleColor(it, theme.id, rule.index, c, to) }
                return
            }
            "Scalar" -> Messages.showInputDialog(this, rule.slot, LottieBundle.message("themes.rule.edit"), null, rule.summary, null)?.trim()?.toDoubleOrNull()
                ?.let { if (it == Math.rint(it)) it.toLong() else it } ?: return
            "Text" -> Messages.showInputDialog(this, rule.slot, LottieBundle.message("themes.rule.edit"), null, (rule.value as? String) ?: rule.value?.toString().orEmpty(), null) ?: return
            else -> {
                Messages.showInfoMessage(this, LottieBundle.message("themes.rule.json", rule.type), LottieBundle.message("themes.rule.edit"))
                return
            }
        }
        callbacks.edit(LottieBundle.message("themes.command.rule", rule.slot)) { DotLottieThemes.setRuleValue(it, theme.id, rule.index, value) }
    }
}
