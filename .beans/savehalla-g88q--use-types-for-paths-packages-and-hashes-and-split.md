---
# savehalla-g88q
title: Use types for paths, packages and hashes, and split SyncRecords
status: todo
type: task
priority: low
created_at: 2027-01-02T07:58:04Z
updated_at: 2027-01-02T07:58:04Z
parent: savehalla-c0fr
---

Paths, packages, layouts, platforms and hashes are all String, and SyncRecords holds data of the server and of the device. Plan this as its own change, because it touches most of the sync code.
