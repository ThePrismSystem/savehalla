package io.github.theprismsystem.savehalla.core.data

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.upgraded
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.store.readAtMost
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import kotlinx.serialization.KSerializer
import java.io.File
import java.io.IOException

/**
 * What a restore takes from a [DataFolder]. Other apps can write there, so nothing comes back that says where
 * the helper writes or that signs in. The game list and RomM's games are read again instead.
 */
class StoredData private constructor(
    val settings: Settings,
    val answers: MatchAnswers,
    val records: SyncRecords,
    val uploads: UploadRecords,
    /** The files that are there but can't be read. */
    val unreadable: List<String>,
) {
    companion object {
        private const val MAX_BYTES = 32 * 1024 * 1024

        /** The data in [folder]. A damaged or missing file counts as one with nothing in it. */
        fun of(folder: File): StoredData {
            val unreadable = mutableListOf<String>()

            fun <T> stored(
                name: String,
                serializer: KSerializer<T>,
            ): T? {
                val file = File(folder, name)
                return read(file, serializer).also { if (it == null && file.isFile) unreadable += name }
            }
            return StoredData(
                (stored(DataFolder.SETTINGS, Settings.serializer()) ?: Settings()).withoutSignIn(),
                stored("answers.json", MatchAnswers.serializer()) ?: MatchAnswers(),
                history(stored("records.json", SyncRecords.serializer())?.upgraded() ?: SyncRecords()),
                sent(stored("uploads.json", UploadRecords.serializer()) ?: UploadRecords()),
                unreadable,
            )
        }

        internal fun <T> read(
            file: File,
            serializer: KSerializer<T>,
        ): T? =
            try {
                file
                    .takeIf { it.isFile }
                    ?.readAtMost(
                        MAX_BYTES,
                    )?.let { JsonFileStore.decode(serializer, it.decodeToString()) }
            } catch (_: IOException) {
                null
            }

        /** The games sent in full. One with files left to send names them, so it is looked at again instead. */
        private fun sent(uploads: UploadRecords) =
            UploadRecords(games = uploads.games.filterValues { it.rest.isEmpty() })

        /** The player signs in and starts again. RomM still sees the same device by its install ID. */
        private fun Settings.withoutSignIn() =
            copy(
                deviceId = null,
                lastDeviceId = deviceId ?: lastDeviceId,
                signedOut = false,
                backupStarted = false,
                scopes = emptySet(),
                signInEndsAtMs = null,
                starter = null,
                emulatorFolders = emptyMap(),
                keepVersions = keepVersions.takeIf { it in Settings.KEEP_CHOICES } ?: Settings().keepVersions,
                gameFolders = gameFolders.filter { it.startsWith("/storage/") && ".." !in it.split('/') },
                profiles = profiles.filterValues { '/' !in it && it != ".." },
            )

        /**
         * When each game last synced. Without what the saves held then, a save that differs from RomM's is
         * asked about: the one on the device can be older than the last sync.
         */
        private fun history(records: SyncRecords) =
            SyncRecords(
                games =
                    records.games.mapValues { (key, record) ->
                        GameRecord(
                            record.romId,
                            uploadedAtMs = record.uploadedAtMs,
                            pulledAtMs = record.pulledAtMs,
                            pkg = key.pkg,
                        )
                    },
            )
    }
}
