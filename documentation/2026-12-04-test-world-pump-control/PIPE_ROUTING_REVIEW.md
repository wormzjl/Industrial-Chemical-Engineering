# Pipe and conduit routing

The reported conduit run turned into an off-center service socket. Its terminal model could split the change in height between both legs, creating two offsets in one block. The model now prefers a single offset on whichever leg can fit the wider bend, provided its radius is at least the pipe's outside diameter. A split stays available when it is needed to leave enough bend room. The existing face points and fitted-line mesh still drive the drawing and collision.

## Routes laid by players

The shared A* gives an additional 0.35 cost to an elbow immediately at a connected end and 0.50 to a pair of adjacent elbows. The search tracks whether the preceding cell turned so it can compare paths with the same arrival direction correctly. Rack preferences, route limits, server validation, and clearance requirements retain their existing rules. The additional costs favor a straight start or finish and space between bends where available. Tight routes remain available if the available cells require them.

## Generated cable routes

Point-to-point power and data connections and the branched DCS trunks use the same shortest-path search. A shortest route wins first. Among equal-length routes the search prefers fewer bends, then straighter approaches to sockets. It tracks the best arrival for each direction within a distance layer, so a route does not lose a cleaner approach because the search visited the cell from another side first. Point-to-point cable generation still tries an air-only run before joining cable of the same medium. The generated process pipe routes use their existing layout.

## Verification

Seventy focused checks passed. They include straight approaches from either direction, an equivalent corridor with separated elbows, fallback when that corridor is blocked, generated cables and their shortest branch order, and geometry at displaced ports. A fresh software comparison used a 1/8 m conduit with a 6/32 m offset. The old fit had five bends and the new fit has three at the same endpoints.
