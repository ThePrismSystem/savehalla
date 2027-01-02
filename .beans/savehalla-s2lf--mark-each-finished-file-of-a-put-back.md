---
# savehalla-s2lf
title: Mark each finished file of a put-back
status: todo
type: bug
priority: low
created_at: 2027-01-02T07:58:04Z
updated_at: 2027-01-02T07:58:04Z
parent: savehalla-c0fr
---

If the app is killed during the put-back of a GameCube save with files of two makers, and again in the next run, an older file can go over a save made since. The newer save is kept in Older saves and the player is told. Mark finished files in writes.txt and skip them.
