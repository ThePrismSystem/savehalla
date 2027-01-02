---
# savehalla-x2us
title: Stop the list and the button help from pushing each other on a tiny screen
status: todo
type: bug
priority: low
created_at: 2027-01-02T08:34:58Z
updated_at: 2027-01-02T08:34:58Z
parent: savehalla-c0fr
---

If the Status screen has less than about 560 dp of height in the narrow layout, the focus of a row makes the button help one line higher. The list gets too low for the row, the row loses the focus, and the help gets lower again. This goes on without an end and uses the battery. Found with a layout of 188 x 560 dp, which is smaller than what a screen of 320 x 640 dp leaves. Also check a very large font.
