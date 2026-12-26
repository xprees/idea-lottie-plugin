package cz.xprees.lottie

import com.intellij.diff.DiffContentFactory
import com.intellij.diff.contents.EmptyContent
import com.intellij.json.JsonFileType
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import cz.xprees.lottie.diff.LottieDiffSide
import cz.xprees.lottie.diff.LottieDiffSide.Kind
import cz.xprees.lottie.lang.DotLottieFileType
import cz.xprees.lottie.settings.LottieSettings
import org.assertj.core.api.Assertions.assertThat

class LottiePreviewDiffTest : BasePlatformTestCase() {

    private val factory get() = DiffContentFactory.getInstance()

    private fun file(name: String, bytes: ByteArray): VirtualFile {
        val file = myFixture.tempDirFixture.createFile(name)
        WriteAction.runAndWait<Exception> { file.setBinaryContent(bytes) }
        return file
    }

    fun `test dotLottie archives and Lottie JSON are recognized, other JSON is not`() {
        val archive = factory.create(project, file("a.lottie", TestData.bytes("interactive.lottie")))
        val json = factory.create(project, file("anim.json", TestData.bytes("sample.json")))
        val named = factory.create(project, file("anim.lottie.json", TestData.bytes("sample.json")))
        val other = factory.create(project, file("package.json", TestData.bytes("not-lottie.json")))
        assertThat(LottieDiffSide.kind(archive)).isEqualTo(Kind.DOTLOTTIE)
        assertThat(LottieDiffSide.kind(json)).isEqualTo(Kind.JSON)
        assertThat(LottieDiffSide.kind(named)).isEqualTo(Kind.JSON)
        assertThat(LottieDiffSide.kind(other)).isNull()
        assertThat(LottieDiffSide.kind(EmptyContent())).isNull()
    }

    fun `test VCS revisions are recognized by their own content`() {
        // a past revision of a text file is a document without a file; a past .lottie is binary content with a name
        val revision = factory.create(project, TestData.text("sample.json"), JsonFileType.INSTANCE)
        val otherRevision = factory.create(project, TestData.text("not-lottie.json"), JsonFileType.INSTANCE)
        val binary = factory.createBinary(project, TestData.bytes("interactive.lottie"), DotLottieFileType, "before.lottie")
        assertThat(LottieDiffSide.kind(revision)).isEqualTo(Kind.JSON)
        assertThat(LottieDiffSide.kind(otherRevision)).isNull()
        assertThat(LottieDiffSide.kind(binary)).isEqualTo(Kind.DOTLOTTIE)
    }

    fun `test sniffing can be turned off`() {
        val state = LottieSettings.getInstance().state
        val before = state.sniffJson
        try {
            state.sniffJson = false
            assertThat(LottieDiffSide.kind(factory.create(project, TestData.text("sample.json"), JsonFileType.INSTANCE))).isNull()
            assertThat(LottieDiffSide.kind(factory.create(project, file("x.lottie.json", TestData.bytes("sample.json"))))).isEqualTo(Kind.JSON)
        } finally {
            state.sniffJson = before
        }
    }

    fun `test the preview takes Lottie on both sides, an added or deleted file, and mixed formats`() {
        val archive = factory.create(project, file("a.lottie", TestData.bytes("interactive.lottie")))
        val json = factory.create(project, file("anim.json", TestData.bytes("sample.json")))
        val other = factory.create(project, file("package.json", TestData.bytes("not-lottie.json")))
        assertThat(LottieDiffSide.accepts(listOf(archive, archive))).isTrue()
        assertThat(LottieDiffSide.accepts(listOf(json, json))).isTrue()
        assertThat(LottieDiffSide.accepts(listOf(EmptyContent(), json))).isTrue()
        assertThat(LottieDiffSide.accepts(listOf(archive, json))).isTrue()
        assertThat(LottieDiffSide.accepts(listOf(archive, other))).isFalse()
        assertThat(LottieDiffSide.accepts(listOf(other, other))).isFalse()
        assertThat(LottieDiffSide.accepts(listOf(EmptyContent(), EmptyContent()))).isFalse()
        assertThat(LottieDiffSide.accepts(listOf(json))).isFalse()
    }

    fun `test a side carries its bytes and animations`() {
        val archive = LottieDiffSide.read(factory.create(project, file("a.lottie", TestData.bytes("interactive.lottie"))))!!
        assertThat(archive.json).isFalse()
        assertThat(archive.animationIds).containsExactly("sample")
        assertThat(archive.defaultAnimation).isEqualTo("sample")
        assertThat(archive.bytes).isEqualTo(TestData.bytes("interactive.lottie"))

        val text = TestData.text("sample.json")
        val json = LottieDiffSide.read(factory.create(project, text, JsonFileType.INSTANCE))!!
        assertThat(json.json).isTrue()
        assertThat(json.animationIds).isEmpty()
        assertThat(json.bytes.toString(Charsets.UTF_8)).isEqualTo(text)

        assertThat(LottieDiffSide.read(EmptyContent())).isNull()
    }
}
