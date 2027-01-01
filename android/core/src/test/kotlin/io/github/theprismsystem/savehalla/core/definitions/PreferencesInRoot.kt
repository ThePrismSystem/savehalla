package io.github.theprismsystem.savehalla.core.definitions

import java.io.File

/** DuckStation's shipped definition, reading its preferences from the save root, where a test can write them. */
internal fun duckStationWithPreferencesInRoot(): EmulatorDefinition {
    val shipped = DefinitionLoader.loadAll().single { it.id == "duckstation" }
    val prefs = "{root}/$PREFERENCES"
    val folders = checkNotNull(shipped.saveFolders)
    return shipped.copy(
        options = shipped.options.map { it.copy(setting = it.setting.copy(file = prefs)) },
        gameFolders = emptyList(),
        saveFolders =
            folders.copy(
                places =
                    folders.places.map { place ->
                        place.copy(from = place.from.map { it.copy(setting = it.setting.copy(file = prefs)) })
                    },
            ),
    )
}

/** Writes string [values] as the preferences [duckStationWithPreferencesInRoot] reads. */
internal fun writePreferences(
    root: File,
    vararg values: Pair<String, String>,
) {
    val strings = values.joinToString("") { (name, value) -> "<string name=\"$name\">$value</string>" }
    File(root, PREFERENCES).writeText("<map>$strings</map>")
}

private const val PREFERENCES = "preferences.xml"
