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

## Related removal paths

After a socket host is removed, its connector and short lead should go with it. The laid cable is a separate player-built part and keeps its saved endpoint. These paths were reviewed in source at `dff17840a`.

| Finding | Trigger | What can remain | Owning code |
| --- | --- | --- | --- |
| R1 | Use the Accessory Wrench on a wired in-line pump or compressor | The fitting leaves the pipe. The power refresh clears the block entity's socket copy and leaves the registered port that still supplies the lead geometry. | `InstrumentService.java:330`, `FluidDeviceBlock.java:342`, `PowerNetwork.java:111` |
| R2 | Break or deconstruct wired equipment, such as an electric motor, generator, cooler, or substation | The structure and its machine registrations leave. Its registered FE socket can still supply a short lead in the empty space. | `EquipmentShellBlock.java:204`, `EquipmentDeconstruction.java:118`, `EquipmentStructure.java:453`, `PowerPorts.java:33`, `LinePieces.java:213` |
| R3 | Load a saved lead block after its cable or port was removed | If the lead's cell was unloaded during cleanup, its saved copy can still draw and collide. Loading it queues the parent cable. When the index has no prior lead and there is no valid replacement, its cell is absent from the list to reconcile. The same gap applies to a stale copy first read after restarting. | `LinePieceBlockEntity.java:55`, `LinePieceBlockEntity.java:91`, `LinePieces.java:213`, `LinePieces.java:240` |
| R4 | Remove another host whose socket was already in the render snapshot | Controller, Creative Motor, alarm, monitor, Creative Power and shell sockets can draw for up to five client ticks. Their removal updates discovery while the current render snapshot survives to its next refresh. | `DataControlRenderer.java:92`, `DataControlRenderer.java:109`, `DataControlRenderer.java:146`, `DataControlRenderer.java:248`, `EquipmentShellBlockEntity.java:315`, `CreativePowerBlockEntity.java:47` |

Full block breaks of in-line pumps and compressors and removal of the Creative Power source both call the server's native terminal cleanup. The confirmed gap in R1 and R2 is the lifecycle of native ports, and R3 concerns rebuildable lead copies. The remaining observations are from source review. No client or server session was run for this follow-up.

### Follow-up fixes (2026-12-05)

Removing a wired in-line mover with the Accessory Wrench retires its saved FE socket and clears the surviving pipe's socket metadata before the normal sync. Dismantling powered equipment retires its FE socket at the terminal cell and drops the data hosts for registered equipment nodes, including multi-device units. Both paths keep the laid cable and its saved endpoint. Chunk unload and layout refresh use their existing paths.

Loaded lead blocks now queue both their parent entries and their own cells. The structural pass rebuilds all affected entries before publishing copies or reconciling occupied cells, so a surviving lead can keep a shared cell. Rack blocks also queue parents from their saved copies, including a lane that has since gone. This repairs stale copies when the canonical cable or socket has already gone. Older socket records that still describe a connection are left to the authoritative host cleanup.

Socket discovery invalidates the next render snapshot when a host leaves, or when an equipped pipe, shell or power block's metadata changes. The live lookup still refreshes periodically as the player moves.

Four headless GameTests passed across `socket-lead-cleanup` and `inline-pump-break`. They check wrench removal, a cooler with wired FE and data sockets, reloaded lead copies with and without a canonical socket, and the original pipe break. Client cache invalidation was compiled and reviewed through the existing callbacks. Visual confirmation remains open. The solver suite was outside this verification.

## Accessory installation beside pipes (2026-12-05)

A vertical drum's Digital Level Meter was refused because the meter's preview bounds crossed a cell occupied by the pipe on the top nozzle. The same scan appeared during accessory selection, server installation and client preview coloring.

Digital sensors, analog gauges and vessel fittings now use their supported mounts and normal target, occupancy and permission rules. Adjacent blocks and pipes may share the preview's cells. The regression uses the level-meter item on a 3 m vertical drum with its top pipe connected and checks that the meter fits while its mount still accepts only one meter.

The headless `accessory-install` and `sensor-socket` GameTests passed. The renderer was compiled and its placement preview was reviewed in source.

### Follow-up audit of accessory items

The accessory install helper still reused the wrench's line-of-sight check. A solid block on that ray could veto an already selected mount. Installation now uses mount distance or the ordinary click on its host. A pipe-mounted pressure safety valve also accepts a direct pipe click, and the preview uses the same mount selection. Wrench removal and sensor channel editing use their previous rules.

The audit traced the six digital sensor items, both analog gauges, the liquid-level gauge, the blanketing and pressure safety valves, and the nine standard in-line fitting items. The in-line items use the clicked pipe and projected topology to check occupancy and connection-axis compatibility. Vessel valve geometry reserves actual flanges and distinct port positions in the authored shape. Those are mount compatibility rules.

Four focused headless GameTests passed. They covered the nine standard in-line items beside solid blocks, both analog gauges with a block across the preview ray, the pipe safety valve through both selection paths, and the vertical drum's digital level meter with its top connection. The client previews compiled. Verification did not run solver tests or a dev client.

## Pipe connections at fitted valves

The pipe-laying tool now targets the pressure safety valve's discharge flange and the gas blanketing valve's supply flange. The drum already registered both fluid ports. Targeting previously looked only at permanent equipment nozzles and pipe blocks, so it could miss fitted flanges in otherwise empty cells. A connection request identifies the actual fitted valve and uses that flange's cell, face and centre for the first pipe.

On a pipe-mounted PSV, laying the discharge pipe or hand-placing it beside the outlet records the branch as part of the plumbing. The valve draws the outlet arm and the neighboring pipe follows the flange centre. Removing the valve from a pipe leaves any built branch as an ordinary pipe junction.

## In-line pump discharge casting

The loose curved strip beside the outlet was the exposed end of the discharge passage. The old passage kept nearly the full pipe radius while curving sideways past the pump body.

The discharge passage now tapers and ends inside the upper scroll. The in-line compressor shares the correction. The pipe-facing ring, flange positions, and saved pipe geometry are unchanged.

The line-geometry tests passed. The new regression checks that the last section stays inside the scroll at every supported drawn pipe diameter on both in-line movers and along both pipe axes. A fresh software comparison used the previous and current pump meshes at the same camera and a drawn outside diameter near 0.8 m. It reproduced the original strip and showed the repaired outlet.

Three headless `accessory-pipe-ports` GameTests passed. They cover targeting and laying from the drum PSV, laying to the blanketing inlet, laying and hand placement at a pipe-mounted PSV, flange alignment, and exclusion of stale valve targets after removal and replacement. Live client rendering was left unverified. Solver tests were outside this run.

## GUI scale and the Unicode font

Minecraft's window calculation rounded an odd GUI scale up to the next even number with Force Unicode Font enabled. At a 1280 × 720 framebuffer, for example, Auto selected 3 with the setting disabled and 4 with it enabled. Both the display resize path and the scale limit in Video Settings called the same calculation.

The client mixin makes that calculation use the selected GUI scale and the framebuffer dimensions in either font mode. The font option still reloads the fonts through Minecraft's normal path.

The project compiled, and inspection of the compiled mixin and packaged configuration confirmed the target method descriptor and client-only registration. The live font toggle was left unverified.
