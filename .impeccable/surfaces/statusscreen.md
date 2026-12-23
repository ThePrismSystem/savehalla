---
version: 1
slug: "statusscreen"
primary_target: "StatusScreen"
related_targets: []
---

# SaveHalla status screen

Scope: the app's status screen (Android, Thor top screen 960 x 540 dp first; any rooted Android 11+ device). Mode: Operate.

Audience and job: a rooted-handheld owner with a RomM server opens the app between games to check that every save is safe and to answer the few questions the app can't settle itself.

Constraints: Material 3 structure, navigation and controls; gamepad and touch; dark scheme first (evening, couch, dimmed screen), light scheme designed too.

## Direction contract

THESIS: Every game reads as two memory card slots, this device and RomM, with the newest copy filled in. It refuses the category default of a settings list with cloud icons and green ticks.

OWN-WORLD: Deep indigo ground (#0A0C24), darker rail (#070818), raised surfaces #121540 and #171B48. Light Figtree for the headline and numbers over Roboto for UI text. Console blue #5C7CFF fills a slot and marks primary actions; amber #FFC86B is kept for "needs an answer"; an empty or unmatched slot is a dashed outline. Controls stay standard Material 3.

STORY: The player reads in one sentence whether everything is safe, answers the one or two waiting questions, and sees for any game which side holds the newest save and how many versions each side keeps.

FIRST VIEWPORT: 84 dp navigation rail. Title row: app name, mode chip, RomM chip. One-sentence headline at 32 sp light, the waiting count in amber. Left: games ordered needs-an-answer first, then most recent, each row ending in the two-slot meter (Thor, arrow, RomM). Right: a 286 dp column for the focused game, its two slots with time and version count, then Upload now and Versions. A 36 dp face-button legend along the bottom.

FORM: Memory card screen, first on the ordered list (chosen as the pick card). seed:d7bf76b551611935

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance

## Signature move

The two-slot meter: per game, two slots joined by an arrow that points the way the last copy went. Both slots filled means they match; amber in both means both changed; a dashed slot means RomM has no copy yet or the game isn't matched.

## Unresolved

- The launch popup, the conflict choice, the "which game is this?" prompt and settings still need drawing in this direction.
- What the Thor's bottom screen shows.
- The light scheme.
