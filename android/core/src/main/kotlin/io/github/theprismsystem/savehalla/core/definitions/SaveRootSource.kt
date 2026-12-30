package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SourceFormat {
    /** An Android shared preferences file. The value is the `<string>` named by the key. */
    @SerialName("prefs-xml")
    PREFS_XML,

    /** A text file whose first line is the value. */
    @SerialName("text")
    TEXT,

    /** An INI file. A save root is [SaveRootSource.key] in its section. Game folders take every key that matches. */
    @SerialName("ini")
    INI,

    /** A TOML file: [SaveRootSource.key] in its table, a string in double or single quotes. */
    @SerialName("toml")
    TOML,

    /** An XML file listing values as elements, used for game folders. */
    @SerialName("xml-list")
    XML_LIST,

    /** A YAML file whose top-level `key: value` line holds the value. */
    @SerialName("yaml-key")
    YAML_KEY,

    /** An Android shared preferences file whose `<string>` under the key is a JSON list, used for game folders. */
    @SerialName("prefs-json-list")
    PREFS_JSON_LIST,

    /** An Android shared preferences file whose string set under the key holds the values, used for game folders. */
    @SerialName("prefs-set")
    PREFS_SET,
}

/**
 * A file of the emulator's ([file] is a [PathTemplate]) that names its save root, or the folder
 * that holds it in [subfolder]. With [onlyIf], a prefs-xml value counts only while another
 * preference says it's in use. An emulator can keep a custom folder's path after switching back to
 * its default one.
 */
@Serializable
data class SaveRootSource(
    val file: String,
    val format: SourceFormat,
    val key: String? = null,
    val onlyIf: PreferenceCondition? = null,
    val subfolder: String? = null,
    /** For an INI file, the section [key] is in. */
    val section: String? = null,
    /** A fixed save root, a [PathTemplate], in place of a value read from the file: the one [onlyIf] stands for. */
    val folder: String? = null,
    /**
     * A chosen folder with this name, in any case, is used as the folder of that name in the save root. PPSSPP
     * compares the whole path below the volume of a folder from Android's picker, and the last name in a plain path.
     */
    val ownFolder: String? = null,
) {
    init {
        // A definition that can't work fails when it's loaded, not at an emulator's first sync.
        require(format !in GAME_FOLDERS_ONLY) {
            "$format names game folders, not a save root"
        }
        require(key != null || format == SourceFormat.TEXT || folder != null) { "A $format source needs a key" }
        require(folder == null || (format == SourceFormat.PREFS_XML && onlyIf != null)) {
            "A fixed folder needs the preference it stands for"
        }
        require(onlyIf == null || format == SourceFormat.PREFS_XML) { "A $format source has no preferences to check" }
        require(section == null || format in SECTIONED) { "A $format source has no section" }
    }

    /**
     * The save root as a path: the folder [text] names, below [base] when it's relative, and [subfolder] under
     * it. A link SaveHalla can't follow throws.
     */
    fun rootFrom(
        text: String,
        base: String? = null,
    ): String? {
        val value = read(text)
        val folder =
            value?.let { DocumentTree.settingPath(it) ?: base?.let { dir -> "$dir/${it.removePrefix("./")}" } }
                ?: return null
        val path = folder.trimEnd('/')
        val name = DocumentTree.belowVolume(value) ?: path.substringAfterLast('/')
        return when {
            ownFolder != null && name.equals(ownFolder, ignoreCase = true) -> path.substringBeforeLast('/')
            subfolder == null -> folder
            else -> "$folder/$subfolder"
        }
    }

    /** The save root the file's [text] names: a path or a document tree link, or null. */
    fun read(text: String): String? =
        when (format) {
            SourceFormat.TEXT -> text.lineSequence().firstOrNull()?.trim()
            SourceFormat.YAML_KEY -> yamlValue(text)
            SourceFormat.INI -> iniValue(text)?.removeSurrounding("\"")
            SourceFormat.TOML -> iniValue(text)?.let(::tomlString)
            SourceFormat.XML_LIST, SourceFormat.PREFS_JSON_LIST, SourceFormat.PREFS_SET ->
                error("$format names game folders, not a save root")
            SourceFormat.PREFS_XML ->
                PrefsXml(text).let { prefs ->
                    (folder ?: prefs.text(requireNotNull(key) { "prefs-xml needs a key" }))
                        ?.takeIf { onlyIf == null || prefs.value(onlyIf.key) == onlyIf.value }
                }
        }?.ifEmpty { null }

    /** [key]'s value in [section], as written. */
    private fun iniValue(text: String): String? {
        val name = requireNotNull(key) { "An INI save root needs a key" }
        return IniFile
            .entries(text)
            .firstOrNull { it.isIn(section) && it.key.equals(name, ignoreCase = true) }
            ?.value
    }

    /** A TOML string in double or single quotes, without a comment after it, which XenDroid's default config has. */
    private fun tomlString(value: String): String? {
        val quote = value.firstOrNull()?.takeIf { it == '"' || it == '\'' } ?: return value.substringBefore('#').trim()
        val end = value.indexOf(quote, 1)
        return if (end < 0) null else value.substring(1, end)
    }

    private fun yamlValue(text: String): String? {
        val name = requireNotNull(key) { "yaml-key needs a key" }
        return text
            .lineSequence()
            .firstOrNull { it.startsWith("$name:") }
            ?.substringAfter(':')
            ?.trim()
            ?.removeSurrounding("\"")
            ?.removeSurrounding("'")
            ?.trimEnd('/')
    }

    internal companion object {
        /** The formats whose keys sit in sections. */
        val SECTIONED = setOf(SourceFormat.INI, SourceFormat.TOML)

        private val GAME_FOLDERS_ONLY =
            setOf(SourceFormat.XML_LIST, SourceFormat.PREFS_JSON_LIST, SourceFormat.PREFS_SET)
    }
}

/** The preference [name] in a shared preferences file's [text], of any type, as [value] reads it. */
internal fun preferenceValue(
    text: String,
    name: String,
): String? = PrefsXml(text).value(name)

/** The string preferences in [text] whose names start with [prefix], by the rest of the name. */
internal fun preferencesFrom(
    text: String,
    prefix: String,
): Map<String, String> = PrefsXml(text).withPrefix(prefix)

/** The preference [key] must hold [value]. */
@Serializable
data class PreferenceCondition(
    val key: String,
    val value: String,
)
