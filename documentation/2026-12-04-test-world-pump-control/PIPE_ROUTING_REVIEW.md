# Pipe and conduit routing

The reported conduit run turned into an off-center service socket. Its terminal model could split the change in height between both legs, creating two offsets in one block. The model now prefers a single offset on whichever leg can fit the wider bend, provided its radius is at least the pipe's outside diameter. A split stays available when it is needed to leave enough bend room. The existing face points and fitted-line mesh still drive the drawing and collision.

## Routes laid by players

The shared A* gives an additional 0.35 cost to an elbow immediately at a connected end and 0.50 to a pair of adjacent elbows. The search tracks whether the preceding cell turned so it can compare paths with the same arrival direction correctly. Rack preferences, route limits, server validation, and clearance requirements retain their existing rules. The additional costs favor a straight start or finish and space between bends where available. Tight routes remain available if the available cells require them.

## Generated cable routes

Point-to-point power and data connections and the branched DCS trunks use the same shortest-path search. A shortest route wins first. Among equal-length routes the search prefers fewer bends, then straighter approaches to sockets. It tracks the best arrival for each direction within a distance layer, so a route does not lose a cleaner approach because the search visited the cell from another side first. Point-to-point cable generation still tries an air-only run before joining cable of the same medium. The generated process pipe routes use their existing layout.

## Verification

Seventy focused checks passed. They include straight approaches from either direction, an equivalent corridor with separated elbows, fallback when that corridor is blocked, generated cables and their shortest branch order, and geometry at displaced ports. A fresh software comparison used a 1/8 m conduit with a 6/32 m offset. The old fit had five bends and the new fit has three at the same endpoints.

## Continuous bends on existing conduits

The new screenshot showed M-103's power feed at `(-34, -58, 27)` in the fresh test world. The saved conduit connects the center of the bottom face to a point on the north face offset `(1, -10)` in 1/32 m steps. The old fitter could only reach a 0.0533 m radius at this offset, below its 0.0656 m limit for a 0.125 m conduit. It joined two rounded joints 0.03125 m apart. The wider pumparound feed uses the same faces with offsets `(9, -10)` and showed a separate jog.

Plain data and power conduits now turn and shift in one continuous curve where it fits the cell and clears the bend-radius check. The curve meets the saved collars squarely. The block and removal preview use selection boxes along the same centerline. Tight fits use the existing pipe mesher. Rack conduit follows its rack geometry. The new bend uses the stored face points directly, so it also shows on existing builds.

Fresh software renders used both saved power-feed keys and showed the continuous curves at the original collars. The single-cell pipe material facet counts went from 92 to 192 on M-103 and from 183 to 192 on the wider feed. Baking occurs through the existing cached conduit model. All 69 tests in the selected conduit, line and rack geometry classes passed. The regression checks both offsets for data and power, including a full ring at each collar and coverage by the selection boxes.
