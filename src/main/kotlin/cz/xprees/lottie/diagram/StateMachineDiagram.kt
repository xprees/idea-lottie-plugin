package cz.xprees.lottie.diagram

import com.intellij.diagram.AbstractDiagramElementManager
import com.intellij.diagram.BaseDiagramProvider
import com.intellij.diagram.DiagramDataModel
import com.intellij.diagram.DiagramEdge
import com.intellij.diagram.DiagramEdgeBase
import com.intellij.diagram.DiagramElementManager
import com.intellij.diagram.DiagramNode
import com.intellij.diagram.DiagramNodeBase
import com.intellij.diagram.DiagramPresentationModel
import com.intellij.diagram.DiagramRelationshipInfo
import com.intellij.diagram.DiagramRelationshipInfoAdapter
import com.intellij.diagram.DiagramVfsResolver
import com.intellij.diagram.presentation.DiagramLineType
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.ModificationTracker
import com.intellij.openapi.util.SimpleModificationTracker
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.ui.SimpleColoredText
import com.intellij.ui.SimpleTextAttributes
import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.statemachine.StateGraph
import cz.xprees.lottie.statemachine.StateMachine
import cz.xprees.lottie.statemachine.StateMachineTarget
import javax.swing.Icon

/** A state machine of a `.lottie` file ([state] null) or one of its states, as an element of the Diagrams engine. */
data class LottieStateElement(val url: String, val machine: String, val state: String?) {
    val fqn get() = "$url#$machine" + (state?.let { "#$it" } ?: "")

    fun file(): VirtualFile? = VirtualFileManager.getInstance().findFileByUrl(url)

    fun graph(): StateGraph? {
        val text = file()?.let { runCatching { DotLottieArchive.read(it.contentsToByteArray()) }.getOrNull() }?.stateMachineText(machine) ?: return null
        return StateMachine.parse(text)?.let(StateGraph::of)
    }

    companion object {
        fun parse(fqn: String): LottieStateElement? {
            val parts = fqn.split('#')
            return when (parts.size) {
                2 -> LottieStateElement(parts[0], parts[1], null)
                3 -> LottieStateElement(parts[0], parts[1], parts[2])
                else -> null
            }
        }
    }
}

/** Shows dotLottie state machines with the IDE's Diagrams engine (layouts, zoom, export); registered only where Diagrams is installed. */
class StateMachineDiagramProvider : BaseDiagramProvider<LottieStateElement>() {

    private val elements = StateElementManager().also { it.setUmlProvider(this) }

    override fun getID() = ID
    override fun getPresentableName() = "dotLottie State Machine"
    override fun getElementManager(): DiagramElementManager<LottieStateElement> = elements
    override fun getVfsResolver(): DiagramVfsResolver<LottieStateElement> = Resolver

    override fun createDataModel(project: Project, element: LottieStateElement?, file: VirtualFile?, presentation: DiagramPresentationModel): DiagramDataModel<LottieStateElement> =
        StateMachineDataModel(project, this, element?.copy(state = null))

    private object Resolver : DiagramVfsResolver<LottieStateElement> {
        override fun getQualifiedName(element: LottieStateElement?) = element?.fqn
        override fun resolveElementByFQN(fqn: String, project: Project) = LottieStateElement.parse(fqn)
    }

    companion object {
        const val ID = "LottieStateMachine"

        /** A transition: a solid arrow, labeled with its guards. */
        fun transition(label: String): DiagramRelationshipInfo = DiagramRelationshipInfoAdapter(
            "transition", DiagramLineType.SOLID, 1, DiagramRelationshipInfo.NONE, DiagramRelationshipInfo.STANDARD, label, "", "", "", "", "",
        )
    }
}

private class StateElementManager : AbstractDiagramElementManager<LottieStateElement>() {
    override fun findInDataContext(context: DataContext): LottieStateElement? =
        context.getData(StateMachineTarget.KEY)?.let { LottieStateElement(it.file.url, it.id, null) }

    override fun findElementsInDataContext(context: DataContext): Collection<LottieStateElement> = listOfNotNull(findInDataContext(context))

    // the machine itself seeds the diagram, its states are the nodes
    override fun isAcceptableAsNode(element: Any?) = element is LottieStateElement

    override fun getElementTitle(element: LottieStateElement) = element.state ?: element.machine

    override fun getNodeTooltip(element: LottieStateElement): String? = element.state

    override fun getNodeItems(parent: LottieStateElement?): Array<Any> = EMPTY_ARRAY

}

private class StateNode(val element: LottieStateElement, val node: StateGraph.Node, val initial: Boolean, provider: StateMachineDiagramProvider) :
    DiagramNodeBase<LottieStateElement>(provider) {
    override fun getIdentifyingElement() = element
    override fun getIcon(): Icon = when {
        node.type == "GlobalState" -> AllIcons.Nodes.Static
        initial -> AllIcons.Actions.Execute
        else -> AllIcons.Nodes.Tag
    }
    override fun getTooltip() = buildString {
        append(node.name).append(" · ").append(node.type)
        if (node.detail.isNotEmpty()) append("\n").append(node.detail)
        if (node.interactions.isNotEmpty()) append("\non ").append(node.interactions.joinToString())
    }
    override fun computePresentableTitle(): SimpleColoredText = SimpleColoredText(node.name, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES).apply {
        if (node.detail.isNotEmpty()) append("  ${node.detail}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
    }
}

private class TransitionEdge(from: StateNode, to: StateNode, label: String) : DiagramEdgeBase<LottieStateElement>(
    from, to,
    StateMachineDiagramProvider.transition(label),
) {
    private val label = label
    override fun getName() = label
}

private class StateMachineDataModel(project: Project, private val provider: StateMachineDiagramProvider, private val root: LottieStateElement?) :
    DiagramDataModel<LottieStateElement>(project, provider) {

    private val tracker = SimpleModificationTracker()
    private var nodes: List<StateNode> = emptyList()
    private var edges: List<TransitionEdge> = emptyList()

    init {
        refresh()
    }

    override fun refreshDataModel() = refresh()

    private fun refresh() {
        val graph = root?.graph()
        if (graph == null) {
            nodes = emptyList()
            edges = emptyList()
        } else {
            nodes = graph.nodes.map { StateNode(root.copy(state = it.name), it, it.name == graph.initial, provider) }
            val byName = nodes.associateBy { it.node.name }
            edges = graph.edges.mapNotNull { e -> TransitionEdge(byName[e.from] ?: return@mapNotNull null, byName[e.to] ?: return@mapNotNull null, e.label) }
        }
        tracker.incModificationCount()
    }

    override fun getNodes(): Collection<DiagramNode<LottieStateElement>> = nodes
    override fun getEdges(): Collection<DiagramEdge<LottieStateElement>> = edges
    override fun getNodeName(node: DiagramNode<LottieStateElement>) = node.identifyingElement.state ?: ""
    override fun addElement(element: LottieStateElement?): DiagramNode<LottieStateElement>? = null
    override fun getModificationTracker(): ModificationTracker = tracker
    override fun dispose() {}
}
