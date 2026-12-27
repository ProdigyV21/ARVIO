package com.arflix.tv.util

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.arflix.tv.R
import com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualNotice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "de")
@ConscryptMode(ConscryptMode.Mode.OFF)
class AppTextTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        AppText.setLanguage(null)
        context.getSharedPreferences("app_locale", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `a message follows the app and not the device`() {
        assertEquals("Zusammenführen", context.appString(R.string.bi_merge))

        AppText.setLanguage("nl-NL")
        assertEquals("Samenvoegen", context.appString(R.string.bi_merge))
        assertEquals("Poging 1 van 3: x", context.appString(R.string.live_fail_attempt, 1, 3, "x"))

        AppText.setLanguage("en-US")
        assertEquals("Merge", context.appString(R.string.bi_merge))
    }

    @Test
    fun `player notices outside Compose are translated`() {
        AppText.init(context)
        val notice = BilingualNotice(BilingualNotice.Kind.AI_FORCED, "X")

        AppText.setLanguage("zh-CN")
        assertEquals("AI 翻译模式：正在翻译为X", notice.message())
        AppText.setLanguage("nl-NL")
        assertEquals("AI-vertaling: vertaalt naar X", notice.message())
    }

    @Test
    fun `the saved language counts before the first screen`() {
        context.getSharedPreferences("app_locale", Context.MODE_PRIVATE).edit().putString("locale_tag", "fr-FR").commit()

        assertEquals("Fusionner", context.appString(R.string.bi_merge))
    }

    @Test
    fun `the English text in the code equals the resource`() {
        val english = File("src/main/res/values").listFiles().orEmpty().filter { it.extension == "xml" }.flatMap { file ->
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            (0 until nodes.length).map { nodes.item(it) }
                .map { it.attributes.getNamedItem("name").nodeValue to it.textContent.replace(Regex("""\\(['"])"""), "$1") }
        }.toMap()
        val call = Regex("""uiText\("((?:[^"\\]|\\.)*)", R\.string\.(\w+)""")
        val used = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .flatMap { call.findAll(it.readText()) }
            .map { it.groupValues[2] to it.groupValues[1].replace("\\$", "$").replace("\\\"", "\"") }
            .toList()

        assertTrue(used.size > 50)
        assertEquals(emptyList<Pair<String, String>>(), used.filter { (id, text) -> english[id] != text })
    }
}
