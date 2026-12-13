package cz.xprees.lottie

import cz.xprees.lottie.statemachine.StateGraph
import cz.xprees.lottie.statemachine.StateMachine
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class StateGraphTest {

    private val machine = StateMachine.parse(
        """
        {"initial":"idle","inputs":[{"type":"Boolean","name":"on","value":false},{"type":"Event","name":"tap"}],
         "states":[
          {"name":"idle","type":"PlaybackState","animation":"a","segment":"rest","transitions":[
            {"type":"Transition","toState":"on","guards":[{"type":"Boolean","inputName":"on","conditionType":"Equal","compareTo":true}]},
            {"type":"Transition","toState":"pressed","guards":[{"type":"Event","inputName":"tap"}]}]},
          {"name":"on","type":"PlaybackState","loop":true,"transitions":[{"type":"Transition","toState":"idle"}]},
          {"name":"pressed","type":"PlaybackState"},
          {"name":"orphan","type":"PlaybackState"},
          {"name":"everywhere","type":"GlobalState","transitions":[{"type":"Transition","toState":"idle","guards":[{"type":"Numeric","inputName":"n","conditionType":"GreaterThan","compareTo":"${'$'}m"}]}]}
         ],
         "interactions":[{"type":"OnComplete","stateName":"pressed","actions":[]},{"type":"Click","actions":[]}]}
        """,
    )!!

    @Test
    fun `reads states, guards and interactions`() {
        val graph = StateGraph.of(machine)
        assertThat(graph.nodes.map { it.name }).containsExactly("idle", "on", "pressed", "orphan", "everywhere")
        assertThat(graph.nodes.first().detail).isEqualTo("a · ▸ rest")
        assertThat(graph.nodes.first { it.name == "on" }.detail).isEqualTo("loop")
        assertThat(graph.nodes.first { it.name == "pressed" }.interactions).containsExactly("OnComplete")
        assertThat(graph.edges.map { Triple(it.from, it.to, it.label) }).containsExactly(
            Triple("idle", "on", "on == true"),
            Triple("idle", "pressed", "tap!"),
            Triple("on", "idle", ""),
            Triple("everywhere", "idle", "n > ${'$'}m"),
        )
    }

    @Test
    fun `lays states out by distance from the initial state`() {
        val layout = StateGraph.of(machine).layout()
        // the global state comes first, then the initial state and what it leads to; unreachable states go last
        assertThat(layout["everywhere"]).isEqualTo(0 to 0)
        assertThat(layout["idle"]).isEqualTo(1 to 0)
        assertThat(layout["on"]).isEqualTo(2 to 0)
        assertThat(layout["pressed"]).isEqualTo(2 to 1)
        assertThat(layout["orphan"]).isEqualTo(3 to 0)
    }
}
