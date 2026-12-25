---
# savehalla-hx5g
title: Check what RomM 5.5 keeps when SaveHalla sends no version limit
status: completed
type: task
priority: high
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:10:51Z
parent: savehalla-o9ym
---

The Keep previous versions: Off text needs this before it can be fixed; the docs describe it two opposite ways. Read RomM 5.5.2's save upload handling and confirm on the test server.

PR 7: Docs, comments and cleanup.

## Checklist

- [x] Do it, with tests where it changes behavior

## Summary of Changes

RomM 5.5.2 prunes a slot only when an upload asks (autocleanup), else keeps up to MAX_SAVES_PER_SLOT (50). Off now reads No limit, with matching help, docs and comments; code unchanged.
