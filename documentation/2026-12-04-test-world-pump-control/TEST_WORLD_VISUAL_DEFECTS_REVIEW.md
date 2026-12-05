# Test-world visual defects

Checked on `claude/test-world-startup-crash-c29f8a` on 2026-12-05.

## In-line pump break

Breaking the fitted pipe should remove the pump and its socket geometry. The block and fluid registration already went through the usual removal path. The client could still draw cached socket geometry until its next five-tick host refresh. A connected power cable could also keep drawing its short lead because the pump's electrical socket stayed in the control facts after removal.

The client regathers sockets on the next draw when a pipe with a socket leaves. The native break drops the pump's power socket and lets the structural lead pass clear its geometry, including leads to cable lanes in racks. The player's cable run keeps its endpoint record. The headless `inline-pump-break` regression checks the actual break, the empty pump cell, the removed socket and lead, and the surviving neighboring pipes and cable. Existing dangling leads from earlier breaks were outside this repair.

The client log identifies the In-line Pump item from that session. The appearance of the reported remnant and whether a cable was attached remain unverified.

## Induced-draft cooling-tower fans

Each fan should stop a falling player across the rotor's swept area. The design had the collision disc already. The tower's placement rasterizer omitted some cells that the disc reached between drawn facets, so the game checked air at those positions. The shell layout now includes cells with a sampled rotor collision voxel. The heading transform preserves the sample grid.

Layout revision 7 lets the normal equipment refresh add the missing cells to existing towers when their chunks load and the required positions are free. The recorded 8 m, 12 m and 14 m layouts have 536, 950 and 1370 shell cells respectively, from 536, 946 and 1366. The three nozzle coordinate pairs match their prior rows. The player-drop regression exercises the gaps in a north- and east-facing bank at the minimum and maximum widths.

## Floating nameplates after recreation

The archived client log shows an old `New World` being deleted and a fresh test-plant build afterward. Nameplates are drawn from two process-wide weak sets of block entities. Leaving a whole client level can bypass per-chunk removal callbacks. An old entity that still has a reference can therefore pass the old `isRemoved` guard and draw at its former coordinates. The test-world builder keeps its build flag with that overworld's saved data.

Both nameplate loops now require the entity to belong to the active `ClientLevel` instance. This also distinguishes two visits to the same save and works regardless of the display name. Verification covered compilation and source review of client teardown. Visual confirmation of world recreation remains open.

## Verification

The in-line pump GameTest and the fan-drop, equipment layout and refresh tests passed. The dependency selection also completed with 3,215 regular tests, 54 hold-gate tests and 388 equipment-gate tests passing, with the repository's existing exclusions. That selection was broader than the defects required because it included tests loading shared classes. The solver sources and tests received no changes.
