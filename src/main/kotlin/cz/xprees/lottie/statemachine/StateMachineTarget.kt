package cz.xprees.lottie.statemachine

import com.intellij.openapi.actionSystem.DataKey
import com.intellij.openapi.vfs.VirtualFile

/** A state machine of a `.lottie` file, as the State machine tab offers it to actions (such as opening it as a diagram). */
data class StateMachineTarget(val file: VirtualFile, val id: String) {
    companion object {
        val KEY: DataKey<StateMachineTarget> = DataKey.create("cz.xprees.lottie.stateMachine")
        /** The action, registered when the IDE has Diagrams, that opens the state machine as a diagram. */
        const val DIAGRAM_ACTION = "Lottie.StateMachine.ShowDiagram"
    }
}
