package cz.xprees.lottie.statemachine

import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.StartupUiUtil
import com.intellij.util.ui.UIUtil
import cz.xprees.lottie.json.arr
import cz.xprees.lottie.json.obj
import cz.xprees.lottie.json.str
import java.awt.BasicStroke
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.CubicCurve2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import javax.swing.JComponent
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The states and transitions of a state machine, for drawing it as a graph. */
data class StateGraph(val initial: String?, val nodes: List<Node>, val edges: List<Edge>) {

    data class Node(val name: String, val type: String, val detail: String, val interactions: List<String>)

    data class Edge(val from: String, val to: String, val label: String)

    /** The column (distance from the initial state, unreachable states after the rest) and row of every state. */
    fun layout(): Map<String, Pair<Int, Int>> {
        val names = nodes.map { it.name }
        val next = edges.groupBy({ it.from }, { it.to })
        val column = LinkedHashMap<String, Int>()
        val queue = ArrayDeque<String>()
        // global states sit in front: their transitions apply from every state
        nodes.filter { it.type == "GlobalState" }.forEach { column[it.name] = 0; queue += it.name }
        val shift = if (column.isEmpty()) 0 else 1
        initial?.takeIf { it in names && it !in column }?.let { column[it] = shift; queue += it }
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            for (to in next[n].orEmpty()) if (to in names && to !in column) {
                column[to] = column.getValue(n) + 1
                queue += to
            }
        }
        val last = (column.values.maxOrNull() ?: -1) + 1
        names.filter { it !in column }.forEach { column[it] = last }
        val rows = HashMap<Int, Int>()
        return names.associateWith { n -> val c = column.getValue(n); c to rows.merge(c, 1, Int::plus)!! - 1 }
    }

    companion object {
        fun of(machine: StateMachine): StateGraph {
            val interactions = machine.interactions
            val nodes = machine.root["states"].arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { state ->
                val name = state["name"].str() ?: return@mapNotNull null
                val type = state["type"].str() ?: "PlaybackState"
                val detail = listOfNotNull(
                    state["animation"].str()?.takeIf { it.isNotEmpty() },
                    state["segment"].str()?.let { "▸ $it" },
                    if (state["loop"] == true) "loop" else null,
                ).joinToString(" · ")
                val mine = interactions.filter { it["stateName"].str() == name }.mapNotNull { it["type"].str() }
                Node(name, type, detail, mine)
            }
            val edges = machine.root["states"].arr().orEmpty().mapNotNull { it.obj() }.flatMap { state ->
                val from = state["name"].str() ?: return@flatMap emptyList()
                state["transitions"].arr().orEmpty().mapNotNull { it.obj() }.mapNotNull { t ->
                    val to = t["toState"].str() ?: return@mapNotNull null
                    Edge(from, to, t["guards"].arr().orEmpty().mapNotNull { it.obj() }.joinToString(" & ", transform = ::guardLabel))
                }
            }
            return StateGraph(machine.initial, nodes, edges)
        }

        private val OPERATORS = mapOf(
            "Equal" to "==", "NotEqual" to "!=", "GreaterThan" to ">", "GreaterThanOrEqual" to ">=", "LessThan" to "<", "LessThanOrEqual" to "<=",
        )

        fun guardLabel(guard: Map<String, Any?>): String {
            val input = guard["inputName"].str() ?: "?"
            if (guard["type"] == "Event") return "$input!"
            val op = OPERATORS[guard["conditionType"].str()] ?: "=="
            val value = guard["compareTo"].let { v -> if (v is String && !v.startsWith("$")) "\"$v\"" else StateMachinePanel.format(v) }
            return "$input $op $value"
        }
    }
}

/** Draws a [StateGraph]: states as boxes in columns, transitions as arrows with their guards, the current state highlighted. */
class StateMachineGraphComponent : JComponent() {

    private var graph = StateGraph(null, emptyList(), emptyList())
    private var current: String? = null
    private val boxes = LinkedHashMap<String, Rectangle>()

    init {
        isOpaque = true
        toolTipText = ""
        addMouseMotionListener(object : MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) = repaint()
        })
    }

    fun show(graph: StateGraph) {
        this.graph = graph
        relayout()
    }

    fun showCurrent(state: String?) {
        if (state == current) return
        current = state
        repaint()
    }

    private val boxWidth get() = JBUI.scale(150)
    private val boxHeight get() = JBUI.scale(46)
    private val gapX get() = JBUI.scale(90)
    private val gapY get() = JBUI.scale(34)
    private val margin get() = JBUI.scale(20)

    private fun relayout() {
        boxes.clear()
        for ((name, at) in graph.layout()) {
            val (c, r) = at
            boxes[name] = Rectangle(margin + c * (boxWidth + gapX), margin + r * (boxHeight + gapY), boxWidth, boxHeight)
        }
        val w = (boxes.values.maxOfOrNull { it.x + it.width } ?: 0) + margin
        val h = (boxes.values.maxOfOrNull { it.y + it.height } ?: 0) + margin + JBUI.scale(20)
        preferredSize = Dimension(w, h)
        revalidate()
        repaint()
    }

    override fun getToolTipText(event: MouseEvent): String? {
        val name = boxes.entries.firstOrNull { it.value.contains(event.point) }?.key ?: return null
        val node = graph.nodes.first { it.name == name }
        val out = graph.edges.filter { it.from == name }
        return buildString {
            append("<html><b>").append(esc(name)).append("</b> · ").append(node.type)
            if (node.detail.isNotEmpty()) append("<br>").append(esc(node.detail))
            out.forEach { append("<br>→ ").append(esc(it.to)); if (it.label.isNotEmpty()) append(" when ").append(esc(it.label)) }
            if (node.interactions.isNotEmpty()) append("<br>on ").append(esc(node.interactions.joinToString()))
            append("</html>")
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")

    override fun paintComponent(g0: Graphics) {
        val g = g0.create() as Graphics2D
        try {
            g.color = UIUtil.getPanelBackground()
            g.fillRect(0, 0, width, height)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            if (boxes.isEmpty()) {
                g.color = UIUtil.getContextHelpForeground()
                g.font = StartupUiUtil.labelFont
                g.drawString(cz.xprees.lottie.LottieBundle.message("sm.graph.empty"), margin, margin + g.fontMetrics.ascent)
                return
            }
            val small = StartupUiUtil.labelFont.deriveFont(StartupUiUtil.labelFont.size2D - 1f)
            // edges under the boxes
            val pairs = HashMap<Pair<String, String>, Int>()
            for (edge in graph.edges) {
                val a = boxes[edge.from] ?: continue
                val b = boxes[edge.to] ?: continue
                val k = pairs.merge(edge.from to edge.to, 1, Int::plus)!! - 1
                drawEdge(g, small, a, b, edge, k, edge.from == current)
            }
            for (node in graph.nodes) drawNode(g, small, node, boxes[node.name] ?: continue)
        } finally {
            g.dispose()
        }
    }

    private val accent = JBColor(0x3574F0, 0x548AF7)
    private val active = JBColor(0x208A3C, 0x5FB865)

    private fun drawNode(g: Graphics2D, small: java.awt.Font, node: StateGraph.Node, r: Rectangle) {
        val arc = JBUI.scale(10)
        val isCurrent = node.name == current
        val global = node.type == "GlobalState"
        g.color = if (isCurrent) JBColor(0xE6F4EA, 0x26392B) else JBColor(0xFFFFFF, 0x2B2D30)
        g.fillRoundRect(r.x, r.y, r.width, r.height, arc, arc)
        g.color = when {
            isCurrent -> active
            node.name == graph.initial -> accent
            else -> JBColor.border()
        }
        g.stroke = if (global) BasicStroke(JBUI.scale(1.5f), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, floatArrayOf(JBUI.scale(4f), JBUI.scale(3f)), 0f)
        else BasicStroke(JBUI.scale(if (isCurrent || node.name == graph.initial) 2f else 1f))
        g.drawRoundRect(r.x, r.y, r.width, r.height, arc, arc)
        if (node.name == graph.initial) {
            // an entry arrow into the initial state
            val y = r.y + r.height / 2
            g.stroke = BasicStroke(JBUI.scale(1.5f))
            g.color = accent
            g.fillOval(r.x - JBUI.scale(16), y - JBUI.scale(4), JBUI.scale(8), JBUI.scale(8))
            g.drawLine(r.x - JBUI.scale(8), y, r.x, y)
        }
        g.color = UIUtil.getLabelForeground()
        g.font = StartupUiUtil.labelFont.deriveFont(java.awt.Font.BOLD)
        val fm = g.fontMetrics
        g.drawString(clip(node.name, fm, r.width - JBUI.scale(12)), r.x + JBUI.scale(6), r.y + JBUI.scale(4) + fm.ascent)
        g.font = small
        g.color = UIUtil.getContextHelpForeground()
        val sub = if (global) "global" else node.detail.ifEmpty { node.type }
        g.drawString(clip(sub, g.fontMetrics, r.width - JBUI.scale(12)), r.x + JBUI.scale(6), r.y + r.height - JBUI.scale(7))
    }

    private fun drawEdge(g: Graphics2D, small: java.awt.Font, a: Rectangle, b: Rectangle, edge: StateGraph.Edge, index: Int, hot: Boolean) {
        g.color = if (hot) active else UIUtil.getContextHelpForeground()
        g.stroke = BasicStroke(JBUI.scale(if (hot) 1.6f else 1.1f))
        val bend = JBUI.scale(18) * index
        val start: Point2D
        val end: Point2D
        val c1: Point2D
        val c2: Point2D
        when {
            a == b -> {
                // a loop over the top of the box
                start = pt(a.x + a.width * 2 / 3, a.y)
                end = pt(a.x + a.width / 3, a.y)
                val up = JBUI.scale(30) + bend
                c1 = Point2D.Double(start.x + JBUI.scale(10), start.y - up)
                c2 = Point2D.Double(end.x - JBUI.scale(10), end.y - up)
            }
            b.x > a.x -> {
                start = pt(a.x + a.width, a.y + a.height / 2 - bend / 3)
                end = pt(b.x, b.y + b.height / 2 - bend / 3)
                val dx = (end.x - start.x) / 2
                c1 = Point2D.Double(start.x + dx, start.y - bend)
                c2 = Point2D.Double(end.x - dx, end.y - bend)
            }
            b.x < a.x -> {
                // back edges run under the boxes
                start = pt(a.x + a.width / 2, a.y + a.height)
                end = pt(b.x + b.width / 2, b.y + b.height)
                val down = JBUI.scale(28) + bend
                c1 = Point2D.Double(start.x, start.y + down)
                c2 = Point2D.Double(end.x, end.y + down)
            }
            else -> {
                // same column: around the right side
                val downwards = b.y > a.y
                start = pt(a.x + a.width, a.y + a.height / 2)
                end = pt(b.x + b.width, b.y + b.height / 2)
                val out = JBUI.scale(36) + bend
                c1 = Point2D.Double(start.x + out, start.y + if (downwards) 6.0 else -6.0)
                c2 = Point2D.Double(end.x + out, end.y)
            }
        }
        g.draw(CubicCurve2D.Double(start.x, start.y, c1.x, c1.y, c2.x, c2.y, end.x, end.y))
        arrow(g, c2, end)
        if (edge.label.isNotEmpty()) {
            // label at the curve's midpoint
            val mx = (start.x + 3 * c1.x + 3 * c2.x + end.x) / 8
            val my = (start.y + 3 * c1.y + 3 * c2.y + end.y) / 8
            g.font = small
            val fm = g.fontMetrics
            val text = clip(edge.label, fm, gapX + boxWidth / 2)
            val w = fm.stringWidth(text)
            val x = (mx - w / 2).toInt()
            val y = (my - JBUI.scale(3)).toInt()
            g.color = UIUtil.getPanelBackground()
            g.fillRect(x - 2, y - fm.ascent, w + 4, fm.height)
            g.color = if (hot) active else UIUtil.getLabelForeground()
            g.drawString(text, x, y)
        }
    }

    private fun pt(x: Int, y: Int) = Point2D.Double(x.toDouble(), y.toDouble())

    private fun arrow(g: Graphics2D, from: Point2D, to: Point2D) {
        val angle = atan2(to.y - from.y, to.x - from.x)
        val len = JBUI.scale(8).toDouble()
        val path = Path2D.Double().apply {
            moveTo(to.x, to.y)
            lineTo(to.x - len * cos(angle - 0.4), to.y - len * sin(angle - 0.4))
            lineTo(to.x - len * cos(angle + 0.4), to.y - len * sin(angle + 0.4))
            closePath()
        }
        g.fill(path)
    }

    private fun clip(s: String, fm: java.awt.FontMetrics, width: Int): String {
        if (fm.stringWidth(s) <= width) return s
        var t = s
        while (t.isNotEmpty() && fm.stringWidth("$t…") > width) t = t.dropLast(1)
        return "$t…"
    }
}
