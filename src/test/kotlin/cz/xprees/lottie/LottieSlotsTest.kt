package cz.xprees.lottie

import cz.xprees.lottie.json.MiniJson
import cz.xprees.lottie.slots.LottieSlots
import cz.xprees.lottie.slots.SlotKind
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.Test
import java.awt.Color

class LottieSlotsTest {

    private val json = """
        {"v":"5.12.1","fr":30,"ip":0,"op":60,"w":100,"h":100,
         "slots":{
           "brand":{"p":{"a":0,"k":[1,0,0,1]}},
           "pulse":{"p":{"a":1,"k":[{"t":0,"s":[0,0,1]},{"t":30,"s":[1,1,1]}]}},
           "fade":{"p":{"a":0,"k":80}},
           "offset":{"p":{"a":0,"k":[10,20]}},
           "title":{"p":{"k":[{"t":0,"s":{"t":"Hello","f":"Inter","s":24}}]}},
           "logo":{"p":{"id":"img","w":64,"h":32,"u":"images/","p":"logo.png","e":0}},
           "spare":{"p":{"a":0,"k":[0.2,0.4,0.6]}}
         },
         "assets":[{"id":"img","w":64,"h":32,"u":"images/","p":"logo.png","sid":"logo"}],
         "layers":[{"ty":4,"shapes":[
           {"ty":"fl","c":{"a":0,"k":[1,0,0,1],"sid":"brand"},"o":{"a":0,"k":100,"sid":"fade"}},
           {"ty":"st","c":{"a":0,"k":[0,0,1],"sid":"pulse"}},
           {"ty":"fl","c":{"a":0,"k":[1,0,0,1],"sid":"brand"}}],
           "ks":{"p":{"a":0,"k":[10,20],"sid":"offset"}}},
          {"ty":5,"t":{"d":{"k":[{"t":0,"s":{"t":"Hello"}}],"sid":"title"}}}]}
    """.trimIndent()

    private val root = MiniJson.parse(json)

    @Test
    fun `reads the slots with their kind, value and uses`() {
        val slots = LottieSlots.list(root).associateBy { it.id }
        assertThat(slots.getValue("brand").let { Triple(it.kind, it.summary, it.uses) }).isEqualTo(Triple(SlotKind.COLOR, "#ff0000", 2))
        assertThat(slots.getValue("pulse").let { it.kind to it.animated }).isEqualTo(SlotKind.COLOR to true)
        assertThat(slots.getValue("fade").let { it.kind to it.summary }).isEqualTo(SlotKind.SCALAR to "80")
        assertThat(slots.getValue("offset").let { it.kind to it.summary }).isEqualTo(SlotKind.VECTOR to "10, 20")
        assertThat(slots.getValue("title").let { it.kind to it.summary }).isEqualTo(SlotKind.TEXT to "\"Hello\"")
        assertThat(slots.getValue("logo").let { it.kind to it.summary }).isEqualTo(SlotKind.IMAGE to "images/logo.png · 64×32")
        // an unused slot with a color-like value counts as a color
        assertThat(slots.getValue("spare").let { Triple(it.kind, it.uses, it.summary) }).isEqualTo(Triple(SlotKind.COLOR, 0, "#336699"))
    }

    @Test
    fun `computes edits that change only the slot values`() {
        val color = LottieSlots.setColor(root, "brand", Color(0x33, 0x66, 0xff))
        assertThat(color.single().text).isEqualTo("[0.2,0.4,1,1]")
        assertThat(LottieSlots.setColor(root, "spare", Color(255, 255, 255, 128)).single().text).isEqualTo("[1,1,1,0.502]")
        assertThat(LottieSlots.setScalar(root, "fade", 50.0).single().text).isEqualTo("50")
        assertThat(LottieSlots.setVector(root, "offset", listOf(1.5, 2.0)).single().text).isEqualTo("[1.5,2]")
        assertThatThrownBy { LottieSlots.setVector(root, "offset", listOf(1.0)) }.hasMessageContaining("holds 2 numbers")
        assertThatThrownBy { LottieSlots.setColor(root, "pulse", Color.RED) }.hasMessageContaining("no static color")
        val text = LottieSlots.setText(root, "title", "Hi\rthere")
        assertThat(text.single().path).isEqualTo(listOf("slots", "title", "p", "k", 0, "s", "t"))

        val copy = MiniJson.parse(json)
        LottieSlots.apply(copy, color + text + LottieSlots.setImage(copy, "logo", byteArrayOf(1, 2, 3), "image/png", 8, 4))
        val slots = LottieSlots.list(copy).associateBy { it.id }
        assertThat(slots.getValue("brand").summary).isEqualTo("#3366ff")
        assertThat(slots.getValue("title").value).isEqualTo("Hi\rthere")
        assertThat(slots.getValue("logo").summary).isEqualTo("embedded · 8×4")
        // the image keeps its id, the text its style
        assertThat(MiniJson.write(copy)).contains("\"id\":\"img\"").contains("\"f\":\"Inter\"")
    }
}
