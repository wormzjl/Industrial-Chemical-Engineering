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
