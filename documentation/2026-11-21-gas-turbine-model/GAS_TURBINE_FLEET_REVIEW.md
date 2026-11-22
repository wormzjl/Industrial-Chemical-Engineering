# Gas turbine model review across all ratings

Reviewed 2026-11-22 using the native meshes from `1929cda71`, layout revision 13. The set covers 1.2, 5.7, 15, 30, 35, 50, 130 and 300 MW in both Direct stack and Heat recovery, at Normal and Low detail. The 32-sheet drawing book covers each variant with isometric, side, stack-end and top views. The close-ups show both detail levels around the stack joint and engine instrumentation.

## Findings

| Priority | Affected variants | Finding |
| --- | --- | --- |
| High | 300 MW, both exhaust layouts and detail levels. The stiffener interference also occurs at 130 MW. | The 73 mm sampling conduit takes a straight diagonal across the stack shoulder. At 300 MW the shell fully hides it for 0.62–0.69 m of vertical rise. At both heavy ratings the first two shoulder stiffeners also conceal the conduit where it crosses them. The run needs clearance around the shoulder, stiffeners and collar. See `PrimeMoverDesign.instrumentRun`. |
| High | 15, 30 and 35 MW Direct stack, both detail levels | The enlarged lower barrel now crosses the two duct feet at their original stations. The area of each foot inside the faceted shell above the anchor ring is 19.2 cm² at 15 MW, 10.0/5.3 cm² at 30 MW, and 11.7/6.6 cm² at 35 MW (Normal/Low). These intersections were absent before the barrel was widened. The 1.2, 5.7 and 50 MW direct barrel skins clear the feet. Locate the feet from the revised shell and duct geometry. See `PrimeMoverDesign.buildTurbineExhaust`. |
| Medium | All eight Heat recovery ratings, both detail levels | The inlet loft ends at the raised deck, while the recovery case starts at the plinth. Both omit the face that would close the resulting 0.20 m strip beneath the duct opening across the casing width. Fit an end panel below the opening. See the recovery branch of `PrimeMoverDesign.buildTurbineExhaust`. |
| Low | 130 and 300 MW, both exhaust layouts and detail levels | The ladder threshold sector and the adjacent ring-platform sectors each put brackets at their shared endpoints. There are 14 same-facing overlapping face pairs per export. The largest pair overlaps 0.060–0.102 m², depending on variant. Grating obscures part of that overlap from above. Let one sector draw each shared bracket. See `PrimeMoverDesign.heavyStackAccess` and `Access.deck`. |
| Low | All 32 variants | Four pairs of coplanar faces occur where the casing step annulus covers the end caps on the longitudinal ledges. The largest pair per variant overlaps 0.00119–0.00227 m². Trim the caps to the exposed region. See `PrimeMoverDesign.gasTurbine`. |

## Confirmed across the set

- Every compact heat-recovery stack housing meets the casing at full width and roof height. All 16 heat-recovery meshes are clear of the support caps that previously overlapped the roof.
- The compact direct-stack duct panels meet the widened lower barrel. The shortest panel along the joint measures 0.100 m.
- The instrument pickup bends and fittings were checked in the close-ups. The native tube-edge check confirmed the joins in both detail levels, with tube boundary rings limited to the ends buried in the fittings.
- The 64 north, east, south and west placement records preserve the revision 12 envelope dimensions, fuel, steam and feedwater positions, shaft connections and stack-mouth coordinates.

The revision 13 drawing book, four overview sheets, four detail sheets and offline geometry measurements are in `tmp/gas-turbine-fleet-review/`.

## Corrections in layout revision 14

- The 130 and 300 MW sampling raceway follows the outside of the shoulder on two steel stand-offs, then turns in above the collar. Its closest gap to the stiffener geometry is 67 mm across both exhaust routes and both detail levels.
- Both feet of each compact direct-stack duct bear between the duct floor and plinth. They clear the anchor flange by at least 40 mm.
- The exterior panel under the turbine-side inlet closes the full-width 0.20 m strip on all 16 heat-recovery variants. The roof support-cap check still passes.
- The ring-platform brackets support the ladder threshold at both shared edges. All eight heavy-frame meshes are clear of the duplicate bracket overlaps.
- The casing ledge caps follow the faceted rim at the flange. The combined cap and annulus area is preserved and all 32 meshes are clear of the four coplanar face pairs.

Java 21 compilation and the static mesh checks covered all 32 variants. The new drawing book includes four views per variant. All 64 placements retain their bounds, process ports, shaft connections and stack mouths. The rerouted heavy-frame conduit changes occupied shell cells in 16 placements, reflected in revision 14 and the five layout reference rows. The corrected drawing book and matched close-ups are in `tmp/gas-turbine-fleet-fixes/`. The owner is handling model test suites and in-game checks.

## Shared stack in layout revision 15

The wide lower barrel in the former compact direct stack still used a duct sized for the original barrel. The heavy direct stacks also had a narrow connector before the rectangular housing. Both exhaust routes now use the recovery stack's rectangular steel housing, shoulder, collar and barrel for each rating. The direct diffuser widens and deepens in a single run to the housing face. The recovery casing meets the same face at full width and roof height. Its expansion joint sits on the exchanger side. The concrete pads fit the package footprint, and the heavy access platform uses the rear clearance that fits both configurations.

The new model closes the deck-to-foundation strip at each diffuser outlet. The compact direct housing carries the duct, taking the place of the old side-entry feet. At 5.7 MW the drawn diffuser opens from 2.325 × 2.325 m to 3.405 × 3.859 m, and all eight ratings widen and deepen through the run.

Java 21 compilation passed. After aligning each pair at its stack mouth, the 16 Direct stack and Heat recovery pairs match in stack geometry, material assignment and normals. All 64 placements preserve bounds, process and shaft connections, and stack-mouth coordinates. Occupied shell cells change in the 32 direct-stack placements. The corrected drawing book and matched views are in `tmp/gas-turbine-shared-stack/`. The owner is handling model test suites and in-game checks.
