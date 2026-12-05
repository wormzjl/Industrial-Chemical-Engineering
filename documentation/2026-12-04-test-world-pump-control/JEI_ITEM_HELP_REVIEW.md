# JEI item help

The existing optional JEI plugin registers an Information page for each IChemE item actually in the item registry. The item texts describe function and requirements, and the equipment reference items reuse their Field Guide text.

The hover shortcut uses the configured Field Guide key, H by default. Point at an IChemE item in JEI and look for the key hint. Equipment references and items with a dedicated guide page open that page. Ordinary items link to relevant guide steps. When a specific step is unavailable, the guide opens at its usual entry. The shortcut returns to its invoking screen on close.

This update also brings the Piping Multitool, the DCS display panels, and fitted valve descriptions up to date. Both water cooling towers now carry the correct simulator status in their equipment reference text.

## Verification

Compilation and all 14 selected item coverage and Field Guide layout checks passed. The coverage audit found 43 equipment reference IDs and 54 ordinary IDs, including conditional items. The shortcut uses the pinned JEI public API for visible ingredient lists, bookmarks, recipe slots and catalysts. A client run remains unverified.
