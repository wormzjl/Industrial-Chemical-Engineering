# Data and power cable joints

The conduit jacket should reach the socket gland and fit through its colored identification ring. In the saved column test world, eleven data endpoints fell within the old 0.08-block threshold for omitting the short lead, although the cable began beyond the gland. Several one-cell runs had a setback of 0.065 blocks at both ends and small sideways offsets from rounding to the cable grid. The endpoint records matched their sockets, so the gaps were in the rendered joints. Twelve power endpoint records also matched their sockets in that save, with no instance of the same short gap.

The shared lead now uses the gland face to decide whether the placed conduit extends into the socket. A slightly offset lead runs between two face-normal ends. The dark opening is recessed behind the colored ring so the jacket can enter it. Straight offset runs have one targeting box along the conduit. The renderer uses the socket and endpoint coordinates already present in existing saves.

The software comparison uses both cable colors with a 0.065-block setback and slight sideways offsets. It also shows seated connections and an empty socket for each medium. Seventeen checks passed across `ConduitGeometryTest`, `LineInteractionTest` and `CableConnectionsTest`. Verification used saved endpoint inspection and software renders.

## Lighting beside equipment

A socket lead can span several blocks. A single light sample taken at the socket used to shade the whole lead, even when the cable ran through brighter cells. Placed power and data leads and rack sections now sample light at each rendered vertex, with samples shared across the draw pass. The cable's material and normal shading still respond to the scene.

The headless regression uses the lead mesh for both cable types and a 3.58-block span from shadow into clear sky. Near vertices keep the shadow sample and far vertices take the clear-sky sample. Seventeen focused renderer, service and layout checks passed in this follow-up.

### Directional shade at the bend

The M-103 cable still changed brightness at its first bend under the same sky. The lead and the bend shared baked directional shading, but the lead's entity shader multiplied it by another directional factor. On the underside that factor could be 0.40. The bend already used the solid block shader, which multiplies the baked color by the world lightmap.

The socket leads, rack cables and cable blocks for both power and data now use the same solid block layer. The leads and rack sections continue to sample world light at the vertices.

The focused renderer check passed for data and power. An offline comparison using the production lead and bend meshes under uniform light reproduced the dark strip and found matching directional shade at the junction with the shared shader. A headless buffer check confirmed that the block format kept the baked color, packed light and normal at each submitted vertex.
