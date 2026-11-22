# Close-camera equipment reflections

The reported streak was on the saddle beneath a horizontal shell-and-tube heat exchanger. Moving the camera close could make reflections from a hidden face stretch across the visible support. The solid exchanger mesh was sound at that location. Its support, shell, head and flange polygons were checked for winding, planarity and overlap over 146 size and type combinations.

The reflection vertex shader moved vertices along their view rays to pass the depth test on their own surface. At a triangle that straddled the camera, the shader could shrink one corner toward the eye while leaving the other corners in place. That changed the clipped triangle and the interpolation of its surface attributes. The fix adjusts only projected depth. Screen coordinates and perspective interpolation use the original projection. Hardware depth testing, opaque occlusion and the satin material law still apply.

## Heat exchanger and drum control

Offscreen OpenGL on an RTX 4070 Ti rendered a 2 m diameter exchanger with 8 m tubes at 320 × 240. Each detail level used the same 216 camera positions and angles near the saddle. For each pixel, the probe compared the face visible in the solid pass to the face that drew over it in the reflection pass. Counts include small differences at touching edges. The corrected shader reproduced the expected visible face in the area of the broad spike.

| Test | Old differing pixels | Fixed differing pixels |
| --- | ---: | ---: |
| Exchanger, original worst close-up, either detail | 8,526 | 21 |
| Exchanger, all 216 views, normal detail using the clipped solid chunk mesh | 143,163 | 884 |
| Exchanger, all 216 views, low detail using the solid whole-body mesh | 143,097 | 803 |
| Horizontal drum control, all 216 views, per detail, matching solid and reflection topology | 481 | 9 |

The controlled shader regression covers triangles crossing the eye and near planes and a foreground occluder. The distant depth cases cover vanilla and Sodium-style position precision through 128 m. At the near clip the regression allows a narrow inward loss within 1.1 mm. The selected run passed all 570 tests across 76 classes. GPU captures used diagnostic lighting and sample cameras outside a running game.

## Equipment coverage

The catalogue screen exercised all 41 equipment kinds. The natural-draft cooling tower had no reflective body geometry. The remaining 40 were rendered at both detail levels using their actual reflection meshes. Close and grazing views targeted reflective faces, with a second sweep around smaller machines and selected equipment at a standing eye height of 1.62 m. Combined, 36,463 rendered views had clearance for the full 0.6 × 1.8 m player box against the equipment collision shapes. Elevated views may require a platform or flight. The screen sampled sizes and orientations. It did not exhaust every build or include external shader packs.

The table gives the largest connected patch of wrong-face reflection seen with the previous shader in a player-clear camera, followed by the patch size in the corrected frame. A separate column tracks missing reflection on an otherwise visible face. The two columns can come from different views. The final column gives the largest remaining wrong-face patch in *any* accepted view, including differences present with both shaders. Values are pixels at 320 × 240.

| Equipment | Wrong face, old → fixed | Missing reflection, old → fixed | Largest fixed wrong-face patch |
| --- | ---: | ---: | ---: |
| Kettle reboiler | 11,689 → 1 | 63,647 → 0 | 67 |
| Combustion engine | 9,630 → 1 | 58,376 → 0 | 3 |
| Grate-fired boiler | 6,848 → 1 | 53,963 → 0 | 3 |
| Induced draft water cooling tower | 5,051 → 2 | 28,589 → 0 | 296 |
| Heat exchanger | 3,201 → 1 | 9,219 → 0 | 3 |
| Gearbox | 2,987 → 1 | 653 → 0 | 2 |
| Trickle-bed reactor | 2,347 → 0 | 6,189 → 0 | 31 |
| Ebullated-bed reactor | 2,226 → 0 | 40,765 → 0 | 13 |
| Cabin heater | 1,610 → 1 | 53,631 → 0 | 12 |
| Horizontal and vertical drums | 1,204 → 0 | 7,233 → 0 | 3 |
| Circulating fluidized-bed boiler | 1,202 → 0 | 54,720 → 0 | 1 |
| Delayed coker drums | 1,002 → 1 | 54,720 → 0 | 167 |
| Fluidized-bed gasifier | 596 → 0 | 50,667 → 0 | 5 |
| Steam turbine | 492 → 1 | 1,482 → 0 | 6 |
| Steel stack | 386 → 1 | 547 → 0 | 14 |
| Gas turbine | 320 → 0 | 76,800 → 0 | 1 |
| Liquid ring vacuum pump | 293 → 0 | 2,103 → 0 | 3 |
| FCC reactor and regenerator | 225 → 1 | 53,279 → 0 | 17 |
| Adsorber set | 200 → 0 | 17,200 → 0 | 49 |
| Fixed-bed gasifier | 142 → 0 | 50,610 → 0 | 4 |
| Fluid converter | 138 → 0 | 53,760 → 0 | 77 |
| Gas converter | 138 → 0 | 54,080 → 0 | 25 |
| Reciprocating compressor | 120 → 1 | 0 → 0 | 38 |
| Vertical cylindrical heater | 81 → 0 | 36,690 → 0 | 20 |
| Plunger pump | 48 → 0 | 0 → 0 | 1 |
| Distillation column | 38 → 1 | 8 → 0 | 2 |
| Storage sphere | 25 → 25 | 6,823 → 0 | 25 |
| Centrifugal pump | 25 → 26 | 203 → 0 | 26 |
| Generator | 17 → 0 | 0 → 0 | 1 |
| Electric motor | 15 → 0 | 0 → 0 | 1 |
| Batch still | 14 → 14 | 1,214 → 0 | 14 |
| Centrifugal compressor | 12 → 0 | 1 → 0 | 1 |
| Floating-roof tank | 9 → 1 | 0 → 0 | 2 |
| Stirred tank reactor | 5 → 1 | 1 → 0 | 3 |
| Dry screw vacuum pump | 5 → 5 | 0 → 0 | 5 |
| Cyclone separator | 2 → 2 | 1 → 0 | 2 |
| Air cooler | 1 → 1 | 1,593 → 0 | 1 |
| Flare stack | 1 → 0 | 6,679 → 0 | 0 |
| Brick chimney | 1 → 1 | 1 → 1 | 1 |
| Steam ejector | 0 → 0 | 0 → 0 | 0 |
| Natural-draft cooling tower | No reflective body | — | — |

The old shader put a reflection from the wrong face across at least 100 connected pixels on 23 kinds. Six additional kinds had missing-reflection patches of at least that size: the air cooler, batch still, flare stack, centrifugal pump, storage sphere and vertical cylindrical heater. In each counted case the fix removed at least 90% of that patch at the same camera. The threshold describes this screen at its test resolution.

The corrected shader left at most one connected pixel of missing reflection in any player-clear view. Some views still had thin disagreements at intersections, including a 296 × 1 pixel edge on the induced-draft tower and a 167 × 1 pixel edge on the delayed coker. The original drum comparison was quiet, although a separate ground-level approach to the horizontal saddle produced a 1,204-pixel wrong-face patch which fell to zero at the same camera.

## Pipeline fixtures

The screen covered 24 pipeline sources with 378 views each at both detail levels. These counts compare the old shader's worst view with the corrected shader at the same camera.

| Fixture | Normal detail, old → fixed | Low detail, old → fixed |
| --- | ---: | ---: |
| Y-strainer | 4,431 → 96 | 5,756 → 108 |
| Waste outfall | 1,029 → 13 | 1,029 → 13 |
| Pipe tee | 1,937 → 34 | 1,937 → 34 |
| Standalone diverter valve connections | 1,937 → 34 | 1,937 → 34 |

Straight pipes, elbows, spools, offset reducers, fluid rack lanes and the two tested nozzle connections differed by at most one pixel in their original worst frame. Several inline devices had small edge differences with both shaders. In a separate mechanism replay, skipping view-ray movement behind the eye matched the corrected Y-strainer and outfall counts. On the tee and diverter valve, the guard had to include the space between the eye and the near plane. The wiring, sight-glass liquid, flame, haze and plume shaders have separate projection code.
