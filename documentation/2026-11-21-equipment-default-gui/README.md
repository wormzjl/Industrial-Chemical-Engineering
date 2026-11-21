# Immediate equipment screens

In progress on the equipment GUI branch since 2026-11-21.

A newly placed steel stack can open its Overview before the engine has published any process data. The screen uses the equipment's local structure for its schematic and Datasheet, and checks again if the structure arrives after the menu opens. The steel and brick stacks show the same meter labels and units before and after their first publication. Until then, the meters show dashes. Other fluid devices have an immediate Overview with unavailable readings. Navigation, display units and naming are available while waiting. Opening from a structure with an unavailable fluid node opens its standalone Datasheet.

The fluid menu still replays any cached publication on open. A new snapshot, process settings and readings still come from the engine's schedule.

- 2026-11-21. Added the first-open Overview, the missing-node Datasheet fallback and regression cases for the waiting readings (`21c1472e2`). Compiled production and test classes and inspected the standard and compact steel stack GUI renders in both themes (`58c3c4b43`). The focused Gradle tests are pending while the dev client is open.

The rendering recipe is in [the GUI render guide](../../tools/heat-gui-renders/README.md). Previews are in `tmp/default-equipment-gui/` in the task worktree.
