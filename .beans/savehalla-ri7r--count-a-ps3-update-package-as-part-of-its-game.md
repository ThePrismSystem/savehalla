---
# savehalla-ri7r
title: Count a PS3 update package as part of its game
status: completed
type: bug
priority: normal
created_at: 2027-01-01T21:03:45Z
updated_at: 2027-01-01T21:57:58Z
parent: savehalla-ps7n
---

A game update in a game folder, such as roms/ps3/updates/UP0082-BLUS31197_00-....pkg, is shown as a second game beside the disc with the same ID. Both then upload the same save. Seen on a Thor with RPCSX and the emulators of the rpcs3 family. Leave update packages out, or give their saves to the game itself.

## Summary of Changes

SaveHalla reads the header of a PS3 package. An update or DLC is no game of its own, as with Switch files. What was recorded for it goes to the game, and it stands in only if there is no file of the game.
