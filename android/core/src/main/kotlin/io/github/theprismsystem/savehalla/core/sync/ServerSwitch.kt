package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * Forgets what belongs to the RomM server the player signed in to before, so the next run matches
 * and uploads against the new one. That is its games, the answers that name them, and what was
 * synced to it.
 *
 * Watched emulators, their save roots and game folders stay. So do saves a stopped restore left
 * half written, which would otherwise go to the new server as the player's.
 */
fun SyncStores.forgetServer(catalog: JsonFileStore<CatalogCache>) {
    catalog.write(CatalogCache())
    times.update { it.reread() }
    answers.write(MatchAnswers())
    records.update {
        SyncRecords(
            saveRoots = it.saveRoots,
            groupFolders = it.groupFolders,
            profileChoices = it.profileChoices,
            noCore = it.noCore,
            coreQuestions = it.coreQuestions,
            pendingPutBacks = it.pendingPutBacks,
            unfinished = it.unfinished,
            cardClaims = it.cardClaims,
            lastPlayed = it.lastPlayed,
            putBackNews = it.putBackNews,
            putBackTrouble = it.putBackTrouble,
            movedStates = it.movedStates,
        )
    }
}
