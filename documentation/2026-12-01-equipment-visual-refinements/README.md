# Equipment visual refinements

Purpose: the owner's batch of visual works of 2026-12-01: the band a block above casts down the desalter's shell; the sensor ghosts on every pipe; bolts on the small exchanger's flanges; the desalter's FE socket; a dressed desalter transformer; safety signs and one standard for data and FE sockets, each suggested first with drawings.

Lane: equipment models and client rendering. Files: `client/model/DrumSurfaceLight`, `EquipmentShellModel`, `client/InstrumentRenderer`, `client/DataControlRenderer`, `runtime/instrument/InstrumentHosts`, `runtime/power/PowerPorts`, `science/equipment` (`DesalterDesign`, `ExchangerDesign`, `KettleDesign`, `Mesh`, `ProcessUnit`, `EquipmentServices`, `SocketGeometry`), `tools/equipment-drawings` (`EngineeringExport`, `ServiceRender`). Hot files: `EquipmentServices`, `ProcessUnit` (also changed by any batch adding a service case).

Class: visual fixes and model changes; two design choices open to the owner.

Status: in progress since 2026-12-01. Items 1 to 5 built, compiled and rendered; no test run yet (the owner's dev client was running). Items 6 and 7 wait for the owner's pick. Nothing committed to `main`.

## Documents

- [EQUIPMENT_VISUALS_REVIEW.md](EQUIPMENT_VISUALS_REVIEW.md): each item's expected look, what the code did, the change, and what is not run yet.
- [SIGNS_AND_SOCKETS_PLAN.md](SIGNS_AND_SOCKETS_PLAN.md): the build plan of the owner's picks S-A and K-A.
- [options/signs-and-sockets.html](options/signs-and-sockets.html): the option sheet for safety signs (S-A, S-B, S-C) and sockets (K-A, K-B, K-C).

## History

- 2026-12-01: items 1 to 5 built on `claude/equipment-visual-refinements-c123e6`; option sheets for items 6 and 7 (`tmp/equipment-visuals/options.html`, renders in `tmp/equipment-visuals/`); drawing scenes `EXCHANGER_SMALLEST`, `EXCHANGER_1M`, `KETTLE_SMALLEST`, `DESALTER_DEFAULT` added.
- 2026-12-01: owner on the first sheet: signs where the player can reach and interact, real placement first. Sign options redrawn on real placement (seen before the hazard, at the hazard, eye level) and reach, with a click card; socket recommendation moved from K-C to K-A (the desalter's transformer gland is out of reach on large sizes). Sheet kept as [options/signs-and-sockets.html](options/signs-and-sockets.html).

- 2026-12-01: owner picked S-A and K-A; the standard case rendered on game geometry (owner: the first conduit on the FE gland was blocking the socket; the feed now leaves through the case top); plan written.
- 2026-12-01: owner: the desalter's head seam glitched when aimed at. Cause read: the outline's rim rings were inscribed 24-gons dipping under the 48-facet shell; now circumscribed 48-gons (`ProcessUnit.round`), test added, compiled.
- 2026-12-01: owner: drums and columns had a weird outline over their heads; use the same framework. `RoundOutline` now outlines units and vessels alike (rims outside the shell, silhouette between the tangent lines, nothing over a head); tests added, compiled.

- 2026-12-01: owner: the automated shutoff valve needs a better model, real references first. Rebuilt on the real package (ISO 5211 bracket, rack-and-pinion under 0.3 m, scotch yoke above, NAMUR solenoid and switch box); the compact gland's cable stub shortened; review item 10; compiled and rendered, not tested.
- 2026-12-01: K-A and S-A placement rulings. Small flares and the 0.75 kW motor and generator frames grow to hold the post case (owner: "Keep larger frames"). On a 1 m machine table the case stands 1.2 m over the deck. On motors with a frame 1 block high, W018 goes on the terminal box at its own height.
- 2026-12-01: owner: the valve's texture "looks too cheap". Twelve own sprites (actuator coat with grooves and nameplates, cast caps, die-cast switch box, position indicator, solenoid) on new materials and fitted faces; new textured renderer `tools/equipment-drawings/textured.py`; review item 11; compiled and rendered, not tested.
- 2026-12-01: K-A found that the larger frames move the small flares' gas inlet and the small motors' and generators' shaft block one block at the SOUTH and WEST headings (the frame mirrors about its box). Owner: "Accept the moves"; K-A lists each moved block in its review.
- 2026-12-01: owner, with a photo of Y-strainers: refine the in-line filter, it may exceed a block; then "no you are not following the curves". Rebuilt as a curved cast Y-strainer bolted to spools, leg and cover past the block, blue epoxy with a label (three sprites); review item 12; compiled and rendered, not tested.
- 2026-12-01: owner on the strainer: "nope try harder". Re-read against the photo: the leg at 30 degrees straight out of the inlet flange, the waist and the outlet's lobe opposite it, a thick cover with nuts on its face; review item 12 rewritten; compiled and rendered, not tested.
- 2026-12-01: owner, with a photo of a basket strainer: "make it something like this". The filter is now the photographed basket strainer (tall pot across the line, flared nozzles into its head, bolted domed cover, drain plug); review item 12 rewritten; compiled and rendered, not tested.
- 2026-12-01: owner, two crops of the basket strainer's nozzles: the nozzles now keep a nearly level top and sweep their undersides down into the pot in a deep fillet. K-A's test run found item 1's skin light split at shared vertices (`DrumSurfaceLightTest`); fixed in `DrumSurfaceLight.skin`, not yet run.
- 2026-12-01: owner: "you have to understand how it flows inside first, then redo the design". Flow worked out (inlet chamber over the basket, seat, screen, annulus, outer chamber, outlet under the seat; section drawing in `tmp/equipment-visuals/`); the inlet now runs level into the head and the outlet dips 1 OD into the body under the seat.
- 2026-12-01: K-A final (claude/ka-socket-case-a67292, 5dce33ab1): its frame growth moves 168 shaft and inlet blocks at SOUTH and WEST (14 flare inlets; motors 0.75 kW to 8 MW and generators to 400 MW, 77 sizes), listed in its review. Owner: "Accept all moves". S-A merges K-A next. The two smallest flares lose their nameplate (follow-up in Nameplate).
- 2026-12-01: package K (K-A) built on `claude/ka-socket-case-a67292`: one standard service case per kind at 1.2 m, data left and FE right, every FE terminal at the case, the desalter's transformers fed from it; selected tests run (gate passes on all 548 shapes; pumps with a high deck carry the case on the deck; the smallest flares' frames grow; owner accepted the moved flare inlet and machine shaft blocks at SOUTH and WEST, listed in the review); drawing scene `FLARE_STACK_SMALLEST` added; 98 layout rows moved. Review section "K-A as built".

- 2026-12-01: owner: "use a fable subagent to review your model", then "gap?" on its sketch (none in the model: the outlet web meets the pot wall upright and runs on inside it). Built the review's fixes: level coaxial necks, an inlet fillet and a deep outlet web (`webbedNeck`), closed cover ledge, 2.5 OD + 115 mm face to face, studs at the flange corners, cast arrow and size boss in the sprites, the test updated (21 of 21 pass); 150 mm 1096 to 853 polygons. Open to the owner: F3 (large sizes), F6 (one joint a side), F13 (vertical lines), F14.

- 2026-12-01: owner on F3: "Tee strainer". From about 0.35 m (where the basket's full pot no longer fits the block) the filter is a fabricated tee strainer: equal branch up to a bolted blind cover 1.2 OD over the axis, a davit beside horizontal lines, a drain; 450 mm 549 polygons. `LineGeometryTest` 21 of 21. Open: F6, F13, F14.

- 2026-12-01: owner on F6: "Yes, one joint". To 0.25 m the strainer bolts to spools whose arms weld to the line at the block faces (`strainerSpools`; the filter is then no boundary fitting, as the small in-line movers); larger ones flange at the faces with their body. 150 mm 853 to 659 polygons. `LineGeometryTest` 21 of 21; the 255 classes and GameTests the change reaches wait for the final lane. Open: F13, F14.
- 2026-12-01: owner on F13: "Keep it". Beside a vertical line the strainer's pot (or the tee's branch) stays to the north. Open: F14.
- 2026-12-01: owner on F14: "Accept the overhang". The basket pot keeps its depth into the block below. Every review item of the strainer is decided.

- 2026-12-01: owner's list of four (pump concrete, the large furnace's top platform, a vertical pipe rack, the fluid converter's floating roof), shown as an option sheet; four sub-threads started on the owner's "Start all four".
- 2026-12-01: pump shafts (`PUMP_SHAFTS_REVIEW.md`): the premise failed (only the 50 mm OH2 fits a 0.5 m shaft); owner: "A: only the 50 mm OH2 drops". Built on its branch, selected tests pass; merged (eb7aa1d18) with the moved layout rows (two new 50 mm OH2 rows, pump layout revision 4) approved: "Approve and merge".
- 2026-12-01: fluid converter (`CONVERTER_FLOATING_ROOF_REVIEW.md`): from 4 m the process tank is the floating-roof tank through the shared `FloatingRoofParts`, its deck on the real level; owner: "A: grating, as tanks" (no rolling ladder, no ring walkway). Selected tests pass; merged (c75e8d518) with the converter layout revision 3 rows approved.
- 2026-12-01: vertical pipe rack (`VERTICAL_RACK_PLAN.md`, `VERTICAL_RACK_REVIEW.md`): owner D1 L1, D2 S2, D3 every third block, D4 "Same item and add placement preview", D5 J-a, the plan's other picks accepted. Built (tower geometry, pitch placement with a client preview, routes up towers, schema 37 corpus image, FORMATS rows); selected tests pass after one fixed clearance failure; merged (366b1d75a). One rule breach reported by the thread: a 7 s Gradle run started beside two others.
- 2026-12-01: the three merges compiled together (`compileTestJava`, `compileFluidGameTestJava`); no test run on the merges (owner rule). The cabin heater walkway (U walkway, front gallery to every port; owner: "1 m walkway round box", ports "A: front gallery") is still on its branch.

- 2026-12-01: cabin heater (`CABIN_WALKWAY_REVIEW.md`): a 1 m convection walkway round three sides of the box, front galleries to every port and back galleries at every walkway level, no middle level on the large furnace (one 10 m ladder); then, on the owner's "remove that rule forbidding long ladders" and "Yes, all kinds", no rest platforms on any kind but columns (they keep their side-change landings). Selected tests pass on its branch; merged with the moved rows on 9 kinds approved ("Approve and merge"). One conflict, the pipe-reflection counts: the reactors' rows from the cabin branch, the fluid converter's from the converter branch (its tank ladder does not use the removed rest rule). Compiled; no test run on the merge (owner rule).

- 2026-12-01: owner: "Various components on equipment needs to look at least slightly different from each other", then "dedicated textures". A read-only audit (Sonnet subagent, approved) sorted the 907 catch-all material call sites; the owner picked seven families (ducts and hoods, conveyors and feeders, fan housings, burners, cabinets and transformer, the cast casings split, intake screens; not the reassignments). Built by a sub-thread (`TEXTURE_FAMILIES_REVIEW.md`): 11 materials with their own relief sprites (`tools/pbr-textures/family_textures.py`), the turbine casting's own sprite, 239 call sites, `textured.py --paint`; geometry and layouts unchanged; four pinned polygon counts lower; selected tests pass. Merged (72711bc91, owner: "Merge it"); compiled, no test run on the merge.

## Open items

- The final lane on the batch branch, when the owner calls it (it covers the four merged packages together).
- Follow-ups from the four: the dropped 50 mm OH2 loses its nameplate; the `PUMP_BB2` drawing scene shows an OH2 (0.4 m); the 4-pole 50 mm OH2 also drops (the owner named 2 poles); a horizontal rack raised on a tower draws concrete footings in the air; no GameTest lays a line up a tower; nothing of the four seen in a client.

- Build K-A then S-A per the plan (owner's approval of the delegation pending).
- Run the selected tests and the layout table once no dev client runs; report any moved layout row.
- In-game look of items 1, 2 and 4 (the band, the ghosts, the gland and its cable) is not seen; an in-game check only if the owner asks.
