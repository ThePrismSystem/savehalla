---
# savehalla-zczs
title: A sync can start over and never end when it hashes a very large game
status: completed
type: bug
priority: normal
created_at: 2026-12-30T17:47:48Z
updated_at: 2026-12-30T18:58:37Z
parent: savehalla-oj4d
---

**Correction:** this problem depends on the RomM server. SaveHalla hashes a large file only when its title ID does not give exactly one RomM game. The placeholder games on the test server had no title IDs. In the list from the user's own RomM server, 42 of 43 Switch games have a title ID, and 27 of the 29 Switch files with Peanuts saves match without a hash. The numbers below are from the test server.

One archive on the Switch platform in RomM is enough to cause the hashes. RommCatalog.mayHold then says yes for each file, because an archive can hold a file of any size.

On the Thor, the first syncs of Eden, Peanuts, Asterwake and Banana Native hash complete Switch games before the first upload. The library has 203 Switch files (514 GB). After 35 minutes, 33 files (41 GB) had a hash, and none of the four emulators had uploaded a save. For most of that time, a backup app also used the SD card. Without the backup app, SaveHalla reads approximately 53 MB/s in total, so all the files take more than two hours.

SaveHalla keeps the hash of each file that it completes. But Android stopped all four jobs after 30 minutes, and the hash of the file in progress started again from the first byte. A 30 GB file cannot get its hash in 30 minutes when four emulators share the card. Two emulators also hashed the same file at the same time (Pokemon Brilliant Diamond).

The empty lock files (savehalla-mi28) make this worse, because SaveHalla then looks for the owner of a save that no game has.

## Tasks

- [x] Do not hash games of systems that have title IDs, such as Switch, 3DS, Wii U, PS3 and PS Vita
- [x] Match them by the title ID in the file, then by the title ID in RomM's file name, then by the name of the game
- [x] If the ID of a file cannot be read, use the title ID that the emulator gives the save folder
- [x] Ask the player if there is still more than one possible game

- [x] Hash each file one time only, also when more than one emulator needs it

The upload of games has the same problem. GameUploader.lacking hashes all the games with saves before the first upload. In the test, a game of 64 KB waited for the hashes of approximately 58 GB of Switch files.

- [x] Send each game when its own match is known

## Summary of changes

For systems with title IDs, SaveHalla matches by the ID in the file, the ID in the file name, and the name. It calculates a hash only if RomM has a file of the same size without a known ID. A Switch game whose file does not give its ID gets the ID from its save folder, if only one game and one file can be meant. Large files are hashed one at a time, and all emulators use the kept hash. The upload sends small games first, and each game as soon as its own match is known.

Not done, because these systems have no more long hashes:

- A hash does not continue in the middle of a file. The largest files that still need one, PlayStation 2 and Wii discs, take a few minutes at most.
- A name alone does not replace the hash for the other systems. A wrong match would mix the saves of two games.
