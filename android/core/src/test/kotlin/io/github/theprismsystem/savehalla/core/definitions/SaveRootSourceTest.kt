package io.github.theprismsystem.savehalla.core.definitions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SaveRootSourceTest {
    @Test
    fun conditionOnATextPreference() {
        val source =
            SaveRootSource("prefs.xml", SourceFormat.PREFS_XML, "root", PreferenceCondition("mode", "custom"))
        val prefs = "<map><string name=\"root\">/storage/x</string><string name=\"mode\">custom</string></map>"
        assertEquals("/storage/x", source.read(prefs))
    }

    @Test
    fun conditionOnATextPreferenceThatDiffers() {
        val source =
            SaveRootSource("prefs.xml", SourceFormat.PREFS_XML, "root", PreferenceCondition("mode", "custom"))
        val prefs = "<map><string name=\"root\">/storage/x</string><string name=\"mode\">default</string></map>"
        assertNull(source.read(prefs))
    }
}
