package cz.xprees.lottie.diagram

import com.intellij.diagram.DiagramProvider
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.uml.core.actions.ShowDiagram
import cz.xprees.lottie.statemachine.StateMachineTarget

/** Opens the state machine of the State machine tab as a diagram (the IDE's Diagrams engine). */
class ShowStateMachineDiagramAction : ShowDiagram() {
    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null && e.getData(StateMachineTarget.KEY) != null
    }

    override fun getForcedProvider(): DiagramProvider<*>? = provider()
    override fun getForcedProvider(context: DataContext): DiagramProvider<*>? = provider()

    private fun provider() = DiagramProvider.findByID<Any>(StateMachineDiagramProvider.ID)
}
