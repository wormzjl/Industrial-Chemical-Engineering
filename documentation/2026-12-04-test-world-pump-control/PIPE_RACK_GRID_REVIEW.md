# Pipe rack grids and routing preference

Every newly placed pipe rack is a direction-neutral bay. Adjacent bays join horizontally and leave the shared opening clear of duplicate steel. Stacked bays carry their outer posts through to the next level and draw the steel for each level. Pipes can run along either horizontal axis through the same rack grid. The placement preview shows the bay with the steel it would share with its neighbors.

## Wide pipes

A straight pipe wider than one bay's four-position tier can use the seam between two joined bays. These seam lanes take five or six positions, up to the existing 0.95 m pipe limit. Each section uses one fluid registration in its owning bay. The adjacent bay receives the part of the mesh and collision that crosses the boundary. A click on that part resolves to the same pipe. Placement checks the occupied space and permissions in both bays before taking pipe items.

The physical registry uses lane ID 16 for the north–south seam and 17 for the east–west seam. Lane ID 15 is reserved for a process or accessory outlet. The adjacent bay's geometry comes from the owner's registration and is sent to clients as the derived `Spanning` block-entity update data.

## Snap to Pipe Rack

In Pipe mode, open the Piping Multitool settings and set **Snap to Pipe Rack**. The default is **On**, which gives eligible rack routes a lower search cost. With it **Off**, rack travel and open-air travel have the same base cost. Players can select an open rack slot directly in either position. The preference is saved on the tool. Data cable and Power use their established rack preference.

## Verification

The geometry and route gates passed all 65 cases, including the two mesh slices, the wide route's clearance and the snap setting. Selected rendering, layout and packet tests passed. The fresh registration round-trip passes for both seam directions at 0.80 m and 0.95 m.

The isolated headless `rack-grid-seam` GameTest passed at 0.95 m. It lays a pipe using the normal tool command, checks that the neighboring bay cannot take another lane, then removes the pipe from that bay and checks that both racks remain and one pipe item is returned. The dev client was not launched.

## Stacking and routing from open bays

When placing a rack, Minecraft's normal outline raycast now sees the full cell of each grid bay. The preview and item use the resulting hit face, so aiming at the open center from above targets the next tier. Collision and the Piping Multitool's selection still follow the steelwork and installed lines.

Selecting two empty grid bays searches through the connected rack grid first. The route picks compatible arms and lanes from the bay choices, even when the clicks are near the outside edges. If there is no valid route through the grid, the ordinary routing search can leave the rack. A single-cell placement uses the aimed lane, and a wide pipe uses its chosen seam.


The affected line-contract, rack geometry and routing tests passed. The three isolated headless scenarios also passed. A rack item placed two tiers in succession through the open center, clicks at the outside edges of adjacent bays laid a direct two-cell pipe, and the 0.95 m seam still supported placement and removal. The graphical client was not launched.


## Aligned steel frame

The new frame uses H-section columns on base plates and concrete piers, 5.5/32 m deep perimeter girders, diagonal knee braces, and cross girders and columns at a maximum two-block pitch. Matching tier footprints share column positions, with bracing at every one-block tier. The rack supplies these members automatically as its footprint grows. At a setback, the lower tier carries the exposed upper perimeter with transfer beams and additional posts.

Lay-in geometry keeps the current rack lanes and pipe joint positions. The shared frame generator cuts clearance for local lines and the companion half of a wide seam pipe. Low sleepers and pipe shoes appear under occupied horizontal runs. The pipe shoes bear against the modeled underside. Primary framing and supports are included in block collision, and knee braces retain the rack's drawing-only treatment.

A wide seam pipe uses a two-wide by two-high framed opening. The top pair is reserved for headroom. The lower pair can carry other lines where they clear both halves of the wide pipe. Players can place rack frames around the opening. An upper frame carries the header over the wide pipe, leaving the mid-tier crossbeam out.

The native equipment drawing scenes compare matched aligned tiers and also exercise a stepped upper footprint, ordinary horizontal runs and the widest seam pipe inside its two-tier opening.


The aligned and wide comparisons use matching camera, scale and geometry between renders. The 5-by-4 aligned fixture's native mesh grows from 1,128 to 2,904 polygons, mostly in the steelwork. The frame continues to use the chunk model cache.

The 138 selected rack, line, reflection, layout and shape checks passed. The broader ProcessUnit check also reported three failures involving the fluid converter's ladder, the reactor and boiler nozzles, and the large motor envelope. Those equipment models are outside this review.


The stacking and ordinary-routing headless scenarios passed. The isolated wide-pipe scenario passed after fixing the initial headroom snapshot for newly placed upper racks. It verifies obstruction in each upper cell, reservation of upper air, the block-placement veto, addition of both upper rack frames, a separate lower pipe, and release of the upper pair on dismantling. The wide pipe retains one fluid registration per segment.

## Block seams, interior columns and climbable sides

Intermediate frames sit on even world block seams on both axes. Each adjacent bay contributes half of the section at a shared seam. At an interior girder crossing surrounded by four bays, each contributes a quarter of a column with a cap plate. The quarters form one column through the aligned tiers down to its footing. The outer steel finishes flush with the rack bounds, and the frame adds steel automatically as the rack grows. Columns and transfer steel give way to the reserved two-tier opening around a wide pipe, including where the opening crosses a structural seam.

Players can climb the exposed grid rack sides using vanilla ladder movement and the existing metal footsteps. The climbing check continues on the next tier. Bay interiors and shared sides stay clear for movement.

The matched native-mesh views of a five-by-four footprint show the supports on the integer seams, including the interior columns at (2, 2) and (4, 2). An additional render places the two-tier opening across an interior column station. The header remains above the opening, and both pipes fit on the lower tier.

The 89 selected geometry, route, layout and line-contract checks passed. Five dedicated Minecraft server scenarios passed for inside routing, upper-tier placement, wide-pipe clearance, ladder contact across tiers, and adding and removing the interior column's collision when placing and removing the fourth bay. Visual checks used the native-mesh renders. Ladder audio was not checked in a graphical client.


## Branched frames and wide pipe openings

Both screenshots use a seven-bay rack with one side branch. The two exposed sides of each inside corner used separate offset half-posts, so the beams looked interrupted even above empty bays. Each inside corner now has one capped column. It sits within the shared bay, and both perimeter girders meet it. The perimeter posts also have caps over their H sections.

The two-block support spacing starts from the minimum X and Z of the connected rack footprint. Vertically connected bays share the origin, so the stations line up across tiers. Placement, removal and chunk loads queue a rebuild of the affected loaded components. Each bay caches the result. A live connection into an unloaded chunk retains the last known origin until the neighbor becomes available. After a restart, a section planned before its remote bays load can align again when those bays join the loaded component.

The unstacked opening clears the placed wide pipe and its end flanges. Girders outside that clearance can remain in place, and clear cut ends can gain supporting jambs on their retained side. With an upper rack in place, the intermediate frame clears the full two-bay opening.

The software comparison replays the photographed branch and its 800 mm pipe. Six native drawings compiled and rendered. The focused geometry checks exercised 16 inside-corner orientations and station parities, both wide-pipe axes at the maximum bore, flange clearance, and the reserved upper opening. The occupied eight-block frames kept their outside supports within two blocks. Moving the five-tier frame and its origin together produced identical cell-local steel and continuous tier joints. The running test world stayed open during this work, so the graphical client and runtime placement sequence remain unverified.


## Pillar arrangement at wide openings

In the branched rack, the two new jambs projected next to the branch's existing post. In the stacked rack, the end flange and the pipe body put their jambs on different lines. When a cut transverse girder reaches an existing post at the opposite end, it now keeps an overhang of at most one block. That is half the normal two-block supported span. Longer runs and cut ends without a bearing still get a jamb where it fits. Short fragments smaller than a column section are omitted at those transverse cuts.

A blind flange can occupy the lower corner beneath an upper pillar. The lower post now moves inward along the outside beam and carries the upper pillar on a shallow transfer seat. The seat checks against the flange's circular clearance. The normal station farther down the row carries the other end of the span, so the frame can omit the intermediate fallback half-posts.

Re-exported and inspected the isometric and both side views of the branched and stacked racks. The branched rack's steel polygons fell from 678 to 624, and the stacked rack's fell from 1,512 to 1,284. All 45 checks in the rack geometry equipment gate passed, including the clearance and transfer-seat assertions for both wide-pipe axes. Verification was offline.


## Clear intermediate tier over a wide pipe

The stacked end view still showed a half girder and diagonal brace above the small side pipe. A wide opening now clears intermediate steel across both bays when either upper bay is present. The two outside pillar strips and their transfer seats carry the header above the opening. The pipes keep their ground-level sleepers and shoes, and an unstacked rack can retain steel outside the pipe envelope.

The drawn frame includes the four neighboring upper-bay joins. These are computed from the built grid and refreshed by the existing component redraw. The geometry check covers both orientations and each upper-bay placement state and checks the mesh and collision volumes independently. All 45 rack geometry checks passed. The updated end view shows the open middle, and the unstacked drawing retained all 724 original polygons.


## Aligned outside pillars at the wide-rack corner

The older model moved the lower outside post about 0.124 blocks along the run to clear a wide blind flange. It carried the upper post on a shallow seat. The new model keeps both posts on the same footprint and recesses a capped wide end when its flange would reach the end post's footing. The 0.95 m case recedes by about 0.152 blocks. The body, cap, clearance, collision and selection use the same tip across both bays. Connected ends still meet at their block faces, and route planning keeps its full connection envelope.

The outside I-section keeps its normal line and depth. Its inside edge clears the circular flange where needed. The intermediate opening across the two bays stays clear. The checks cover both pipe axes, aligned column footprints, blind and spool flange clearance, and the geometry at capped and joined ends. The final side and end views show aligned pillars and a clear intermediate opening. Steel polygons fell from 1,188 to 1,176. The rack geometry gate passed, followed by the two focused flange checks after the last spool clearance adjustment.


## Rack exit surface, blind flange, and branch girder

The saved 0.80 m run uses a north seam rack lane beside an ordinary pipe. At the rack exit, the end of the ordinary pipe is offset by five 1/32-block steps and its swept surface overhangs the next cell by 0.0547 blocks. The old diameter rule clipped 22 surface polygons at the block edge. Off-centre pipes now keep the parts of their actual mesh outside the owning cell, including the connection mesh.

The east blind flange on the same rack was rejected by its contact with the grass floor and the end plane of a neighboring beam. The fitting check now allows a horizontal flange to touch the grade plane and treats a shared axial plane as contact. A flange that penetrates an obstacle still fails the fit check.

At the one-bay branch, the shared girder followed the central seam while the adjacent perimeter rail was inset 1.875/32 blocks. The rack component now gives each connected girder run one centreline. The perimeter offset carries through every shared bay along the run, including the perpendicular crossing that connects to the branch. A shared run with opposite continuations uses the middle of the seam.

The inventory model now uses an isolated grid bay and the standard block item transform. Its frame has four corner posts, continuous perimeter girders and one-block dimensions. The old preview mask reused directional-rack flags and hid one corner of the grid frame.

All 74 focused geometry checks passed. The saved layout verified the east blind flange at grade and reproduced the exit transition for the offline render. A geometry check found all four corner posts in the inventory model.
