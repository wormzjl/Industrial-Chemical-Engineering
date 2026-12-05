# Data and power cable joints

The conduit jacket should reach the socket gland and fit through its colored identification ring. In the saved column test world, eleven data endpoints fell within the old 0.08-block threshold for omitting the short lead, although the cable began beyond the gland. Several one-cell runs had a setback of 0.065 blocks at both ends and small sideways offsets from rounding to the cable grid. The endpoint records matched their sockets, so the gaps were in the rendered joints. Twelve power endpoint records also matched their sockets in that save, with no instance of the same short gap.

The shared lead now uses the gland face to decide whether the placed conduit extends into the socket. A slightly offset lead runs between two face-normal ends. The dark opening is recessed behind the colored ring so the jacket can enter it. Straight offset runs have one targeting box along the conduit. The renderer uses the socket and endpoint coordinates already present in existing saves.

The software comparison uses both cable colors with a 0.065-block setback and slight sideways offsets. It also shows seated connections and an empty socket for each medium. Seventeen checks passed across `ConduitGeometryTest`, `LineInteractionTest` and `CableConnectionsTest`. Verification used saved endpoint inspection and software renders.
