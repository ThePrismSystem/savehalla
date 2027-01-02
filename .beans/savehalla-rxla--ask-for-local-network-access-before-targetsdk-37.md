---
# savehalla-rxla
title: Ask for local network access before targetSdk 37
status: todo
type: task
priority: normal
created_at: 2027-01-02T07:58:03Z
updated_at: 2027-01-02T07:58:03Z
parent: savehalla-c0fr
---

Android enforces the local network permission for apps with targetSdk 37 and later. Without it, RomM on a home network can't be reached. Add the permission and its request together with the new targetSdk, not before.
