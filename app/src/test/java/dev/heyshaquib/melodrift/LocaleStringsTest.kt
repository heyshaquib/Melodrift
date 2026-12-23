package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.ui.components.SUPPORTED_LANGUAGES
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every language the app offers must translate every key in both `app` and `sharedUi`
 * `values/strings.xml`. A missing key doesn't crash; it silently falls back to English mid-screen,
 * so this catches missing translations at test time.
 */
@RunWith(Parameterized::class)
class LocaleStringsTest(private val tag: String) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun locales(): List<String> = SUPPORTED_LANGUAGES.map { it.tag }.filter { it != "en" }

        private val resDir: File by lazy {
            val projectRoot = File(".").canonicalFile
            if (File(projectRoot, "app/src/main/res").exists()) {
                File(projectRoot, "app/src/main/res")
            } else {
                File(projectRoot, "src/main/res")
            }
        }

        private val sharedUiResDir: File by lazy {
            val cwd = File(".").canonicalFile
            val repoRoot = if (File(cwd, "sharedUi/src/commonMain/composeResources").exists()) {
                cwd
            } else {
                cwd.parentFile
            }
            File(repoRoot, "sharedUi/src/commonMain/composeResources")
        }

        private fun parse(file: File): Document =
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)

        /** Keys that need translating: `translatable="false"` entries are excluded. */
        private fun translatableKeys(doc: Document): Set<String> {
            val keys = mutableSetOf<String>()
            for (tagName in listOf("string", "plurals", "string-array")) {
                val nodes = doc.getElementsByTagName(tagName)
                for (i in 0 until nodes.length) {
                    val element = nodes.item(i) as Element
                    if (element.getAttribute("translatable") == "false") continue
                    val name = element.getAttribute("name")
                    if (name.isNotEmpty()) keys.add(name)
                }
            }
            return keys
        }

        private val baseKeys: Set<String> by lazy {
            translatableKeys(parse(File(resDir, "values/strings.xml")))
        }

        private val sharedUiBaseKeys: Set<String> by lazy {
            translatableKeys(parse(File(sharedUiResDir, "values/strings.xml")))
        }

        /**
         * App language tags are BCP-47 (`zh-CN` / `zh-TW`) while Android
         * resource directories use `-r` regions (`values-zh`, `values-zh-rTW`).
         * Mirrors what Android resolves at runtime: Simplified is the bare
         * `zh` catalogue, Traditional is `zh-rTW`.
         */
        internal fun tagToQualifier(tag: String): String = when (tag) {
            "zh-CN" -> "zh"
            "zh-TW" -> "zh-rTW"
            else -> tag
        }

        internal fun androidTagToQualifier(tag: String): String = when (tag) {
            "he" -> "iw"
            "id" -> "in"
            else -> tagToQualifier(tag)
        }
    }

    @Test
    fun strings_containsAllBaseKeys() {
        val qualifier = androidTagToQualifier(tag)
        val localeFile = File(resDir, "values-$qualifier/strings.xml")
        assertTrue("values-$qualifier/strings.xml must exist (for language tag $tag)", localeFile.exists())

        val missingKeys = baseKeys - translatableKeys(parse(localeFile))
        assertTrue(
            "values-$qualifier/strings.xml (language $tag) is missing ${missingKeys.size} keys from values/strings.xml: $missingKeys",
            missingKeys.isEmpty(),
        )
    }

    @Test
    fun sharedUiStrings_containsAllBaseKeys() {
        val qualifiers = when (val q = tagToQualifier(tag)) {
            "zh-rTW" -> listOf(q, "zh-rHK")
            else -> listOf(q)
        }
        for (qualifier in qualifiers) {
            val localeFile = File(sharedUiResDir, "values-$qualifier/strings.xml")
            assertTrue(
                "sharedUi values-$qualifier/strings.xml must exist (for language tag $tag)",
                localeFile.exists(),
            )
            val missingKeys = sharedUiBaseKeys - translatableKeys(parse(localeFile))
            assertTrue(
                "sharedUi values-$qualifier/strings.xml (language $tag) is missing ${missingKeys.size} keys from values/strings.xml: $missingKeys",
                missingKeys.isEmpty(),
            )
        }
    }
}
