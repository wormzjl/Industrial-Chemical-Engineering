# Horizontal drum surface lighting

The reported booted V-101 drum had a 4 m shell, a 10 m tangent length and 6 m supports. In the saved clear noon scene its 278 shell cells had skylight values of 13, 14 or 15, with zero block light. The normal-detail model lit each curved quad from its containing block. A one-level change therefore produced a sharp dark strip across the barrel. The low-detail renderer took its base light from a single block above the vessel and missed much of the underside shadow.

## Matched visual check

The offline OpenGL replay used the saved shape, paint and measured block lights, the painted sprites and the native satin shader. The saved camera and a centred comparison were rendered at normal and low detail. The centred view measured the mean red channel over a 152-pixel-wide strip between the saddles. At the visible horizontal edge the original normal-detail frame dropped 8.0 levels in one pixel row. The revised frame dropped 1.0 level at the same row. The direct skylight visualization fell gradually from 255 to 238 across the measured surface at both detail levels.

The comparison isolates the vessel. The replay uses the default facing and daylight lighting equations, without the rest of the plant, the HUD or a shader pack. Reproduction inputs and images are in the worktree's ignored `tmp/drum-surface/` folder.

The selected Gradle run passed 120 tests across 17 classes. The regressions check painted chunk quads at shared cell boundaries, independent sky and block light, a dark shadow interior, and native reflection sampling at both detail levels. The low-detail region tracks the blocks contributing to the drum's lighting and updates when their light changes. The final light-tracker test also checked a complete stable sweep before lowering the local block light.

## Boot-to-barrel contact shadow

The owner's close-up identified the curved joint at the top of the vertical boot. The upper boot wall received nearly the same light as its exposed wall farther down. The boot's side faces now carry a contact shadow that follows their intersection with the faceted barrel. Light increases from 70% at the joint to 100% over 0.10–0.25 m of neck, depending on the boot radius. The native satin pass applies the same local factor to the reflection.

The matched offscreen GPU replay used V-101's saved daylight, paint and camera angle. Across 112 columns on the visible rim, the median brightness difference from barrel to boot went from 29.0 to 5.3 on the 0–255 scale at normal detail and from 26.3 to 3.0 at low detail. The median difference on the exposed wall 70 pixels below the joint was zero. The baked-sheen fallback also produced a local shadow. Images are in `tmp/boot-junction/`.

The side faces are subdivided in their existing planes and keep the same painted surface and normals. Before-and-after layout, collision and port checks matched for seven drum diameters in two orientations. On the saved drum the change added 100 solid triangles at normal detail and 68 at low detail.
