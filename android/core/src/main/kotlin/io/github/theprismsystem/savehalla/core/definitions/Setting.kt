package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.ScummVmIni
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.w3c.dom.Element
import java.io.IOException

/** How a file holds a setting. [fields] are the fields of a [Setting] that tell where in it, each way there is. */
@Serializable
enum class SettingFormat(
    internal vararg val fields: String,
) {
    /** A text file whose first line is the value. */
    @SerialName("text")
    TEXT(""),

    /** [Setting.key], or each key that matches [Setting.keyPattern], in a section of an INI file. */
    @SerialName("ini")
    INI("key", "key section", "keyPattern", "section keyPattern"),

    /** [Setting.key] in a section of `scummvm.ini`, a path in ScummVM's own form. */
    @SerialName("scummvm")
    SCUMMVM("key section"),

    /** A TOML file: [Setting.key] in its table, a string in double or single quotes. */
    @SerialName("toml")
    TOML("key", "key section"),

    /** A YAML file whose top-level `key: value` line holds the value. */
    @SerialName("yaml")
    YAML("key"),

    /** An XML file with a value in every [Setting.element], a path such as `GamePaths/Entry`. */
    @SerialName("xml")
    XML("element"),

    /**
     * An Android preference of any type, a string set having several values. With a section, its name is
     * `<section>/<key>`, as DuckStation and NetherSX2 keep their INI settings.
     */
    @SerialName("prefs")
    PREFS("key", "key section", "key onlyIf", "key section onlyIf", "onlyIf"),

    /** An Android preference whose string has a value in each line. */
    @SerialName("prefs-lines")
    PREFS_LINES("key"),

    /** An Android preference whose string is a JSON list. */
    @SerialName("prefs-list")
    PREFS_LIST("key"),

    /** A field of an Android preference, named by the section, whose string is a JSON object. ARMSX2's are so. */
    @SerialName("prefs-object")
    PREFS_OBJECT("key section"),

    /** A setting in Android's Preferences DataStore, as [PreferencesDataStore] reads it. A list has a line for each. */
    @SerialName("datastore")
    DATASTORE("key"),

    /** A setting in a Preferences DataStore whose string is a JSON list. */
    @SerialName("datastore-list")
    DATASTORE_LIST("key"),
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
        val given =
            listOf(
                "key" to key,
                "section" to section,
                "keyPattern" to keyPattern,
                "element" to element,
                "onlyIf" to onlyIf,
            ).mapNotNull { (name, value) -> value?.let { name } }
                .joinToString(" ")
        require(given in format.fields) { "A $format setting can't be found by its '$given'" }
    }

    /**
     * The value in the file's [text], which can be empty, or null without one. Of a key that is there more than once
     * the last line counts, as in Dolphin, Eden and PCSX2. A file that can't be read as its format throws.
     */
    fun value(text: String): String? {
        val all = raw(text)
        return (if (format in LINES) all.asReversed() else all).firstOrNull()
    }

    /** Every value in the file's [text], those of a list that one line of an INI file holds included. */
    fun values(text: String): List<String> =
        raw(text)
            .flatMap { value -> SEPARATORS[format]?.let { value.split(it) } ?: listOf(value) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /** Whether the preference this setting depends on is as it has to be. */
    fun isInUse(text: String): Boolean = onlyIf == null || PrefsXml(text).value(onlyIf.key) == onlyIf.value

    private fun raw(text: String): List<String> =
        when (format) {
            SettingFormat.TEXT -> listOf(text.lineSequence().first().trim())
            SettingFormat.INI -> lines(text).map { it.removeSurrounding("\"") }
            SettingFormat.SCUMMVM -> lines(text).mapNotNull(ScummVmIni::path)
            SettingFormat.TOML -> lines(text).mapNotNull(::tomlString)
            SettingFormat.YAML -> listOfNotNull(yamlValue(text))
            SettingFormat.XML -> elements(text)
            SettingFormat.PREFS, SettingFormat.PREFS_LINES ->
                PrefsXml(text).takeIf { isInUse(text) }?.let { it.texts(preference()) }.orEmpty()
            SettingFormat.PREFS_LIST ->
                PrefsXml(text)
                    .value(preference())
                    ?.ifBlank { null }
                    ?.let(::listed)
                    .orEmpty()
            SettingFormat.PREFS_OBJECT ->
                listOfNotNull(PrefsXml(text).value(section.orEmpty())?.let { jsonField(it, key.orEmpty()) })
            SettingFormat.DATASTORE -> PreferencesDataStore.read(text)[key].orEmpty()
            SettingFormat.DATASTORE_LIST ->
                PreferencesDataStore
                    .read(text)[key]
                    .orEmpty()
                    .filter { it.isNotBlank() }
                    .flatMap(::listed)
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
            ?.let {
                it
                    .substringAfter(':')
                    .trim()
                    .removeSurrounding("\"")
                    .removeSurrounding("'")
            }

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
        /** What is between the values of a list in one string. */
        val SEPARATORS =
            mapOf(SettingFormat.INI to ';', SettingFormat.PREFS_LINES to '\n', SettingFormat.DATASTORE to '\n')

        /** The formats with lines of `key = value`. */
        val LINES = setOf(SettingFormat.INI, SettingFormat.SCUMMVM, SettingFormat.TOML)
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

/** The JSON object [json], or null when it is another value. Damaged text throws, so it never passes for none. */
internal fun jsonObject(json: String): JsonObject? =
    try {
        Json.parseToJsonElement(json) as? JsonObject
    } catch (e: SerializationException) {
        throw IOException("An emulator's settings can't be read", e)
    }

/** The field [name] of this object as text, or null. */
internal fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull

/** The objects in the list [name] of this object. */
internal fun JsonObject.objects(name: String): List<JsonObject> =
    (get(name) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

/** The field [name] of the JSON object [json] as text, or null. */
internal fun jsonField(
    json: String,
    name: String,
): String? = jsonObject(json)?.text(name)

/** The objects in the list [name] of the JSON object [json], each as text. */
internal fun jsonObjects(
    json: String,
    name: String,
): List<String> = jsonObject(json)?.objects(name).orEmpty().map { it.toString() }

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
