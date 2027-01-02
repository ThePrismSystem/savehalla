---
# savehalla-6glh
title: Make a sync run safer and its messages true
status: completed
type: task
created_at: 2027-01-02T04:39:29Z
updated_at: 2027-01-02T04:39:29Z
parent: savehalla-uo05
---

Save states with an unreadable card, paused two-way sync, reasons of failed syncs, networks without internet.

## Summary of Changes

- A run that can't read all saves, or that RomM refuses its list, sends no save states in two-way sync and keeps the questions and answers about saves. A file waits while another file of its game can have a save too.
- Cut-off restores go back without a network, a sign-in or an emulator that is on, and the player always hears of it.
- Notes no longer hide each other, and a note is no longer the reason of a stopped sync.
- Syncs run on networks without internet. RomM is asked without the token first when Android didn't reach the internet.
- Waiting syncs start over when the app opens or the network changes. The first sync of an open emulator tries again until it is closed.
- A full storage no longer ends a sync without a word, and a save that lost a file during a sync isn't sent.
