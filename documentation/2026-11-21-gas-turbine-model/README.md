# Gas turbine model

Status all eight package models installed at layout revision 12 and compiled in the worktree on 2026-11-22. Owner model checks and plant performance measurements remain open. Lane equipment. Class DEFECT. Worktree branch `claude/large-column-surface-shader-f22680`.

The design starts with [close-range photos of assembled turbines](GAS_TURBINE_MODEL_REVIEW.md#exterior-photos-for-modeling), anchored to the owner's turbine-hall photo. Supporting manufacturer references cover all nine turbine models and the steam-coil option. The mod uses its own shaft ratings and separately placed generators.

The [gas turbine exterior design](GAS_TURBINE_MODEL_PLAN.md) maps the owner's follow-up photos to the proposed casing, pipe routes, skid, intake and stack.

The [gas turbine simulation plan](GAS_TURBINE_SIMULATION_PLAN.md) records the existing runtime and simulator laws, proposes the optional exhaust route and heat accounting, and gives a full-load screening point for every rating.

The [model review across all ratings](GAS_TURBINE_FLEET_REVIEW.md) records the findings for both exhaust configurations and detail levels.

The [implementation review](GAS_TURBINE_IMPLEMENTATION_REVIEW.md) records the committed runtime behavior, the owner's inlet wear correction and the verification limits.

The [combined package review](GAS_TURBINE_PACKAGE_REVIEW.md) describes the current layouts and replaces the earlier separate-exhaust arrangement.

## History

- 2026-11-21. Mapped the catalog to manufacturer photos, package drawings, turbine cutaways and heat-recovery installations. Compared the published arrangements with the current mesh and recorded design choices for the first preview.
- 2026-11-21. Added close-range photos of assembled 6B, 9E, 9FA/9FB, Taurus 60 and LM6000 turbines after the owner supplied a turbine-hall reference. Prioritized the casing profile, insulated exterior pipework, structural mounts and service access.
- 2026-11-21. Prepared Normal and Low design previews from the supplied exterior photos, refined the 300 MW casing against the large-machine scale reference and reduced the chimney to 70% of the first preview diameter. Compared horizontal envelopes and connection coordinates for all 72 combinations.
- 2026-11-21. Verified heavy-frame dimensions against three OEM models in the 260–329 MW range, the 385 MW M701F and an EPRI 9FA transport study. Drew the HD-300 with a shared turbine and two exhaust layouts, and specified a separate optional recovery module for all nine sizes.
- 2026-11-21. Compared the eight smaller enclosures and turbine assemblies with manufacturer dimensions and recorded family-specific design targets and the small recovery-module basis.
- 2026-11-21. Rendered all nine turbines at a common scale, with and without heat recovery, in side and three-quarter views. Reviewed both sheets and compared all nine paired turbine silhouettes at the same origin.
- 2026-11-21. Applied the owner's exposed-turbine correction to all six industrial and aeroderivative previews. Regenerated both all-size sheets and verified the shared turbine geometry and exhaust layout dimensions.
- 2026-11-21. Verified the cold-end mechanical output in the production geometry and marked the coupling in both previews for all nine sizes. Added a focused connection view.
- 2026-11-21. Audited fuel, shaft and exhaust behavior in the runtime and flowsheet simulator. Designed a dedicated optional recovery link with bounded heat accounting and recorded rated, part-load and pressure-limited reference cases.

- 2026-11-21. Added modular turbine exhaust routes, phase-resolved fuel and machinery wear, bounded heat recovery and simulator fuel rejection. Compiled the project and passed 118 selected physics and runtime tests.

- 2026-11-21. Combined the turbine, exhaust stack and optional heat recovery into one build. Closed the diffuser seam, completed the combustor ring and fuel header, added braced skid mounts, levelled the two largest compressor inlet necks, and retired the 45 MW rating and earlier layouts.
- 2026-11-21. Rebuilt the shared stack takeoff with a wide flanged base and a conical reducer. Compiled and reviewed the twelve offline drawings at both detail levels and refreshed the five turbine layout reference rows.
- 2026-11-21. Replaced the folded stack hood with a flat deck and straight spool, and removed the exhaust throat before the expanding duct. Compiled and reviewed twelve updated drawings, confirmed port and shaft positions and refreshed the layout reference rows.
- 2026-11-21. Rebuilt the compressor intake from the supplied photo with two banks of weather louvres facing away from the stack, a descending clean-air duct and braced supports.
- 2026-11-21. Used the supplied exhaust photo to give both stack layouts a supported side-entry duct and a separately mounted lower barrel. Reviewed twelve offline drawings, compared interfaces across all 64 placement combinations and updated the layout reference rows.
- 2026-11-21. Used the large-stack photo to add a tall outlet housing, stiffened shoulder and bolted collar on HD-130 and HD-300. Compiled and reviewed eight drawings and compared all 64 placement combinations.
- 2026-11-21. Matched the 130 MW and 300 MW Heat recovery stack housings to the exchanger casing width and roofline. Compiled and reviewed both detail levels and verified the interfaces across all 64 placement combinations.
- 2026-11-21. Raised the 300 MW stack mouth by 3 m through a straight-barrel extension. Compiled and reviewed both routes and detail levels, and checked the height and interfaces in all four headings.
- 2026-11-21. Previewed caged ladders, staggered landings and a mid-barrel ring platform on both heavy stack ratings. Compared proportions and placement effects before production work.
- 2026-11-21. Revised the heavy-stack preview to one caged ladder to the upper ring and a full-width junction between the recovery exchanger and stack housing. Rechecked all four models and both detail levels.
- 2026-11-22. Drew the full heavy gas turbine package, four same-scale elevations, and the eight exhaust service details. Exported both detail levels and checked placement against the single-ladder preview.

- 2026-11-22. Drew the exposed turbine body with a compressor guide-vane actuator, lube-oil filter skid, bearing oil lines, wired pickups and casing lifting eyes. Compared HD-130 and HD-300 at both detail levels and kept the full package drawing.
- 2026-11-22. Previewed the heavy turbine finish palette on the full 300 MW package, the casing and oil skid, and eight Normal and Low meshes for the two ratings and exhaust layouts.
- 2026-11-22. Used the owner’s close-up photos to revise the heavy-frame casing diameters and individual fuel branches. Drew bolted joints, covers and cast pads with one LabPBR atlas and reviewed its baked fallback.
- 2026-11-22. Matched the second photo’s casing stations, larger round covers and formed fuel connections. Added a separate end-cover relief texture and checked both exhaust layouts at both detail levels.
- 2026-11-22. Unified the off-center injector fitting and side-entry union orientation across each heavy-frame combustor bank, and checked the exported meshes.
- 2026-11-22. Added three variable-stator rings and a linked compressor drive in the heavy-frame preview. Checked the exported layout and injector orientation.
- 2026-11-22. Compared the six smaller compressors with Solar, Siemens Energy and GE references and recorded proposed casing profiles and guide-vane details.
- 2026-11-22. Compiled the six smaller compressor profiles in an offline overlay and drew same-scale elevations, before-and-after views and both exhaust options.
- 2026-11-22. Matched the round exhaust outlet to the turbine casing finish and labelled the offline drawings by MW duty.
- 2026-11-22. Seated the horizontal casing split against a bolted exhaust flange pair and rendered the joint on the 50 MW preview.
- 2026-11-22. Installed the full-bore exhaust joint and casing finish in the game model, updated placement revision 9 and drew the native 50 MW joint.
- 2026-11-22. Installed the eight final casing profiles, heavy fuel and access details, and native relief textures. Compared 64 placements and recorded layout revision 10.
- 2026-11-22. Previewed a rounded full-bore exhaust adapter, plant-standard support steelwork and compact casing service details. Compared 32 offline meshes and 64 placement combinations.
- 2026-11-22. Previewed a continuous 50 MW compressor taper and swept injectors, tapered compact combustor adapters, paintable casing relief, and brushed steel recovery enclosures and stacks. All 64 placement records match the preceding preview.
- 2026-11-22. Installed the approved refined geometry, reinforced casing maps and brushed stainless exhaust. Matched the 32 preview meshes, confirmed the 64 placement interfaces and recorded layout revision 11.
- 2026-11-22. Widened and raised the compact stacks, corrected the steam arrow and injector branches, and installed a slotted shaft hood, gray supports and plain-metal mechanical covers. Recorded layout revision 12.
- 2026-11-22. Rebuilt the instrument pickup elbows with joined sweeps and checked both detail levels across 32 exports.
- 2026-11-22. Carried the heat-recovery casing's full width into the stack housing, widened the compact direct stack bases and removed the coplanar support caps. Recorded layout revision 13.
- 2026-11-22. Reviewed all eight ratings across both exhaust layouts and both detail levels, with 32 drawing sheets and five geometry findings.
- 2026-11-22. Corrected all five fleet review findings and regenerated the 32 drawing sheets. Recorded layout revision 14 for the heavy sampling route.
- 2026-11-22. Consolidated the turbine and exhaust geometry in `PrimeMoverDesign.java`. All 33 turbine and 14 combustion-engine exports matched in geometry and metadata, and all 64 turbine placement records matched byte for byte.
- 2026-11-22. Removed the exhaust neck and used the same stack assembly for both routes at every rating. Verified all 32 meshes and 64 placements and recorded layout revision 15.
- 2026-11-22. Raised the 130 and 300 MW shared stacks in layout revision 16, replaced reused DCS enclosure artwork, and reviewed other turbine parts for dedicated textures.
- 2026-11-22. Compared installed heat-recovery boilers with the turbine module, then added framed metallic jacketing, access hatches and header penetrations across all ratings. Recorded layout revision 17.
- 2026-11-22. Matched the recovery casing and surrounding exhaust cladding to the owner’s installation reference. Verified the finish at both detail levels and matched all 64 placement records.
