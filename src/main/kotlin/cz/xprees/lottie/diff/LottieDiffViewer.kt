package cz.xprees.lottie.diff

import com.intellij.ide.ActivityTracker
import com.intellij.ide.util.PropertiesComponent
import com.intellij.icons.AllIcons
import com.intellij.diff.FrameDiffTool
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.ex.ComboBoxAction
import com.intellij.openapi.keymap.KeymapUtil
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.DumbAwareToggleAction
import com.intellij.openapi.util.Disposer
import com.intellij.ui.ColorUtil
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import cz.xprees.lottie.LottieBundle
import cz.xprees.lottie.LottieIcons
import cz.xprees.lottie.preview.PlaybackKey
import cz.xprees.lottie.preview.PlaybackKeys
import cz.xprees.lottie.preview.PreviewBrowser
import cz.xprees.lottie.preview.Timeline
import java.awt.BorderLayout
import java.util.Locale
import javax.swing.Icon
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * The Lottie preview diff: both versions rendered by the preview's player in one page (`web/diff.html`), kept on the same moment of
 * the animation, over the preview's timeline with a lane that marks how much each frame differs. The diff toolbar plays, steps,
 * loops, picks the comparison ([Mode]) and, for `.lottie` archives with several animations, the animation.
 *
 * Either side can be missing (a file added or deleted); only the existing one is shown then.
 */
internal class LottieDiffViewer(
    private val left: LottieDiffSide?,
    private val right: LottieDiffSide?,
    private val leftTitle: String?,
    private val rightTitle: String?,
) : FrameDiffTool.DiffViewer {

    /** How the two versions are compared; [id] is what the page calls it. */
    enum class Mode(val id: String, val key: String) {
        SIDE("side", "diff.preview.mode.side"),
        DIFFERENCE("difference", "diff.preview.mode.difference"),
        OVERLAY("overlay", "diff.preview.mode.overlay"),
    }

    private val disposable = Disposer.newDisposable("Lottie preview diff")
    private val comparable = left != null && right != null

    private var mode = if (comparable) savedMode() else Mode.SIDE
    private var loop = true
    private var playing = false
    private var frame = 0.0
    private var lastFrame = 0.0
    private var share: Double? = null
    private var loaded = false

    /** The animations to choose from: the new version's, then any only the old one has. */
    private val animations: List<String> = (right?.animationIds.orEmpty() + left?.animationIds.orEmpty()).distinct()
    private var animation: String? = right?.defaultAnimation ?: left?.defaultAnimation

    private val statusLabel = JBLabel(LottieBundle.message("diff.preview.status.loading")).apply {
        componentStyle = UIUtil.ComponentStyle.SMALL
        foreground = UIUtil.getContextHelpForeground()
    }

    private var wasPlaying = false
    private val timeline = Timeline(object : Timeline.Callbacks {
        override fun seek(frame: Double) = seekTo(frame)
        override fun scrubStarted() {
            wasPlaying = playing
        }

        override fun scrubEnded() {
            if (wasPlaying) browser.call("play")
        }

        override fun layerClicked(index: Int) {}
        override fun playMarker(marker: Timeline.Marker) {}
    })

    private val browser = PreviewBrowser(
        disposable,
        initConfig = ::initConfig,
        dataProvider = { name -> if (name == "a") left?.bytes else if (name == "b") right?.bytes else null },
        onMessage = ::onMessage,
        page = "web/diff.html",
        // a diff can be a modal dialog (the commit dialog's, `idea diff`); the handler only updates this viewer's components
        anyModality = true,
    )

    private val root = JPanel(BorderLayout()).apply {
        add(browser.component, BorderLayout.CENTER)
        add(timeline.component.apply { border = JBUI.Borders.customLineTop(JBColor.border()) }, BorderLayout.SOUTH)
    }

    init {
        PlaybackKeys.install(root, enabled = { loaded && lastFrame > 0 }, run = ::onPlaybackKey)
    }

    private fun initConfig(): Map<String, Any?> {
        val dark = !JBColor.isBright()
        return mapOf(
            "wasmUrl" to "${PreviewBrowser.ORIGIN}web/player/dotlottie-player.wasm",
            "mode" to mode.id,
            "loop" to loop,
            "sides" to listOf(sideConfig(left, leftTitle), sideConfig(right, rightTitle)),
            "animationIds" to animationIds(),
            "colors" to mapOf(
                "checker-a" to if (dark) "#2b2d30" else "#ffffff",
                "checker-b" to if (dark) "#393b40" else "#e8e8e8",
                "text" to "#" + ColorUtil.toHex(UIUtil.getContextHelpForeground()),
                "border" to "#" + ColorUtil.toHex(JBColor.border()),
            ),
            "text" to mapOf(
                "missing" to LottieBundle.message("diff.preview.missing"),
                "missingAnimation" to LottieBundle.message("diff.preview.missing.animation", animation ?: ""),
                "difference" to LottieBundle.message("diff.preview.mode.difference"),
                "overlay" to LottieBundle.message("diff.preview.mode.overlay"),
            ),
        )
    }

    private fun sideConfig(side: LottieDiffSide?, title: String?) =
        mapOf("present" to (side != null), "kind" to if (side?.json == true) "json" else "lottie", "title" to title.orEmpty())

    /** Per side: null for JSON, the chosen animation's id, or false when the archive has no animation by that id. */
    private fun animationIds(): List<Any?> = listOf(left, right).map { side ->
        when {
            side == null || side.json -> null
            animation == null -> null
            animation in side.animationIds -> animation
            else -> false
        }
    }

    private fun onMessage(message: Map<String, Any?>) {
        when (message["type"]) {
            "loaded" -> {
                loaded = true
                lastFrame = (message["lastFrame"] as? Number)?.toDouble() ?: 0.0
                timeline.frameRate = (message["fps"] as? Number)?.toDouble() ?: 0.0
                timeline.lastFrame = lastFrame
                timeline.changesSamples = 0
                timeline.changes = if (message["comparable"] == true) emptyList() else null
                frame = frame.coerceAtMost(lastFrame)
                timeline.frame = frame
                updateStatus()
            }
            "frame" -> {
                frame = (message["frame"] as? Number)?.toDouble() ?: 0.0
                share = (message["share"] as? Number)?.toDouble()
                timeline.frame = frame
                updateStatus()
            }
            "playing" -> {
                playing = message["playing"] == true
                ActivityTracker.getInstance().inc()
            }
            "changes" -> {
                timeline.changesSamples = (message["samples"] as? Number)?.toInt() ?: 0
                timeline.changes = (message["shares"] as? List<*>)?.map { (it as? Number)?.toDouble() ?: 0.0 }
            }
            "key" -> PlaybackKeys.fromPage(
                message["key"] as? String,
                shift = message["shift"] == true,
                ctrl = message["ctrl"] == true,
                meta = message["meta"] == true,
                alt = message["alt"] == true,
            )?.takeIf { loaded && lastFrame > 0 }?.let(::onPlaybackKey)
            "error" -> statusLabel.text = LottieBundle.message("preview.error.render", message["message"] as? String ?: "")
        }
    }

    private fun updateStatus() {
        val parts = mutableListOf(LottieBundle.message("diff.preview.status.frame", Math.round(frame), Math.round(lastFrame)))
        share?.let {
            parts += if (it <= 0.0) LottieBundle.message("diff.preview.status.same")
            else LottieBundle.message("diff.preview.status.share", String.format(Locale.ROOT, "%.1f", it * 100))
        }
        statusLabel.text = parts.joinToString(" · ")
    }

    private fun seekTo(target: Double) {
        frame = target.coerceIn(0.0, lastFrame.coerceAtLeast(0.0))
        timeline.frame = frame
        browser.call("seek", frame)
    }

    private fun onPlaybackKey(key: PlaybackKey) {
        when (key) {
            PlaybackKey.TOGGLE -> browser.call("toggle")
            PlaybackKey.PREVIOUS -> seekTo(Math.round(frame) - 1.0)
            PlaybackKey.NEXT -> seekTo(Math.round(frame) + 1.0)
            PlaybackKey.BACK_10 -> seekTo(Math.round(frame) - 10.0)
            PlaybackKey.FORWARD_10 -> seekTo(Math.round(frame) + 10.0)
            PlaybackKey.FIRST -> seekTo(0.0)
            PlaybackKey.LAST -> seekTo(lastFrame)
            PlaybackKey.LOOP -> setLoop(!loop)
        }
    }

    private fun setLoop(value: Boolean) {
        loop = value
        browser.call("setLoop", value)
        ActivityTracker.getInstance().inc()
    }

    private fun setMode(value: Mode) {
        mode = value
        PropertiesComponent.getInstance().setValue(MODE_KEY, value.id, Mode.SIDE.id)
        browser.call("setMode", value.id)
    }

    private fun setAnimation(id: String) {
        animation = id
        loaded = false
        share = null
        timeline.changes = null
        statusLabel.text = LottieBundle.message("diff.preview.status.loading")
        browser.call("setAnimation", animationIds(), LottieBundle.message("diff.preview.missing.animation", id))
    }

    override fun getComponent(): JComponent = root
    override fun getPreferredFocusedComponent(): JComponent = timeline.component

    override fun init(): FrameDiffTool.ToolbarComponents = FrameDiffTool.ToolbarComponents().apply {
        toolbarActions = listOf<AnAction>(
            StepAction(stepKeys("action.frame.previous", PlaybackKey.PREVIOUS), AllIcons.Actions.Play_back) { Math.round(frame) - 1.0 },
            PlayPauseAction(),
            StepAction(stepKeys("action.frame.next", PlaybackKey.NEXT), AllIcons.Actions.Play_forward) { Math.round(frame) + 1.0 },
            LoopAction(),
            ModeAction(),
            AnimationAction(),
        )
        statusPanel = statusLabel
    }

    override fun dispose() {
        Disposer.dispose(disposable)
    }

    // ---- toolbar ------------------------------------------------------------------------------------------------------

    /** "Previous Frame (←)". */
    private fun stepKeys(key: String, vararg playbackKeys: PlaybackKey): String {
        val strokes = PlaybackKeys.strokes().filterValues { it in playbackKeys }.keys
        return LottieBundle.message("action.with.keys", LottieBundle.message(key), strokes.joinToString(", ") { KeymapUtil.getKeystrokeText(it) })
    }

    private inner class PlayPauseAction : DumbAwareAction(stepKeys("action.play", PlaybackKey.TOGGLE), null, LottieIcons.PLAY) {
        override fun getActionUpdateThread() = ActionUpdateThread.EDT
        override fun update(e: AnActionEvent) {
            e.presentation.icon = if (playing) AllIcons.Actions.Pause else LottieIcons.PLAY
            e.presentation.text = stepKeys(if (playing) "action.pause" else "action.play", PlaybackKey.TOGGLE)
            e.presentation.isEnabled = loaded && lastFrame > 0
        }

        override fun actionPerformed(e: AnActionEvent) = browser.call("toggle")
    }

    private inner class StepAction(text: String, icon: Icon, private val target: () -> Double) : DumbAwareAction(text, null, icon) {
        override fun getActionUpdateThread() = ActionUpdateThread.EDT
        override fun update(e: AnActionEvent) {
            e.presentation.isEnabled = loaded && lastFrame > 0
        }

        override fun actionPerformed(e: AnActionEvent) = seekTo(target())
    }

    private inner class LoopAction : DumbAwareToggleAction(stepKeys("action.loop", PlaybackKey.LOOP), null, AllIcons.Actions.Refresh) {
        override fun getActionUpdateThread() = ActionUpdateThread.EDT
        override fun isSelected(e: AnActionEvent) = loop
        override fun setSelected(e: AnActionEvent, state: Boolean) = setLoop(state)
    }

    /** A combo box listing [options] with the selected one as its text. */
    private abstract inner class ChoiceAction<T>(private val tooltip: String) : ComboBoxAction() {
        abstract fun options(): List<T>
        abstract fun selected(): T
        abstract fun label(option: T): String
        abstract fun select(option: T)
        open fun visible() = true
        open fun enabled() = true

        override fun getActionUpdateThread() = ActionUpdateThread.EDT

        override fun update(e: AnActionEvent) {
            e.presentation.isVisible = visible()
            e.presentation.isEnabled = enabled()
            e.presentation.text = label(selected())
            e.presentation.description = tooltip
        }

        override fun createPopupActionGroup(button: JComponent, dataContext: DataContext): DefaultActionGroup = DefaultActionGroup().apply {
            for (option in options()) {
                add(object : DumbAwareToggleAction(label(option)) {
                    override fun getActionUpdateThread() = ActionUpdateThread.EDT
                    override fun isSelected(e: AnActionEvent) = option == selected()
                    override fun setSelected(e: AnActionEvent, state: Boolean) {
                        if (option != selected()) select(option)
                    }
                })
            }
        }
    }

    private inner class ModeAction : ChoiceAction<Mode>(LottieBundle.message("diff.preview.mode")) {
        override fun options() = Mode.entries
        override fun selected() = mode
        override fun label(option: Mode) = LottieBundle.message(option.key)
        override fun select(option: Mode) = setMode(option)
        override fun enabled() = comparable
    }

    private inner class AnimationAction : ChoiceAction<String>(LottieBundle.message("diff.preview.animation")) {
        override fun options() = animations
        override fun selected() = animation ?: animations.firstOrNull().orEmpty()
        override fun label(option: String) = option
        override fun select(option: String) = setAnimation(option)
        override fun visible() = animations.size > 1
    }

    companion object {
        private const val MODE_KEY = "cz.xprees.lottie.diff.mode"

        private fun savedMode(): Mode {
            val id = PropertiesComponent.getInstance().getValue(MODE_KEY, Mode.SIDE.id)
            return Mode.entries.firstOrNull { it.id == id } ?: Mode.SIDE
        }
    }
}
