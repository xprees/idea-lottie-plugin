package cz.xprees.lottie

import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.dotlottie.DotLottieWriter
import cz.xprees.lottie.palette.LottieColor
import cz.xprees.lottie.themes.DotLottieThemes
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.Test

class DotLottieThemesTest {

    private val themed = TestData.bytes("themed.lottie")

    private fun apply(bytes: ByteArray, edit: (DotLottieArchive) -> Map<String, ByteArray?>): ByteArray = DotLottieWriter.replace(bytes, edit(DotLottieArchive.read(bytes)))

    private fun themes(bytes: ByteArray) = DotLottieThemes.list(DotLottieArchive.read(bytes))

    @Test
    fun `lists themes with their rules`() {
        val dark = themes(themed).single()
        assertThat(dark.id).isEqualTo("dark")
        assertThat(dark.label).isEqualTo("Dark")
        assertThat(dark.rules).hasSize(1)
        assertThat(dark.rules.single().type).isEqualTo("Color")
        // the recolored color is keyframed (it was in the animation)
        assertThat(dark.rules.single().animated).isTrue()
        assertThat(dark.rules.single().summary).endsWith("(animated)")
        assertThat(dark.rules.single().color).isNotNull()
    }

    @Test
    fun `adds an empty theme or a copy`() {
        val withLight = apply(themed) { DotLottieThemes.create(it, "light", "Light") }
        assertThat(themes(withLight).map { it.id }).containsExactly("dark", "light")
        assertThat(themes(withLight).last().rules).isEmpty()
        val copy = apply(withLight) { DotLottieThemes.create(it, DotLottieThemes.idFor(it, "Dark"), "Dark copy", copyOf = "dark") }
        assertThat(themes(copy).map { it.id }).containsExactly("dark", "light", "Dark-2")
        assertThat(themes(copy).last().rules).hasSize(1)
        assertThatThrownBy { DotLottieThemes.create(DotLottieArchive.read(copy), "light", null) }.hasMessageContaining("exists")
        assertThat(DotLottieThemes.idFor(DotLottieArchive.read(copy), "Brand blue!")).isEqualTo("Brand_blue")
    }

    @Test
    fun `renames a theme everywhere it is referenced`() {
        // an animation that starts with the theme and a state machine that sets it
        val machine = DotLottieArchive.read(themed).stateMachineText("toggle")!!
            .replace("\"type\": \"FireCustomEvent\"", "\"type\": \"SetTheme\", \"value\": \"dark\" }, { \"type\": \"FireCustomEvent\"")
        val manifest = DotLottieArchive.read(themed).bytes("manifest.json")!!.toString(Charsets.UTF_8)
            .replace("\"id\": \"sample\"", "\"id\": \"sample\", \"initialTheme\": \"dark\", \"themes\": [\"dark\"]")
        val bytes = DotLottieWriter.replace(themed, mapOf("s/toggle.json" to machine.toByteArray(), "manifest.json" to manifest.toByteArray()))
        val renamed = apply(bytes) { DotLottieThemes.rename(it, "dark", "night", "Night") }
        val archive = DotLottieArchive.read(renamed)
        assertThat(archive.themeText("dark")).isNull()
        assertThat(archive.themeText("night")).isNotNull()
        assertThat(archive.manifest.themes.map { it.id to it.name }).containsExactly("night" to "Night")
        assertThat(archive.manifest.animations.single().initialTheme).isEqualTo("night")
        assertThat(archive.manifest.animations.single().themes).containsExactly("night")
        assertThat(archive.stateMachineText("toggle")).contains("\"value\": \"night\"").doesNotContain("\"value\": \"dark\"")
        // only the display name
        val retitled = apply(themed) { DotLottieThemes.rename(it, "dark", "dark", "Midnight") }
        assertThat(DotLottieArchive.read(retitled).manifest.themes.single().name).isEqualTo("Midnight")
    }

    @Test
    fun `deletes a theme and the animations' references`() {
        val manifest = DotLottieArchive.read(themed).bytes("manifest.json")!!.toString(Charsets.UTF_8)
            .replace("\"id\": \"sample\"", "\"id\": \"sample\", \"initialTheme\": \"dark\", \"themes\": [\"dark\"]")
        val bytes = DotLottieWriter.replace(themed, mapOf("manifest.json" to manifest.toByteArray()))
        val archive = DotLottieArchive.read(apply(bytes) { DotLottieThemes.delete(it, "dark") })
        assertThat(archive.themeText("dark")).isNull()
        assertThat(archive.manifest.themes).isEmpty()
        assertThat(archive.manifest.animations.single().initialTheme).isNull()
        assertThat(archive.manifest.animations.single().themes).isEmpty()
        assertThat(DotLottieThemes.list(archive)).isEmpty()
    }

    @Test
    fun `changing a keyframed color keeps the animation`() {
        val rule = themes(themed).single().rules.single()
        val from = rule.color!!
        val changed = apply(themed) { DotLottieThemes.setRuleColor(it, "dark", 0, from, LottieColor(0.0, 0.4, 1.0)) }
        val after = themes(changed).single().rules.single()
        assertThat(after.animated).isTrue()
        assertThat(after.keyframeColors.map { it.hex }).contains("#0066ff").doesNotContain(from.hex)
        assertThat(after.keyframeColors.size).isEqualTo(rule.keyframeColors.size)
    }

    @Test
    fun `changes and removes rules`() {
        val blue = LottieColor(0.0, 0.4, 1.0)
        val changed = apply(themed) { DotLottieThemes.setRuleValue(it, "dark", 0, DotLottieThemes.colorValue(blue)) }
        val rule = themes(changed).single().rules.single()
        assertThat(rule.animated).isFalse()
        assertThat(rule.summary).isEqualTo("#0066ff")
        val removed = apply(changed) { DotLottieThemes.removeRule(it, "dark", 0) }
        assertThat(themes(removed).single().rules).isEmpty()
        // themes of a file that the manifest doesn't list still show
        val unlisted = DotLottieWriter.replace(themed, mapOf("t/extra.json" to "{\"rules\":[]}".toByteArray()))
        assertThat(themes(unlisted).map { it.id to it.listed }).containsExactly("dark" to true, "extra" to false)
    }
}
