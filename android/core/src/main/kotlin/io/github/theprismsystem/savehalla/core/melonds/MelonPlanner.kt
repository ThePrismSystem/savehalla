package io.github.theprismsystem.savehalla.core.melonds

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.XmlText
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Places each game's saves as melonDS Android does (SramProvider, getSaveFileDirectory): beside the
 * game unless a save folder is chosen, `<game>.sav` or `<game>.srm`, and states beside the saves
 * when they share a folder.
 */
object MelonPlanner {
    private const val SRM_LAYOUT = "libretro"
    private const val SAVE_DIR = "save_dir"
    private const val ROM_DIR = "rom_dir"

    /** The games grouped by save folder; none when the chosen folder is one SaveHalla can't reach. */
    fun plan(
        definition: EmulatorDefinition,
        settings: String?,
        games: List<LocalGame>,
    ): CorePlan.Groups {
        val keys = checkNotNull(definition.melonSaves)
        val prefs = Prefs(settings)
        val chosen = prefs.text(keys.folderKey)?.takeUnless { prefs.flag(keys.besideGameKey, true) }
        val shared = chosen?.let { DocumentTree.toPath(it)?.trimEnd('/') }
        val layout = if (prefs.flag(keys.srmKey, false)) SRM_LAYOUT else definition.layout
        val location = (prefs.text(keys.stateLocationKey) ?: SAVE_DIR).lowercase()
        val statesWithSaves = location == SAVE_DIR || (location == ROM_DIR && chosen == null)
        val groups =
            if (chosen != null && shared == null) {
                emptyList()
            } else {
                games
                    .groupBy({ shared ?: it.path.substringBeforeLast('/') }, { it.path })
                    .map { (folder, paths) ->
                        val name = folder.substringAfterLast('/')
                        val states =
                            if (statesWithSaves) {
                                definition.states.map {
                                    it.copy(
                                        folder = name,
                                    )
                                }
                            } else {
                                emptyList()
                            }
                        CoreGroup(
                            definition.copy(layout = layout, states = states),
                            folder.substringBeforeLast('/'),
                            name,
                            paths.toSet(),
                        )
                    }
            }
        return CorePlan.Groups(groups, emptySet())
    }

    /** The preferences file's values by name; a missing or unreadable file has none. */
    private class Prefs(
        text: String?,
    ) {
        private val values: Map<String, Element> = text?.let(XmlText::parse)?.let(::byName).orEmpty()

        private fun byName(document: Document): Map<String, Element> {
            val nodes = document.documentElement.childNodes
            return (0 until nodes.length)
                .map(nodes::item)
                .filterIsInstance<Element>()
                .associateBy { it.getAttribute("name") }
        }

        fun flag(
            key: String,
            default: Boolean,
        ): Boolean = values[key]?.getAttribute("value")?.toBooleanStrictOrNull() ?: default

        /** A string's text, or the first value of a string set. */
        fun text(key: String): String? {
            val element = values[key] ?: return null
            val value =
                if (element.tagName == "set") {
                    element.getElementsByTagName("string").item(0)?.textContent
                } else {
                    element.textContent
                }
            return value?.trim()?.ifEmpty { null }
        }
    }
}
