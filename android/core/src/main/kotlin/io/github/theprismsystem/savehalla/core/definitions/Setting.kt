package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.w3c.dom.Element
import java.io.IOException

@Serializable
enum class SettingFormat {
    /** A text file whose first line is the value. */
    @SerialName("text")
    TEXT,

    /** [Setting.key], or each key that matches [Setting.keyPattern], in a section of an INI file. */
    @SerialName("ini")
    INI,

    /** A TOML file: [Setting.key] in its table, a string in double or single quotes. */
    @SerialName("toml")
    TOML,

    /** A YAML file whose top-level `key: value` line holds the value. */
    @SerialName("yaml")
    YAML,

    /** An XML file with a value in every [Setting.element], a path such as `GamePaths/Entry`. */
    @SerialName("xml")
    XML,

    /**
     * An Android preference of any type, a string set having several values. With a section, its name is
     * `<section>/<key>`, as DuckStation and NetherSX2 keep their INI settings.
     */
    @SerialName("prefs")
    PREFS,

    /** An Android preference whose string is a JSON list. */
    @SerialName("prefs-list")
    PREFS_LIST,

    /** A field of an Android preference, named by the section, whose string is a JSON object. ARMSX2's are so. */
    @SerialName("prefs-object")
    PREFS_OBJECT,
}

/** A setting of an emulator's, in [file] (a [PathTemplate]). What its value means is up to who reads it. */
@Serializable
data class Setting(
    val file: String,
    val format: SettingFormat,
    val key: String? = null,
    val section: String? = null,
    val keyPattern: String? = null,
    val element: String? = null,
    /** The value counts only while another preference says so. An emulator can keep one it no longer uses. */
    val onlyIf: PreferenceCondition? = null,
) {
    init {
        // A definition that can't work fails when it's loaded, not at an emulator's first sync. A field that the
        // format doesn't read would leave the definition's author thinking it works.
        val named =
            when (format) {
                SettingFormat.TEXT -> true
                SettingFormat.INI -> (key == null) != (keyPattern == null)
                SettingFormat.XML -> element != null
                SettingFormat.PREFS -> key != null || onlyIf != null
                SettingFormat.PREFS_OBJECT -> key != null && section != null
                else -> key != null
            }
        require(named) { "A $format setting needs a key" }
        require(onlyIf == null || format == SettingFormat.PREFS) { "A $format setting has no preferences to check" }
        require(section == null || format in SECTIONED) { "A $format setting has no section" }
        require(keyPattern == null || format == SettingFormat.INI) { "A $format setting has no key pattern" }
        require(element == null || format == SettingFormat.XML) { "A $format setting has no element" }
    }

    /**
     * The value in the file's [text], or null without one. Of a key that is there more than once the last line
     * counts, as in Dolphin, Eden and PCSX2. A file that can't be read as its format throws.
     */
    fun value(text: String): String? =
        raw(text)
            .let {
                if (format in
                    LINES
                ) {
                    it.lastOrNull()
                } else {
                    it.firstOrNull()
                }
            }?.ifEmpty { null }

    /** Every value in the file's [text], those of a list that one line of an INI file holds included. */
    fun values(text: String): List<String> =
        raw(text)
            .flatMap { if (format == SettingFormat.INI) it.split(';') else listOf(it) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /** Whether the preference this setting depends on is as it has to be. */
    fun isInUse(text: String): Boolean = onlyIf == null || PrefsXml(text).value(onlyIf.key) == onlyIf.value

    private fun raw(text: String): List<String> =
        when (format) {
            SettingFormat.TEXT -> listOf(text.lineSequence().first().trim())
            SettingFormat.INI -> lines(text).map { it.removeSurrounding("\"") }
            SettingFormat.TOML -> lines(text).mapNotNull(::tomlString)
            SettingFormat.YAML -> listOfNotNull(yamlValue(text))
            SettingFormat.XML -> elements(text)
            SettingFormat.PREFS -> PrefsXml(text).takeIf { isInUse(text) }?.let { it.texts(preference()) }.orEmpty()
            SettingFormat.PREFS_LIST -> PrefsXml(text).value(preference())?.let(::listed).orEmpty()
            SettingFormat.PREFS_OBJECT ->
                listOfNotNull(PrefsXml(text).value(section.orEmpty())?.let { jsonField(it, key.orEmpty()) })
        }

    private fun preference() = listOfNotNull(section, key).joinToString("/")

    /** What the section's lines with this key hold, as written. */
    private fun lines(text: String): List<String> {
        val pattern = Regex(keyPattern ?: Regex.escape(key.orEmpty()), RegexOption.IGNORE_CASE)
        return IniFile.entries(text).filter { it.isIn(section) && pattern.matches(it.key) }.map { it.value }
    }

    /** A TOML string in double or single quotes, without a comment after it, which XenDroid's default config has. */
    private fun tomlString(value: String): String? {
        val quote = value.firstOrNull()?.takeIf { it == '"' || it == '\'' } ?: return value.substringBefore('#').trim()
        val end = value.indexOf(quote, 1)
        return if (end < 0) null else value.substring(1, end)
    }

    private fun yamlValue(text: String): String? =
        text
            .lineSequence()
            .firstOrNull { it.startsWith("$key:") }
            ?.substringAfter(':')
            ?.trim()
            ?.removeSurrounding("\"")
            ?.removeSurrounding("'")

    private fun elements(text: String): List<String> {
        val path = element.orEmpty().split('/')
        val nodes = XmlText.parse(text)?.getElementsByTagName(path.last()) ?: return emptyList()
        return (0 until nodes.length)
            .map { nodes.item(it) as Element }
            .filter { node ->
                path
                    .dropLast(1)
                    .reversed()
                    .withIndex()
                    .all { (i, name) -> node.ancestor(i + 1)?.tagName == name }
            }.map { it.textContent }
    }

    private companion object {
        /** The formats with lines of `key = value`. */
        val LINES = setOf(SettingFormat.INI, SettingFormat.TOML)

        val SECTIONED = LINES + SettingFormat.PREFS + SettingFormat.PREFS_OBJECT
    }
}

private fun listed(json: String): List<String> =
    try {
        Json.decodeFromString<List<String>>(json)
    } catch (e: SerializationException) {
        throw IOException("A settings file's list can't be read", e)
    }

private fun Element.ancestor(levels: Int): Element? {
    var node: Element? = this
    repeat(levels) { node = node?.parentNode as? Element }
    return node
}

/** The preference [key] must hold [value]. */
@Serializable
data class PreferenceCondition(
    val key: String,
    val value: String,
)

/** The folders this setting names in [text]. Links to anything but a storage volume are left out. */
fun Setting.folders(text: String): List<String> = values(text).mapNotNull(DocumentTree::toPath)

/** The field [name] of the JSON object [json] as text, or null. */
internal fun jsonField(
    json: String,
    name: String,
): String? =
    try {
        ((Json.parseToJsonElement(json) as? JsonObject)?.get(name) as? JsonPrimitive)?.contentOrNull
    } catch (_: SerializationException) {
        null
    }

/** The preference [name] in a shared preferences file's [text], of any type. */
internal fun preferenceValue(
    text: String,
    name: String,
): String? = PrefsXml(text).value(name)

/** The string preferences in [text] whose names start with [prefix], by the rest of the name. */
internal fun preferencesFrom(
    text: String,
    prefix: String,
): Map<String, String> = PrefsXml(text).withPrefix(prefix)
