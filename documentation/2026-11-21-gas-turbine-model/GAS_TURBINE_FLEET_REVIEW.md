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


## Taller heavy-frame stacks and dedicated enclosure finishes

Revision 16 raises the shared 130 MW stack mouth from 15.08 to 18.08 m and the 300 MW mouth from 21.00 to 27.00 m above the placement origin. The caged ladder reaches the upper landing, with the ring platform and sampling line following the revised height. The Direct stack and Heat recovery variants at each rating use the same barrel and access structure. All 64 placement records retain their horizontal dimensions and process and shaft connections. Sixteen placements gain height and occupied shell cells. The six smaller ratings retain their stack geometry.

The equipment shell and fluid device bound their service case and cover to DCS side and door art. The plain equipment case now has a seamless finish. Each outward door or lid has a dedicated sprite for the general service cabinet, turbine junction box, stack sampler or valve positioner. The stack sampler retains its modeled latch. Mounting brackets and carrier surfaces use the plain case finish. The local controller and pollution monitor use their own housing sprites. The three DCS models retain the original DCS bindings.

The native mesh export verified all 32 turbine variants, including all 16 matching stack pairs and the orientation of all 40 turbine covers. The height-only and complete layout exports match byte for byte. All 23 enclosure PNGs match a clean regeneration. Java 21 compilation and offline renders covered the model paths. The owner is handling model test suites and in-game checks.

## Other dedicated texture candidates

| Priority | Component | Current finish and proposal |
| --- | --- | --- |
| First | Combustion-air filter house | The housing uses cooling tower sheet, the recessed screen uses a motor louvre, and the blades use a plain motor finish. Give the housing a galvanized access-panel face with folded seams and latches. Give the recessed bank a separate dark filter-mesh relief. Keep the outward weather blades modeled. |
| First | Duplex lube-oil filter module | The manifold has cast-body grain, the bowls use motor paint and the caps use pipe steel. Use a cast manifold finish and separate bowl and cap textures with a joint, wrench flats and restrained identification on the service face. Keep the two bowls and changeover lever in geometry. |
| First | Heat-recovery casing and stack | The diffuser, expansion joint, casing, shoulder and barrel share brushed stainless from the batch still. Keep the assembly metallic. Add insulated sheet panels with folded joints on the recovery casing and sparse circumferential welds on the stack. Use solid-model coordinates for seam placement so the shoulder and diffuser read as part of the continuous duct. |
| Next | Stack cleanout door | The metal door leaf uses the exhaust skin. Apply a single gasket outline and seam or fastener relief to the existing leaf, keeping the hinges and handle raised. This is the large cleanout door, separate from the sampling cabinet. |
| Next | Turbine casting | The compact turbine surfaces and the round exhaust throat share the pump's casting sprite. Give the turbine a subtle, seamless cast grain with separate machined rings on mating faces. Keep pads and bosses on the heavy casing's dedicated atlas. |
| Next | Compact combustor covers and inspection caps | The compact can face uses a generic flange finish. Use an aligned machined disc with a seating ring and fastener details matched to the existing hardware and fuel-feed entry. The heavy combustor covers already have dedicated machined textures. |
| Next | Coupling hood | Its slots establish the open guard shape. Use formed steel with folded-edge relief and a restrained warning stripe on the outer service face. Keep the openings and exposed shaft modeled. |

The standard steelwork, grating, open guard geometry, live connection arrows, and shared fastener and pipe finishes already communicate their roles. The list above records texture candidates for a later pass.


## Heat-recovery casing in layout revision 17

- [CEM Engineering's K+S Windsor Salt installation photo](https://cemeng.ca/wp-content/uploads/2020/06/KS-Windsor-Salt-2-Web.jpg) shows a 3.5 MW Solar turbine and Rentech steam generator on their supporting steel, connected by distinct exhaust ductwork.
- [Victory Energy's Horizon gallery](https://victoryenergy.com/heat-recovery/gt-hrsg-power-utility/#gallery) shows shop-built modules and staged delivery. [Industrial boiler shop photo at West Ells, page 7](https://sunshineoilsands.com/uploads/files/West%20Ells%20Update_12_10_12.pdf#page=7) shows rectangular casings and their external cylindrical header connections before the ducts are installed.
- [Innovative Steam Technologies' Big Hanaford installation photo](https://otsg.com/ist-uploads/2015/04/2015-TransAlta-Corporation.pdf#page=1) shows the sequence of duct, plenum, rectangular once-through steam generator, outlet hood and stack. [Mitsubishi Power's Yoshinoura photo](https://power.mhi.com/products/boilers/lineup/hrsg/img/index_im09.jpg) is a larger horizontal-flow example, with the structural steel and access equipment visible around the casing.

The optional heat-recovery module now has recessed corrugated metal jacketing between dark bare-steel rails and stiffeners. Two to six side bays scale with the casing length. The six smaller ratings use one low service hatch, and each heavy-frame model uses two. Hatch hinges, clamp dogs and gasket use a dedicated relief texture. Two flanged penetrations tie each of the existing roof headers into the roof. The roof ports and flush stack joint follow the existing IChemE layout.

Java 21 compilation and offline export covered 32 meshes and 64 placements. Both render details retain the framing and hatches. All 16 direct-stack meshes and all 16 stacks on recovery units match the previous geometry. The external dimensions, shaft and process interfaces, and stack mouth coordinates match on all 64 placements. The recessed hatch layout frees two shell cells on the 130 MW recovery unit in each orientation. Updated the five turbine layout reference rows for revision 17. Added 113–143 native facets per recovery mesh depending on rating. The eight 64 × 64 texture files match a clean regeneration. Model test suites and in-game checks remain with the owner.


## Matched exhaust cladding

The owner's installation photo shows light cladding on the sloped inlet plenum and adjacent boiler enclosure, with darker steel concentrated in the external access structure. The recovery frame, end posts and hatch returns now use the same brushed stainless as the diffuser, roof, expansion joint and stack housing. The recessed jacket takes its base albedo from the same sheet, then adds four shallow rolled ribs per metre. The dedicated hatches still carry their gasket, clamps and hinge details.

The baked panel sprite's luminance standard deviation fell from 22.92 to 5.49 levels. The neighboring sheet measures 4.03. The flat texture matches the adjoining sheet after resampling, and the LabPBR specular values match. Java 21 compilation, all 32 native mesh exports, all 64 oriented placements and offline renders at both detail levels were checked. The recovery models have the same facet counts, vertices, normals, UVs and connection coordinates. The direct-stack exports match byte for byte at the polygon level. Layout revision 17 still applies. In-game and model suite checks remain with the owner.
