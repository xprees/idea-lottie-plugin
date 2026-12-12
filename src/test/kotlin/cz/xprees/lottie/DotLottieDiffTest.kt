package cz.xprees.lottie

import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffContext
import com.intellij.diff.contents.EmptyContent
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import cz.xprees.lottie.diff.DotLottieDiffTool
import cz.xprees.lottie.diff.DotLottieText
import cz.xprees.lottie.dotlottie.DotLottieArchive
import cz.xprees.lottie.dotlottie.DotLottieWriter
import org.assertj.core.api.Assertions.assertThat

class DotLottieDiffTest : BasePlatformTestCase() {

    private val interactive get() = TestData.bytes("interactive.lottie")

    private fun renamed(): ByteArray {
        val machine = DotLottieArchive.read(interactive).stateMachineText("toggle")!!.replace("\"isOn\"", "\"enabled\"")
        return DotLottieWriter.replace(interactive, mapOf("s/toggle.json" to machine.toByteArray(), "t/dark.json" to "{\"rules\":[]}".toByteArray()))
    }

    fun `test an archive renders as readable sections`() {
        val text = DotLottieText.render(interactive)
        assertThat(text.lines().first()).isEqualTo("// manifest.json · Manifest · dotLottie 2")
        assertThat(text).contains("// a/sample.json · Animation", "// s/toggle.json · State machine", "\"isOn\"")
        // pretty-printed: one property per line
        assertThat(text.lines().size).isGreaterThan(100)
        assertThat(DotLottieText.render(null)).isEmpty()
        assertThat(DotLottieText.render("nope".toByteArray())).startsWith("// Not a readable dotLottie archive")
        // binary entries are one line with size and hash
        assertThat(DotLottieText.render(TestData.bytes("v1.lottie")).lines()).anySatisfy { assertThat(it).matches("// images/img_0\\.png · Image · \\d+ B · sha256 [0-9a-f]{12}") }
    }

    fun `test the summary lists added, removed and changed entries`() {
        val summary = DotLottieText.summary(interactive, renamed())
        assertThat(summary.changed).containsExactly("s/toggle.json")
        assertThat(summary.added).containsExactly("t/dark.json")
        assertThat(summary.removed).isEmpty()
        assertThat(DotLottieText.summary(renamed(), interactive).removed).containsExactly("t/dark.json")
        // repacking the same content is no change
        assertThat(DotLottieText.summary(interactive, DotLottieWriter.replace(interactive, emptyMap())).isEmpty).isTrue()
        assertThat(DotLottieText.summary(null, interactive).added).contains("manifest.json", "a/sample.json")
    }

    private fun file(name: String, bytes: ByteArray): VirtualFile {
        val file = myFixture.tempDirFixture.createFile(name)
        WriteAction.runAndWait<Exception> { file.setBinaryContent(bytes) }
        return file
    }

    fun `test the diff tool takes dotLottie diffs only`() {
        val factory = DiffContentFactory.getInstance()
        val before = factory.create(project, file("before.lottie", interactive))
        val after = factory.create(project, file("after.lottie", renamed()))
        val json = factory.create(project, file("a.json", TestData.bytes("sample.json")))
        val tool = DotLottieDiffTool()
        val context = object : DiffContext() {
            override fun getProject() = this@DotLottieDiffTest.project
            override fun isWindowFocused() = true
            override fun isFocusedInWindow() = true
            override fun requestFocusInWindow() {}
        }
        assertThat(tool.canShow(context, SimpleDiffRequest("t", before, after, "a", "b"))).isTrue()
        // a new or deleted file
        assertThat(tool.canShow(context, SimpleDiffRequest("t", EmptyContent(), after, "a", "b"))).isTrue()
        assertThat(tool.canShow(context, SimpleDiffRequest("t", json, json, "a", "b"))).isFalse()
        assertThat(tool.canShow(context, SimpleDiffRequest("t", before, json, "a", "b"))).isFalse()
        // a VCS revision arrives as binary content with only bytes and a name
        val revision = factory.createBinary(project, interactive, cz.xprees.lottie.lang.DotLottieFileType, "before.lottie")
        assertThat(tool.canShow(context, SimpleDiffRequest("t", revision, after, "HEAD", "Local"))).isTrue()

        val viewer = tool.createComponent(context, SimpleDiffRequest("t", before, after, "a", "b"))
        try {
            viewer.init()
            fun labels(c: java.awt.Container): List<String> = c.components.flatMap { (if (it is javax.swing.JLabel) listOf(it.text) else emptyList()) + ((it as? java.awt.Container)?.let(::labels) ?: emptyList()) }
            assertThat(labels(viewer.component as java.awt.Container)).anySatisfy { assertThat(it).contains("Changed: s/toggle.json").contains("Added: t/dark.json") }
        } finally {
            Disposer.dispose(viewer)
        }
    }
}
